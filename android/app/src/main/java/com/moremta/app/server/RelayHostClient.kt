package com.moremta.app.server

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.moremta.app.BuildConfig
import com.moremta.app.util.DeviceTelemetryHelper
import com.moremta.app.capture.EncodedVideoConfig
import com.moremta.app.data.MoremtaStore
import com.moremta.app.protocol.AuthAcceptPayload
import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.protocol.CapabilitiesPayload
import com.moremta.app.protocol.ErrorCodes
import com.moremta.app.protocol.ErrorPayload
import com.moremta.app.protocol.FileAcceptPayload
import com.moremta.app.protocol.FileCancelPayload
import com.moremta.app.protocol.FileCompletePayload
import com.moremta.app.protocol.FileOfferPayload
import com.moremta.app.protocol.FileProgressPayload
import com.moremta.app.protocol.HelloAckPayload
import com.moremta.app.protocol.HelloPayload
import com.moremta.app.protocol.HostStatePayload
import com.moremta.app.protocol.LocationUpdatePayload
import com.moremta.app.protocol.MessageEnvelope
import com.moremta.app.protocol.PingPayload
import com.moremta.app.protocol.PongPayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import com.moremta.app.protocol.VideoConfigPayload
import com.moremta.app.protocol.VideoControlPayload
import com.moremta.app.security.CryptoUtils
import com.moremta.app.transfer.DirectFileTransferBus
import com.moremta.app.transfer.DirectFileTransferUi
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Klien Host Outbound ke Cloudflare Workers Relay (wss://moremta-relay.hamdanerbic.workers.dev).
 * Memungkinkan Laptop/HP lain terhubung lewat internet (4G/5G/Wi-Fi beda) cukup pakai ID 9 digit!
 */
class RelayHostClient(
    private val context: Context,
    private val relayBaseUrl: String,
    private val store: MoremtaStore,
    private val certFingerprint: String,
    private val callbacks: HostServerCallbacks,
    private val downloadDirProvider: () -> File,
) {
    private data class IncomingDirectStream(
        val fileName: String,
        val peerName: String,
        val tempFile: File,
        val finalFile: File,
        val raf: RandomAccessFile,
        val sizeBytes: Long,
        val expectedSha256: String,
        var bytesReceived: Long = 0L,
        var lastEmitMs: Long = 0L,
        var lastAckBytes: Long = 0L,
    )

    private val incomingFiles = ConcurrentHashMap<String, IncomingDirectStream>()
    @Volatile private var lastPeerName: String = "Perangkat"
    @Volatile private var isFileOnlyPeer: Boolean = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var stopped = false
    @Volatile private var lastPongMs: Long = 0L
    private val peerConnected = AtomicBoolean(false)
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    val hasActivePeer: Boolean
        get() = peerConnected.get() && webSocket != null

    fun start() {
        stopped = false
        registerNetworkCallback()
        connectNow()
    }

    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (stopped) return
                // Jaringan berubah/pulih (Wi-Fi <-> 4G/5G): pastikan soket relay tidak setengah mati (zombie)
                val stale = lastPongMs > 0L && (System.currentTimeMillis() - lastPongMs > 25_000L)
                if (webSocket == null || stale) {
                    Log.i(TAG, "Jaringan pulih/berubah — menyambung ulang Cloudflare Relay...")
                    forceReconnectNow()
                }
            }

            override fun onLost(network: Network) {
                if (stopped) return
                // Biarkan OkHttp atau heartbeat mendeteksi putus bila tidak ada jaringan lain
            }
        }
        runCatching {
            cm.registerNetworkCallback(req, cb)
            networkCallback = cb
        }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private fun forceReconnectNow() {
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        val oldWs = webSocket
        webSocket = null
        runCatching { oldWs?.cancel() }
        if (!stopped) connectNow()
    }

    fun ensureConnected() {
        if (stopped) return
        val stale = lastPongMs > 0L && (System.currentTimeMillis() - lastPongMs > 45_000L)
        if (webSocket == null || stale) {
            forceReconnectNow()
        }
    }

    fun reconnectWithNewId() {
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        if (peerConnected.getAndSet(false)) {
            callbacks.onClientDisconnected("ID_CHANGED")
        }
        val oldWs = webSocket
        webSocket = null
        runCatching { oldWs?.close(1000, "ID changed") }
        if (!stopped) connectNow()
    }

    fun stop() {
        stopped = true
        peerConnected.set(false)
        unregisterNetworkCallback()
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        runCatching { webSocket?.close(1000, "Stopped") }
        webSocket = null
        scope.cancel()
    }

    fun sendVideoPacket(packet: ByteArray) {
        if (!peerConnected.get()) return
        val ws = webSocket ?: return
        if (ws.queueSize() < 256 * 1024L) {
            ws.send(packet.toByteString())
        }
    }

    fun sendAudioPacket(packet: ByteArray) {
        if (!peerConnected.get()) return
        val ws = webSocket ?: return
        if (ws.queueSize() < 256 * 1024L) {
            ws.send(packet.toByteString())
        }
    }

    fun notifyVideoConfig(cfg: EncodedVideoConfig) {
        if (!peerConnected.get()) return
        sendEnvelope(
            "video_config",
            ProtocolJson.encodeToJsonElement(
                VideoConfigPayload(
                    width = cfg.width,
                    height = cfg.height,
                    rotation = cfg.rotation,
                    fps = cfg.fps,
                    bitrateBps = cfg.bitrateBps,
                    preset = cfg.preset,
                ),
            ),
        )
    }

    fun notifyHostState(state: HostStatePayload) {
        if (!peerConnected.get()) return
        sendEnvelope("host_state", ProtocolJson.encodeToJsonElement(state))
    }

    private fun connectNow() {
        if (stopped) return
        val deviceId9 = store.state.value.deviceId9.filter { it.isDigit() }
        if (deviceId9.length != 9) return

        val url = "${relayBaseUrl.trimEnd('/')}/ws/host?id=$deviceId9"
        val req = Request.Builder().url(url).build()
        val prevWs = webSocket
        webSocket = null
        runCatching { prevWs?.cancel() }
        webSocket = client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    if (ws !== webSocket) {
                        runCatching { ws.close(1000, "Superseded") }
                        return
                    }
                    lastPongMs = System.currentTimeMillis()
                    Log.i(TAG, "Terhubung ke Cloudflare Relay sebagai Host ID $deviceId9")
                    startHeartbeat()
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    if (ws !== webSocket) return
                    scope.launch { handleRelayText(text) }
                }

                override fun onMessage(ws: WebSocket, bytes: ByteString) {
                    if (ws !== webSocket) return
                    val raw = bytes.toByteArray()
                    if (raw.isNotEmpty() && raw[0] == BinaryFrameCodec.TYPE_FILE_CHUNK) {
                        scope.launch { handleIncomingFileChunk(raw) }
                    }
                }

                override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                    ws.close(code, reason)
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    handleSocketDropped(ws)
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Relay socket gagal: ${t.message}")
                    handleSocketDropped(ws)
                }
            },
        )
    }

    private fun handleSocketDropped(droppedWs: WebSocket) {
        // Penting: abaikan event close/failure dari soket lama agar tidak menghapus soket baru yang aktif!
        if (droppedWs !== webSocket) return
        heartbeatJob?.cancel()
        if (peerConnected.getAndSet(false)) {
            callbacks.onClientDisconnected("RELAY_DISCONNECTED")
        }
        webSocket = null
        if (!stopped) {
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(4000L)
                if (!stopped && webSocket == null) {
                    connectNow()
                }
            }
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && !stopped) {
                delay(18_000L)
                val ws = webSocket ?: break
                if (lastPongMs > 0L && System.currentTimeMillis() - lastPongMs > 45_000L) {
                    Log.w(TAG, "Relay pong timeout >45s (zombie socket), menyambung ulang...")
                    forceReconnectNow()
                    break
                }
                sendEnvelope("relay_ping", JsonObject(emptyMap()))
            }
        }
    }

    private fun handleRelayText(text: String) {
        val env = runCatching { ProtocolJson.decodeFromString<MessageEnvelope>(text) }.getOrNull() ?: return
        when (env.type) {
            "relay_registered", "relay_pong" -> {
                lastPongMs = System.currentTimeMillis()
                return
            }

            "relay_peer_connected" -> {
                peerConnected.set(true)
            }

            "relay_peer_disconnected", "disconnect" -> {
                val wasFileOnly = isFileOnlyPeer
                isFileOnlyPeer = false
                if (peerConnected.getAndSet(false) && !wasFileOnly) {
                    callbacks.onClientDisconnected("RELAY_PEER_CLOSED")
                }
            }

            "hello" -> {
                peerConnected.set(true)
                val hello = runCatching { ProtocolJson.decodeFromJsonElement<HelloPayload>(env.payload) }.getOrNull() ?: return
                lastPeerName = hello.clientName.ifBlank { "Perangkat" }
                isFileOnlyPeer = hello.purpose == "file_only"
                val persisted = store.state.value
                val serverNonce = CryptoUtils.generateRandomHex(32)

                sendEnvelope(
                    "hello_ack",
                    ProtocolJson.encodeToJsonElement(
                        HelloAckPayload(
                            hostUuid = persisted.hostUuid,
                            hostId = persisted.deviceId9,
                            hostName = persisted.settings.deviceName,
                            appVersion = BuildConfig.VERSION_NAME,
                            serverNonce = serverNonce,
                            certFingerprint = certFingerprint,
                            isTrustedClient = true,
                            requireSasVerification = false,
                            viewOnly = true,
                            supportedAuthModes = listOf("direct"),
                        ),
                    ),
                    id = env.id,
                )

                sendEnvelope(
                    "auth_accept",
                    ProtocolJson.encodeToJsonElement(
                        AuthAcceptPayload(
                            sessionId = UUID.randomUUID().toString(),
                            fileTransferToken = CryptoUtils.generateRandomHex(32),
                            viewOnly = true,
                            trusted = true,
                            capabilities = CapabilitiesPayload(
                                touch = false,
                                keyboard = false,
                                clipboard = false,
                                fileTransfer = true,
                                emergencyScreenshot = !isFileOnlyPeer,
                            ),
                        ),
                    ),
                    id = env.id,
                )

                if (!isFileOnlyPeer) {
                    callbacks.onClientConnected(hello.clientName.ifBlank { "Controller (Internet)" }, "Cloudflare Relay", hello.clientId)
                    sendHostStateNow()
                }
            }

            "file_offer" -> {
                val offer = runCatching { ProtocolJson.decodeFromJsonElement<FileOfferPayload>(env.payload) }.getOrNull() ?: return
                val dir = downloadDirProvider().apply { mkdirs() }
                val safeName = File(offer.fileName).name.replace(Regex("[<>:\"/\\\\|?*]+"), "_").ifBlank { "file.bin" }
                val tempFile = File(dir, ".${offer.transferId}.part")
                var finalFile = File(dir, safeName)
                if (finalFile.exists()) {
                    val base = safeName.substringBeforeLast('.', safeName)
                    val ext = safeName.substringAfterLast('.', "")
                    finalFile = File(dir, if (ext.isNotEmpty()) "${base}_${System.currentTimeMillis()}.$ext" else "${base}_${System.currentTimeMillis()}")
                }
                val raf = RandomAccessFile(tempFile, "rw")
                incomingFiles[offer.transferId] = IncomingDirectStream(
                    fileName = safeName,
                    peerName = lastPeerName,
                    tempFile = tempFile,
                    finalFile = finalFile,
                    raf = raf,
                    sizeBytes = offer.sizeBytes,
                    expectedSha256 = offer.sha256,
                )
                DirectFileTransferBus.emitUpdate(
                    DirectFileTransferUi(
                        transferId = offer.transferId,
                        direction = "incoming",
                        peerName = lastPeerName,
                        fileName = safeName,
                        sizeBytes = offer.sizeBytes,
                        bytesTransferred = 0L,
                        status = "transferring",
                    ),
                )
                sendEnvelope(
                    "file_accept",
                    ProtocolJson.encodeToJsonElement(FileAcceptPayload(transferId = offer.transferId, resumeOffset = 0L)),
                )
            }

            "file_cancel" -> {
                val cancel = runCatching { ProtocolJson.decodeFromJsonElement<FileCancelPayload>(env.payload) }.getOrNull() ?: return
                val stream = incomingFiles.remove(cancel.transferId) ?: return
                runCatching { stream.raf.close() }
                runCatching { stream.tempFile.delete() }
                DirectFileTransferBus.emitUpdate(
                    DirectFileTransferUi(
                        transferId = cancel.transferId,
                        direction = "incoming",
                        peerName = stream.peerName,
                        fileName = stream.fileName,
                        sizeBytes = stream.sizeBytes,
                        bytesTransferred = stream.bytesReceived,
                        status = "cancelled",
                        errorMessage = "Pengiriman dibatalkan oleh pengirim.",
                    ),
                )
            }

            "file_complete" -> {
                val complete = runCatching { ProtocolJson.decodeFromJsonElement<FileCompletePayload>(env.payload) }.getOrNull() ?: return
                val stream = incomingFiles.remove(complete.transferId) ?: return
                runCatching { stream.raf.close() }
                DirectFileTransferBus.emitUpdate(
                    DirectFileTransferUi(
                        transferId = complete.transferId,
                        direction = "incoming",
                        peerName = stream.peerName,
                        fileName = stream.fileName,
                        sizeBytes = stream.sizeBytes,
                        bytesTransferred = stream.bytesReceived,
                        status = "verifying",
                    ),
                )
                val actualSha = computeSha256(stream.tempFile)
                if (stream.expectedSha256.isNotBlank() && !actualSha.equals(stream.expectedSha256, ignoreCase = true)) {
                    runCatching { stream.tempFile.delete() }
                    DirectFileTransferBus.emitUpdate(
                        DirectFileTransferUi(
                            transferId = complete.transferId,
                            direction = "incoming",
                            peerName = stream.peerName,
                            fileName = stream.fileName,
                            sizeBytes = stream.sizeBytes,
                            bytesTransferred = stream.bytesReceived,
                            status = "failed",
                            errorMessage = "Checksum file tidak cocok.",
                        ),
                    )
                    sendEnvelope(
                        "error",
                        ProtocolJson.encodeToJsonElement(ErrorPayload(ErrorCodes.FILE_CHECKSUM_MISMATCH, "Checksum file tidak cocok.", true)),
                    )
                    return
                }
                val savedLabel = saveFinalFileToDestination(stream.tempFile, stream.finalFile, stream.fileName)
                DirectFileTransferBus.emitUpdate(
                    DirectFileTransferUi(
                        transferId = complete.transferId,
                        direction = "incoming",
                        peerName = stream.peerName,
                        fileName = stream.fileName,
                        sizeBytes = stream.sizeBytes,
                        bytesTransferred = stream.sizeBytes,
                        status = "completed",
                        savedPath = savedLabel,
                    ),
                )
                sendEnvelope(
                    "file_complete",
                    ProtocolJson.encodeToJsonElement(
                        FileCompletePayload(transferId = complete.transferId),
                    ),
                )
            }

            "ping" -> {
                val ping = runCatching { ProtocolJson.decodeFromJsonElement<PingPayload>(env.payload) }.getOrNull() ?: return
                sendEnvelope("pong", ProtocolJson.encodeToJsonElement(PongPayload(ping.seq, ping.sentAtMs)), id = env.id)
            }

            "video_control" -> {
                val ctrl = runCatching { ProtocolJson.decodeFromJsonElement<VideoControlPayload>(env.payload) }.getOrNull() ?: return
                when (ctrl.action) {
                    "set_preset" -> ctrl.preset?.let { callbacks.onVideoPresetChanged(it, ctrl.targetFps) }
                    "set_camera_facing" -> {
                        val facing = ctrl.facing ?: if (callbacks.getCameraFacing() == "back") "front" else "back"
                        callbacks.onSwitchCamera(facing)
                        sendHostStateNow()
                    }
                    "toggle_torch", "set_torch" -> {
                        val nextTorch = ctrl.enabled ?: !callbacks.isTorchEnabled()
                        callbacks.onSetTorch(nextTorch)
                        sendHostStateNow()
                    }
                    "set_mic_enabled" -> {
                        val nextMic = ctrl.enabled ?: !callbacks.isMicEnabled()
                        callbacks.onSetMicEnabled(nextMic)
                        sendHostStateNow()
                    }
                    "toggle_privacy_screen" -> {
                        callbacks.onTogglePrivacyScreen()
                        sendHostStateNow()
                    }
                    "ring_device" -> {
                        DeviceTelemetryHelper.ringDevice(context)
                    }
                    "lock_device" -> {
                        val locked = callbacks.onLockDevice()
                        if (!locked) {
                            sendEnvelope(
                                "error",
                                ProtocolJson.encodeToJsonElement(
                                    ErrorPayload(ErrorCodes.INTERNAL, "Aktifkan Admin Perangkat (Kunci Jarak Jauh) di Pengaturan HP Moremta.", true),
                                ),
                            )
                        }
                    }
                    "request_location" -> {
                        callbacks.onRequestLocation { loc ->
                            if (loc != null) {
                                sendEnvelope("location_update", ProtocolJson.encodeToJsonElement(loc))
                            } else {
                                sendEnvelope(
                                    "error",
                                    ProtocolJson.encodeToJsonElement(
                                        ErrorPayload(ErrorCodes.INTERNAL, "Lokasi GPS HP tidak tersedia. Aktifkan Izin Lokasi & GPS di HP.", true),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sendHostStateNow() {
        val (batPct, batChg) = callbacks.getBatteryStatus()
        sendEnvelope(
            "host_state",
            ProtocolJson.encodeToJsonElement(
                HostStatePayload(
                    screenLocked = false,
                    captureActive = callbacks.isCaptureActive(),
                    captureMode = callbacks.getCaptureMode(),
                    accessibilityActive = false,
                    viewOnly = true,
                    privacyScreen = callbacks.isPrivacyScreenActive(),
                    cameraFacing = callbacks.getCameraFacing(),
                    torchEnabled = callbacks.isTorchEnabled(),
                    micEnabled = callbacks.isMicEnabled(),
                    mediaSource = "camera",
                    batteryPercent = batPct,
                    batteryCharging = batChg,
                ),
            ),
        )
    }

    private fun handleIncomingFileChunk(raw: ByteArray) {
        val chunk = runCatching { BinaryFrameCodec.decodeFileChunk(raw) }.getOrNull() ?: return
        val tid = chunk.transferId.toString()
        val stream = incomingFiles[tid] ?: return
        synchronized(stream) {
            runCatching {
                stream.raf.seek(chunk.offset)
                stream.raf.write(chunk.payload)
                stream.bytesReceived = maxOf(stream.bytesReceived, chunk.offset + chunk.payload.size)
                val now = System.currentTimeMillis()
                // Kirim ACK file_progress tiap 512 KB atau 180ms untuk Sliding-Window Flow Control (anti stuck & anti drop!)
                if (stream.bytesReceived - stream.lastAckBytes >= 512L * 1024L || now - stream.lastEmitMs >= 180L || stream.bytesReceived >= stream.sizeBytes) {
                    stream.lastAckBytes = stream.bytesReceived
                    stream.lastEmitMs = now
                    sendEnvelope(
                        "file_progress",
                        ProtocolJson.encodeToJsonElement(FileProgressPayload(tid, stream.bytesReceived)),
                    )
                    DirectFileTransferBus.emitUpdate(
                        DirectFileTransferUi(
                            transferId = tid,
                            direction = "incoming",
                            peerName = stream.peerName,
                            fileName = stream.fileName,
                            sizeBytes = stream.sizeBytes,
                            bytesTransferred = stream.bytesReceived,
                            status = "transferring",
                        ),
                    )
                }
            }
        }
    }

    private fun saveFinalFileToDestination(tempFile: File, fallbackFinal: File, fileName: String): String {
        val treeUriStr = store.state.value.settings.downloadTreeUri
        if (treeUriStr.isNotBlank()) {
            val savedViaSaf = runCatching {
                val treeUri = Uri.parse(treeUriStr)
                val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    "application/octet-stream",
                    fileName,
                ) ?: return@runCatching null
                context.contentResolver.openOutputStream(createdUri)?.use { out ->
                    FileInputStream(tempFile).use { inp -> inp.copyTo(out) }
                } ?: return@runCatching null
                runCatching { tempFile.delete() }
                store.state.value.settings.downloadSubfolder.ifBlank { fileName }
            }.getOrNull()
            if (savedViaSaf != null) return savedViaSaf
        }
        if (!tempFile.renameTo(fallbackFinal)) {
            runCatching {
                tempFile.copyTo(fallbackFinal, overwrite = true)
                tempFile.delete()
            }
        }
        return fallbackFinal.absolutePath
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(256 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sendEnvelope(type: String, payload: JsonElement, id: String? = null) {
        val ws = webSocket ?: return
        val env = MessageEnvelope(
            v = ProtocolConstants.PROTOCOL_VERSION,
            type = type,
            id = id,
            ts = System.currentTimeMillis(),
            payload = payload,
        )
        runCatching { ws.send(ProtocolJson.encodeToString(env)) }
    }

    companion object {
        private const val TAG = "MoremtaRelayHost"
        const val DEFAULT_RELAY_URL = "wss://moremta-relay.hamdanerbic.workers.dev"
    }
}
