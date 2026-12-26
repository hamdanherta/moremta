package com.moremta.app.server

import android.util.Log
import com.moremta.app.BuildConfig
import com.moremta.app.capture.EncodedVideoConfig
import com.moremta.app.data.MoremtaStore
import com.moremta.app.protocol.AuthAcceptPayload
import com.moremta.app.protocol.CapabilitiesPayload
import com.moremta.app.protocol.ErrorCodes
import com.moremta.app.protocol.ErrorPayload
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
    private val relayBaseUrl: String,
    private val store: MoremtaStore,
    private val certFingerprint: String,
    private val callbacks: HostServerCallbacks,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var stopped = false
    private val peerConnected = AtomicBoolean(false)
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null

    val hasActivePeer: Boolean
        get() = peerConnected.get() && webSocket != null

    fun start() {
        stopped = false
        connectNow()
    }

    fun ensureConnected() {
        if (!stopped && webSocket == null) {
            connectNow()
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
        webSocket = client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    Log.i(TAG, "Terhubung ke Cloudflare Relay sebagai Host ID $deviceId9")
                    startHeartbeat()
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    scope.launch { handleRelayText(text) }
                }

                override fun onMessage(ws: WebSocket, bytes: ByteString) {
                    // binary from controller not needed for Android camera host
                }

                override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                    ws.close(code, reason)
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    handleSocketDropped()
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Relay socket gagal: ${t.message}")
                    handleSocketDropped()
                }
            },
        )
    }

    private fun handleSocketDropped() {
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
                delay(30_000L)
                sendEnvelope("relay_ping", JsonObject(emptyMap()))
            }
        }
    }

    private fun handleRelayText(text: String) {
        val env = runCatching { ProtocolJson.decodeFromString<MessageEnvelope>(text) }.getOrNull() ?: return
        when (env.type) {
            "relay_registered", "relay_pong" -> return

            "relay_peer_connected" -> {
                peerConnected.set(true)
            }

            "relay_peer_disconnected", "disconnect" -> {
                if (peerConnected.getAndSet(false)) {
                    callbacks.onClientDisconnected("RELAY_PEER_CLOSED")
                }
            }

            "hello" -> {
                peerConnected.set(true)
                val hello = runCatching { ProtocolJson.decodeFromJsonElement<HelloPayload>(env.payload) }.getOrNull() ?: return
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
                                clipboard = true,
                                fileTransfer = false,
                                emergencyScreenshot = true,
                            ),
                        ),
                    ),
                    id = env.id,
                )

                callbacks.onClientConnected(hello.clientName.ifBlank { "Controller (Internet)" }, "Cloudflare Relay", hello.clientId)
                sendHostStateNow()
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
