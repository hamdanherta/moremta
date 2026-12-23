package com.moremta.app.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import com.moremta.app.protocol.DiscoverReqMessage
import com.moremta.app.protocol.DiscoverResMessage
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import com.moremta.app.security.CryptoUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface

data class DiscoveredDevice(
    val id: String,
    val name: String,
    val ip: String,
    val port: Int,
    val platform: String,
    val role: String,
    val fpHint: String,
    val busy: Boolean,
    val ipConnectEnabled: Boolean,
    val source: String, // "mdns" | "udp"
    val lastSeenMs: Long = System.currentTimeMillis(),
)

data class HostAdvertisementInfo(
    val id: String,
    val name: String,
    val port: Int,
    val fpHint: String,
    val busy: Boolean,
    val ipConnectEnabled: Boolean,
)

/**
 * Penemuan perangkat di LAN lokal:
 * 1) Metode utama: mDNS / DNS-SD (_moremta._tcp.)
 * 2) Fallback otomatis: UDP Broadcast pada port 47801 (PROTOCOL.md §3.2 & §3.3)
 */
class LanDiscoveryManager(
    private val context: Context,
    private val udpPort: Int = ProtocolConstants.DEFAULT_DISCOVERY_PORT,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager: NsdManager? = context.getSystemService(NsdManager::class.java)

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var udpResponderJob: Job? = null
    private var udpScannerJob: Job? = null
    private var udpResponderSocket: DatagramSocket? = null

    @Volatile
    private var currentAd: HostAdvertisementInfo? = null

    private val _devices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val devices: StateFlow<List<DiscoveredDevice>> = _devices.asStateFlow()

    fun startAdvertising(info: HostAdvertisementInfo, enableMdns: Boolean, enableUdp: Boolean) {
        currentAd = info
        stopAdvertising()
        currentAd = info

        if (enableMdns) {
            registerMdns(info)
        }
        if (enableUdp) {
            startUdpResponder()
        }
    }

    fun updateAdvertisement(info: HostAdvertisementInfo) {
        currentAd = info
    }

    fun stopAdvertising() {
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        udpResponderJob?.cancel()
        udpResponderJob = null
        runCatching { udpResponderSocket?.close() }
        udpResponderSocket = null
    }

    fun startScanning(senderId: String, enableMdns: Boolean, enableUdp: Boolean) {
        stopScanning()
        if (enableMdns) {
            startMdnsDiscovery()
        }
        if (enableUdp) {
            startUdpScanner(senderId)
        }
    }

    fun stopScanning() {
        discoveryListener?.let { listener ->
            runCatching { nsdManager?.stopServiceDiscovery(listener) }
        }
        discoveryListener = null
        udpScannerJob?.cancel()
        udpScannerJob = null
    }

    fun destroy() {
        stopAdvertising()
        stopScanning()
        scope.cancel()
    }

    private fun registerMdns(info: HostAdvertisementInfo) {
        val manager = nsdManager ?: return
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "Moremta-${info.id}"
            serviceType = SERVICE_TYPE
            port = info.port
            setAttribute("v", ProtocolConstants.PROTOCOL_VERSION.toString())
            setAttribute("id", info.id)
            setAttribute("name", info.name.take(48))
            setAttribute("role", "both")
            setAttribute("platform", "android")
            setAttribute("fp", info.fpHint.take(16))
            setAttribute("busy", if (info.busy) "1" else "0")
            setAttribute("ip_ok", if (info.ipConnectEnabled) "1" else "0")
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(nsdServiceInfo: NsdServiceInfo) {
                Log.i(TAG, "mDNS terdaftar: ${nsdServiceInfo.serviceName}")
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "mDNS gagal daftar: $errorCode")
            }

            override fun onServiceUnregistered(arg0: NsdServiceInfo) {
                Log.i(TAG, "mDNS dilepas")
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "mDNS gagal lepas: $errorCode")
            }
        }
        registrationListener = listener
        runCatching {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.w(TAG, "Gagal register mDNS: ${it.message}")
        }
    }

    private fun startMdnsDiscovery() {
        val manager = nsdManager ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {}
            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_moremta._tcp")) return
                @Suppress("DEPRECATION")
                runCatching {
                    manager.resolveService(
                        service,
                        object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                val hostAddr = resolved.host?.hostAddress ?: return
                                val attrs = resolved.attributes
                                fun attr(k: String): String =
                                    attrs[k]?.toString(Charsets.UTF_8) ?: ""

                                val id = attr("id").ifBlank {
                                    resolved.serviceName.removePrefix("Moremta-")
                                }
                                if (id == currentAd?.id) return
                                upsertDevice(
                                    DiscoveredDevice(
                                        id = id,
                                        name = attr("name").ifBlank { resolved.serviceName },
                                        ip = hostAddr,
                                        port = resolved.port,
                                        platform = attr("platform").ifBlank { "android" },
                                        role = attr("role").ifBlank { "host" },
                                        fpHint = attr("fp"),
                                        busy = attr("busy") == "1",
                                        ipConnectEnabled = attr("ip_ok") != "0",
                                        source = "mdns",
                                    ),
                                )
                            }
                        },
                    )
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discoveryListener = listener
        runCatching {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }
    }

    private fun startUdpResponder() {
        udpResponderJob = scope.launch {
            runCatching {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(udpPort))
                }
                udpResponderSocket = socket
                val buf = ByteArray(2048)
                while (isActive && !socket.isClosed) {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val ad = currentAd ?: continue
                    val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val req = runCatching {
                        ProtocolJson.decodeFromString<DiscoverReqMessage>(raw)
                    }.getOrNull() ?: continue
                    if (req.type != "discover_req") continue
                    if (req.targetId != null && req.targetId != ad.id) continue

                    val res = DiscoverResMessage(
                        nonce = req.nonce,
                        id = ad.id,
                        name = ad.name,
                        platform = "android",
                        role = "both",
                        port = ad.port,
                        fp = ad.fpHint.take(16),
                        busy = ad.busy,
                        ipConnectEnabled = ad.ipConnectEnabled,
                    )
                    val resBytes = ProtocolJson.encodeToString(res).toByteArray(Charsets.UTF_8)
                    val reply = DatagramPacket(resBytes, resBytes.size, packet.address, packet.port)
                    socket.send(reply)
                }
            }.onFailure {
                Log.w(TAG, "UDP responder berhenti: ${it.message}")
            }
        }
    }

    private fun startUdpScanner(senderId: String) {
        udpScannerJob = scope.launch {
            runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.soTimeout = 1500
                    val buf = ByteArray(2048)
                    while (isActive) {
                        val nonce = CryptoUtils.generateRandomHex(8)
                        val req = DiscoverReqMessage(
                            targetId = null,
                            senderId = senderId,
                            nonce = nonce,
                        )
                        val payload = ProtocolJson.encodeToString(req).toByteArray(Charsets.UTF_8)
                        for (addr in getBroadcastAddresses()) {
                            runCatching {
                                socket.send(DatagramPacket(payload, payload.size, addr, udpPort))
                            }
                        }

                        val deadline = System.currentTimeMillis() + 2000L
                        while (isActive && System.currentTimeMillis() < deadline) {
                            runCatching {
                                val pkt = DatagramPacket(buf, buf.size)
                                socket.receive(pkt)
                                val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                                val res = ProtocolJson.decodeFromString<DiscoverResMessage>(text)
                                if (res.type == "discover_res" && res.id != senderId) {
                                    upsertDevice(
                                        DiscoveredDevice(
                                            id = res.id,
                                            name = res.name,
                                            ip = pkt.address.hostAddress ?: "",
                                            port = res.port,
                                            platform = res.platform,
                                            role = res.role,
                                            fpHint = res.fp,
                                            busy = res.busy,
                                            ipConnectEnabled = res.ipConnectEnabled,
                                            source = "udp",
                                        ),
                                    )
                                }
                            }
                        }
                        pruneStaleDevices()
                        delay(1000)
                    }
                }
            }.onFailure {
                Log.w(TAG, "UDP scanner berhenti: ${it.message}")
            }
        }
    }

    private fun upsertDevice(device: DiscoveredDevice) {
        if (device.ip.isBlank()) return
        val current = _devices.value.filterNot { it.id == device.id && it.ip == device.ip }
        _devices.value = listOf(device) + current
    }

    private fun pruneStaleDevices() {
        val cutoff = System.currentTimeMillis() - 15_000L
        _devices.value = _devices.value.filter { it.lastSeenMs >= cutoff }
    }

    private fun getBroadcastAddresses(): List<InetAddress> {
        val result = linkedSetOf<InetAddress>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                for (ia in iface.interfaceAddresses) {
                    ia.broadcast?.let { result.add(it) }
                }
            }
        }
        runCatching { result.add(InetAddress.getByName("255.255.255.255")) }
        return result.toList()
    }

    companion object {
        private const val TAG = "MoremtaDiscovery"
        private const val SERVICE_TYPE = "_moremta._tcp."
    }
}
