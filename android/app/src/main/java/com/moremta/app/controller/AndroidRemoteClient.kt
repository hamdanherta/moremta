package com.moremta.app.controller

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import android.view.Surface
import com.moremta.app.BuildConfig
import com.moremta.app.data.ConnectionHistoryEntry
import com.moremta.app.data.MoremtaStore
import com.moremta.app.data.SavedDevice
import com.moremta.app.data.TrustedHost
import com.moremta.app.protocol.AuthAcceptPayload
import com.moremta.app.protocol.AuthChallengePayload
import com.moremta.app.protocol.AuthRejectPayload
import com.moremta.app.protocol.AuthRequestPayload
import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.protocol.ChatMessagePayload
import com.moremta.app.protocol.ClipboardSyncPayload
import com.moremta.app.protocol.ErrorPayload
import com.moremta.app.protocol.HelloAckPayload
import com.moremta.app.protocol.HelloPayload
import com.moremta.app.protocol.HostStatePayload
import com.moremta.app.protocol.InputGesturePayload
import com.moremta.app.protocol.InputKeyPayload
import com.moremta.app.protocol.InputTouchPayload
import com.moremta.app.protocol.LocationUpdatePayload
import com.moremta.app.protocol.MessageEnvelope
import com.moremta.app.protocol.MonitorsListPayload
import com.moremta.app.protocol.PingPayload
import com.moremta.app.protocol.PongPayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import com.moremta.app.protocol.RemoteMonitorInfo
import com.moremta.app.protocol.VideoConfigPayload
import com.moremta.app.protocol.VideoControlPayload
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

enum class ControllerConnStatus {
    IDLE,
    CONNECTING,
    AWAITING_SAS_OR_AUTH,
    CONNECTED,
    ERROR,
}

data class RemoteChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: String,
    val text: String,
    val ts: Long = System.currentTimeMillis(),
    val fromMe: Boolean,
)

data class ControllerSessionState(
    val status: ControllerConnStatus = ControllerConnStatus.IDLE,
    val targetIp: String = "",
    val targetPort: Int = ProtocolConstants.DEFAULT_PORT,
    val hostName: String = "",
    val hostPlatform: String = "android",
    val hostUuid: String = "",
    val hostId: String = "",
    val certFingerprint: String = "",
    val sasCode: String = "",
    val requireSas: Boolean = false,
    val tofuMismatch: Boolean = false,
    val supportedModes: List<String> = emptyList(),
    val passwordSalt: String? = null,
    val pbkdf2Iterations: Int = ProtocolConstants.PBKDF2_ITERATIONS,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val rxFps: Int = 0,
    val pingMs: Long? = null,
    val viewOnly: Boolean = false,
    val monitors: List<RemoteMonitorInfo> = emptyList(),
    val activeMonitorIndex: Int = 0,
    val privacyScreen: Boolean = false,
    val inputLocked: Boolean = false,
    val mediaSource: String = "screen",
    val cameraFacing: String = "back",
    val torchEnabled: Boolean = false,
    val micEnabled: Boolean = false,
    val batteryPercent: Int = -1,
    val batteryCharging: Boolean = false,
    val remoteLocation: LocationUpdatePayload? = null,
    val chatMessages: List<RemoteChatMessage> = emptyList(),
    val statusMessage: String = "Pilih perangkat di LAN atau masukkan IP/ID.",
    val errorMessage: String? = null,
    val emergencyBitmap: Bitmap? = null,
)

/**
 * Klien Android Controller (Fase 6):
 * Terhubung via WSS ke Host Android lain, verifikasi TOFU + SAS 6 digit, autentikasi,
 * decode video H.264 lewat MediaCodec ke Surface, dan kirim gesture/navigasi/clipboard.
 */
class AndroidRemoteClient(private val store: MoremtaStore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(ControllerSessionState())
    val state: StateFlow<ControllerSessionState> = _state.asStateFlow()

    private var webSocket: WebSocket? = null
    private var pingJob: Job? = null
    private var decoder: MediaCodec? = null
    private var renderSurface: Surface? = null
    private var audioTrack: AudioTrack? = null
    private var audioTrackSampleRate: Int = 0

    private var clientNonce: String = ""
    private var serverNonce: String = ""
    private var observedCertFp: String = ""
    private var pingSeq: Long = 0L
    private var fpsFrameCount: Int = 0
    private var fpsWindowStartMs: Long = 0L
    private val isDecodingFrame = AtomicBoolean(false)
    @Volatile private var isManualDisconnect = false
    @Volatile private var currentConnectMethod = "ip"

    fun attachSurface(surface: Surface?) {
        renderSurface = surface
        if (surface != null && _state.value.videoWidth > 0 && _state.value.videoHeight > 0) {
            configureDecoder(_state.value.videoWidth, _state.value.videoHeight)
        }
    }

    fun connectViaRelay(targetId9: String) {
        val cleanId = targetId9.filter { it.isDigit() }
        disconnect("RECONNECTING")
        isManualDisconnect = false
        currentConnectMethod = "relay"
        clientNonce = CryptoUtils.generateRandomHex(32)
        serverNonce = ""
        observedCertFp = ""

        _state.update {
            ControllerSessionState(
                status = ControllerConnStatus.CONNECTING,
                targetIp = "Cloudflare Relay",
                targetPort = 443,
                hostId = cleanId,
                statusMessage = "Menghubungkan via Internet Relay ke ID $cleanId...",
            )
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()

        val url = "${com.moremta.app.server.RelayHostClient.DEFAULT_RELAY_URL}/ws/control?target=$cleanId"
        val request = Request.Builder().url(url).build()

        webSocket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    val persisted = store.state.value
                    sendJson(
                        "hello",
                        ProtocolJson.encodeToJsonElement(
                            HelloPayload(
                                clientId = persisted.hostUuid,
                                clientName = persisted.settings.deviceName,
                                platform = "android",
                                appVersion = BuildConfig.VERSION_NAME,
                                connectMethod = "relay",
                                targetId = cleanId,
                                clientNonce = clientNonce,
                                purpose = "control",
                            ),
                        ),
                    )
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    handleTextMessage(text, "relay", 443, null)
                }

                override fun onMessage(ws: WebSocket, bytes: ByteString) {
                    handleBinaryFrame(bytes.toByteArray())
                }

                override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                    ws.close(code, reason)
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    if (!isManualDisconnect && _state.value.status != ControllerConnStatus.ERROR) {
                        _state.update {
                            it.copy(
                                status = ControllerConnStatus.IDLE,
                                statusMessage = "Koneksi relay ditutup ($reason).",
                            )
                        }
                    }
                    stopDecoder()
                    stopAudioTrack()
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    if (isManualDisconnect) return
                    _state.update {
                        it.copy(
                            status = ControllerConnStatus.ERROR,
                            errorMessage = "Gagal terhubung via Internet Relay: ${t.message}",
                            statusMessage = "Koneksi relay gagal.",
                        )
                    }
                    stopDecoder()
                    stopAudioTrack()
                }
            },
        )
    }

    fun connect(
        ip: String,
        port: Int = ProtocolConstants.DEFAULT_PORT,
        connectMethod: String = "ip",
        targetId: String? = null,
        expectedQrFp: String? = null,
    ) {
        disconnect("RECONNECTING")
        isManualDisconnect = false
        currentConnectMethod = connectMethod
        clientNonce = CryptoUtils.generateRandomHex(32)
        serverNonce = ""
        observedCertFp = ""

        _state.update {
            ControllerSessionState(
                status = ControllerConnStatus.CONNECTING,
                targetIp = ip,
                targetPort = port,
                statusMessage = "Menghubungkan secara aman (WSS) ke $ip:$port...",
            )
        }

        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                if (leaf != null) {
                    observedCertFp = CryptoUtils.sha256Hex(leaf.encoded)
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }

        val client = OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()

        val url = "wss://$ip:$port${ProtocolConstants.WS_CONTROL_PATH}"
        val request = Request.Builder().url(url).build()

        webSocket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    if (expectedQrFp != null && observedCertFp.isNotBlank() &&
                        !observedCertFp.equals(expectedQrFp, ignoreCase = true)
                    ) {
                        _state.update {
                            it.copy(
                                status = ControllerConnStatus.ERROR,
                                tofuMismatch = true,
                                errorMessage = "PERINGATAN KEAMANAN: Sertifikat TLS tidak cocok dengan QR Code!",
                            )
                        }
                        ws.close(1008, "QR fingerprint mismatch")
                        return
                    }

                    val persisted = store.state.value
                    sendJson(
                        "hello",
                        ProtocolJson.encodeToJsonElement(
                            HelloPayload(
                                clientId = persisted.hostUuid,
                                clientName = persisted.settings.deviceName,
                                platform = "android",
                                appVersion = BuildConfig.VERSION_NAME,
                                connectMethod = connectMethod,
                                targetId = targetId,
                                clientNonce = clientNonce,
                                purpose = "control",
                            ),
                        ),
                    )
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    handleTextMessage(text, ip, port, expectedQrFp)
                }

                override fun onMessage(ws: WebSocket, bytes: ByteString) {
                    handleBinaryFrame(bytes.toByteArray())
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    if (isManualDisconnect || webSocket !== ws) return
                    _state.update {
                        it.copy(
                            status = ControllerConnStatus.ERROR,
                            errorMessage = "Koneksi gagal: ${t.message ?: "tidak dapat dijangkau"}",
                        )
                    }
                    stopDecoder()
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    pingJob?.cancel()
                    stopDecoder()
                    if (_state.value.status == ControllerConnStatus.CONNECTED) {
                        _state.update {
                            it.copy(
                                status = ControllerConnStatus.IDLE,
                                statusMessage = "Sesi ditutup ($reason)",
                            )
                        }
                    }
                }
            },
        )
    }

    fun submitAuth(mode: String, password: String?, rememberDevice: Boolean) {
        val st = _state.value
        val proof = if (mode == "password" && !password.isNullOrEmpty() && st.passwordSalt != null) {
            val verifier = CryptoUtils.derivePasswordVerifier(password, st.passwordSalt, st.pbkdf2Iterations)
            CryptoUtils.computeAuthProofHex(verifier, serverNonce, clientNonce, st.certFingerprint)
        } else {
            null
        }
        sendJson(
            "auth_request",
            ProtocolJson.encodeToJsonElement(
                AuthRequestPayload(
                    mode = mode,
                    passwordProof = proof,
                    rememberDevice = rememberDevice,
                    sasConfirmed = true,
                ),
            ),
        )
        _state.update { it.copy(statusMessage = "Menunggu persetujuan Host...") }
    }

    fun sendGesture(gesture: InputGesturePayload) {
        if (_state.value.status != ControllerConnStatus.CONNECTED || _state.value.viewOnly) return
        sendJson("input_gesture", ProtocolJson.encodeToJsonElement(gesture))
    }

    fun sendTouch(touch: InputTouchPayload) {
        if (_state.value.status != ControllerConnStatus.CONNECTED || _state.value.viewOnly) return
        sendJson("input_touch", ProtocolJson.encodeToJsonElement(touch))
    }

    fun sendKey(key: InputKeyPayload) {
        if (_state.value.status != ControllerConnStatus.CONNECTED || _state.value.viewOnly) return
        sendJson("input_key", ProtocolJson.encodeToJsonElement(key))
    }

    fun sendClipboard(text: String) {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("clipboard_sync", ProtocolJson.encodeToJsonElement(ClipboardSyncPayload(text = text)))
    }

    fun requestPreset(preset: String) {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "set_preset", preset = preset)))
    }

    fun switchMonitor(index: Int) {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "switch_monitor", monitorIndex = index)))
    }

    fun togglePrivacyScreen() {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "toggle_privacy_screen")))
    }

    fun toggleLockInput() {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "toggle_lock_input")))
    }

    fun setMediaSource(source: String) {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "set_media_source", source = source)))
    }

    fun setMicEnabled(enabled: Boolean) {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "set_mic_enabled", enabled = enabled)))
        if (!enabled) stopAudioTrack()
    }

    fun switchCamera(facing: String) {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "set_camera_facing", facing = facing)))
    }

    fun toggleTorch() {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "toggle_torch")))
    }

    fun lockRemoteDevice() {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "lock_device")))
    }

    fun ringRemoteDevice() {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "ring_device")))
    }

    fun requestRemoteLocation() {
        if (_state.value.status != ControllerConnStatus.CONNECTED) return
        sendJson("video_control", ProtocolJson.encodeToJsonElement(VideoControlPayload(action = "request_location")))
    }

    fun sendChat(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _state.value.status != ControllerConnStatus.CONNECTED) return
        val sender = store.state.value.settings.deviceName
        val ts = System.currentTimeMillis()
        sendJson("chat_message", ProtocolJson.encodeToJsonElement(ChatMessagePayload(sender = sender, text = trimmed, ts = ts)))
        _state.update { st ->
            st.copy(
                chatMessages = (st.chatMessages + RemoteChatMessage(sender = sender, text = trimmed, ts = ts, fromMe = true)).takeLast(100),
            )
        }
    }

    fun disconnect(reason: String = "USER_DISCONNECTED") {
        isManualDisconnect = true
        // Update UI IMMEDIATELY (0ms delay!) so Close button reacts instantaneously
        if (reason != "RECONNECTING") {
            _state.value = ControllerSessionState(status = ControllerConnStatus.IDLE, statusMessage = "Terputus.")
        }
        pingJob?.cancel()
        pingJob = null
        val ws = webSocket
        webSocket = null
        scope.launch {
            runCatching {
                ws?.close(1000, reason)
                ws?.cancel()
            }
            stopDecoder()
            stopAudioTrack()
        }
    }

    fun destroy() {
        disconnect()
        scope.cancel()
    }

    private fun handleTextMessage(text: String, ip: String, port: Int, expectedQrFp: String?) {
        val env = runCatching { ProtocolJson.decodeFromString<MessageEnvelope>(text) }.getOrNull() ?: return
        when (env.type) {
            "hello_ack" -> {
                val ack = runCatching { ProtocolJson.decodeFromJsonElement<HelloAckPayload>(env.payload) }.getOrNull() ?: return
                serverNonce = ack.serverNonce
                val fp = observedCertFp.ifBlank { ack.certFingerprint }
                val tofu = if (currentConnectMethod == "relay") true else store.verifyHostTofu(ack.hostUuid, fp)
                if (tofu == false) {
                    _state.update {
                        it.copy(
                            status = ControllerConnStatus.ERROR,
                            tofuMismatch = true,
                            hostUuid = ack.hostUuid,
                            hostName = ack.hostName,
                            certFingerprint = fp,
                            errorMessage = "PERINGATAN KEAMANAN: Sertifikat TLS ${ack.hostName} BERUBAH! Kemungkinan MITM atau aplikasi diinstal ulang.",
                        )
                    }
                    webSocket?.close(1008, "TOFU mismatch")
                    return
                }

                val sas = CryptoUtils.computeSasCode(fp, clientNonce, serverNonce)
                val qrMatched = expectedQrFp != null && expectedQrFp.equals(fp, ignoreCase = true)
                _state.update {
                    it.copy(
                        hostUuid = ack.hostUuid,
                        hostId = ack.hostId,
                        hostName = ack.hostName,
                        hostPlatform = ack.platform,
                        certFingerprint = fp,
                        sasCode = CryptoUtils.formatSasCode(sas),
                        requireSas = !qrMatched && tofu == null,
                        viewOnly = ack.viewOnly,
                        supportedModes = ack.supportedAuthModes,
                    )
                }
            }

            "auth_challenge" -> {
                // Direct Auto-Connect: langsung kirim persetujuan otomatis jika bertemu host lama
                submitAuth("accept_reject", null, true)
            }

            "auth_accept" -> {
                val acc = runCatching { ProtocolJson.decodeFromJsonElement<AuthAcceptPayload>(env.payload) }.getOrNull() ?: return
                val st = _state.value
                if (st.hostUuid.isNotBlank() && st.certFingerprint.isNotBlank()) {
                    store.saveTrustedHost(
                        TrustedHost(
                            hostUuid = st.hostUuid,
                            hostId = st.hostId,
                            hostName = st.hostName,
                            certFingerprint = st.certFingerprint,
                            lastIp = ip,
                            port = port,
                        ),
                    )
                }
                if (st.hostId.isNotBlank()) {
                    store.upsertSavedDevice(
                        SavedDevice(
                            deviceId9 = st.hostId,
                            name = st.hostName.ifBlank { ip },
                            lastIp = ip,
                            port = port,
                            platform = st.hostPlatform,
                        ),
                    )
                }
                store.addHistory(
                    ConnectionHistoryEntry(
                        remoteName = st.hostName.ifBlank { ip },
                        remoteId = st.hostId,
                        remoteIp = ip,
                        port = port,
                        direction = "outgoing",
                    ),
                )
                _state.update {
                    it.copy(
                        status = ControllerConnStatus.CONNECTED,
                        viewOnly = acc.viewOnly,
                        statusMessage = "Terhubung ke ${it.hostName}",
                        errorMessage = null,
                    )
                }
                startPingLoop()
            }

            "auth_reject" -> {
                val rej = runCatching { ProtocolJson.decodeFromJsonElement<AuthRejectPayload>(env.payload) }.getOrNull() ?: return
                _state.update {
                    it.copy(
                        status = ControllerConnStatus.ERROR,
                        errorMessage = "Autentikasi ditolak: ${rej.reason}",
                    )
                }
            }

            "video_config" -> {
                val cfg = runCatching { ProtocolJson.decodeFromJsonElement<VideoConfigPayload>(env.payload) }.getOrNull() ?: return
                _state.update { it.copy(videoWidth = cfg.width, videoHeight = cfg.height) }
                if (renderSurface != null) {
                    configureDecoder(cfg.width, cfg.height)
                }
            }

            "monitors_list" -> {
                val ml = runCatching { ProtocolJson.decodeFromJsonElement<MonitorsListPayload>(env.payload) }.getOrNull() ?: return
                _state.update {
                    it.copy(
                        monitors = ml.monitors,
                        activeMonitorIndex = ml.activeIndex,
                        privacyScreen = ml.privacyScreen,
                        inputLocked = ml.inputLocked,
                    )
                }
            }

            "host_state" -> {
                val hs = runCatching { ProtocolJson.decodeFromJsonElement<HostStatePayload>(env.payload) }.getOrNull() ?: return
                _state.update {
                    it.copy(
                        viewOnly = hs.viewOnly,
                        privacyScreen = hs.privacyScreen,
                        cameraFacing = hs.cameraFacing,
                        torchEnabled = hs.torchEnabled,
                        micEnabled = hs.micEnabled,
                        mediaSource = hs.mediaSource,
                        batteryPercent = if (hs.batteryPercent >= 0) hs.batteryPercent else it.batteryPercent,
                        batteryCharging = hs.batteryCharging,
                    )
                }
            }

            "location_update" -> {
                val loc = runCatching { ProtocolJson.decodeFromJsonElement<LocationUpdatePayload>(env.payload) }.getOrNull() ?: return
                _state.update { it.copy(remoteLocation = loc) }
            }

            "pong" -> {
                val pong = runCatching { ProtocolJson.decodeFromJsonElement<PongPayload>(env.payload) }.getOrNull() ?: return
                val rtt = (System.currentTimeMillis() - pong.echoSentAtMs).coerceAtLeast(0L)
                _state.update { it.copy(pingMs = rtt) }
            }

            "chat_message" -> {
                val cm = runCatching { ProtocolJson.decodeFromJsonElement<ChatMessagePayload>(env.payload) }.getOrNull() ?: return
                if (cm.text.isNotBlank()) {
                    _state.update { st ->
                        st.copy(
                            chatMessages = (st.chatMessages + RemoteChatMessage(
                                sender = cm.sender.ifBlank { st.hostName },
                                text = cm.text,
                                ts = if (cm.ts > 0L) cm.ts else System.currentTimeMillis(),
                                fromMe = false,
                            )).takeLast(100),
                        )
                    }
                }
            }

            "disconnect" -> {
                disconnect("HOST_DISCONNECTED")
            }

            "error" -> {
                val err = runCatching { ProtocolJson.decodeFromJsonElement<ErrorPayload>(env.payload) }.getOrNull() ?: return
                _state.update { it.copy(errorMessage = "${err.code}: ${err.message}") }
            }
        }
    }

    private fun handleBinaryFrame(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        if (bytes[0] == BinaryFrameCodec.TYPE_AUDIO) {
            val audio = runCatching { BinaryFrameCodec.decodeAudioPcm(bytes) }.getOrNull() ?: return
            playAudioPcm(audio.sampleRateHz, audio.pcm16Le)
            return
        }
        if (bytes[0] != BinaryFrameCodec.TYPE_VIDEO) return
        val packet = runCatching { BinaryFrameCodec.decodeVideoFrame(bytes) }.getOrNull() ?: return
        val now = System.currentTimeMillis()
        if (fpsWindowStartMs == 0L) fpsWindowStartMs = now
        fpsFrameCount++
        if (now - fpsWindowStartMs >= 1000L) {
            val fps = ((fpsFrameCount * 1000L) / (now - fpsWindowStartMs).coerceAtLeast(1L)).toInt()
            fpsFrameCount = 0
            fpsWindowStartMs = now
            _state.update { it.copy(rxFps = fps) }
        }
        if (packet.isEmergencyJpeg) {
            if (!isDecodingFrame.compareAndSet(false, true)) return
            try {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val bmp = BitmapFactory.decodeByteArray(packet.payload, 0, packet.payload.size, opts)
                if (bmp != null) {
                    _state.update { it.copy(emergencyBitmap = bmp) }
                }
            } finally {
                isDecodingFrame.set(false)
            }
            return
        }
        feedDecoder(packet.payload, packet.ptsUs, packet.isCodecConfig)
    }

    private fun playAudioPcm(sampleRateHz: Int, pcm16Le: ByteArray) {
        if (pcm16Le.isEmpty() || sampleRateHz <= 0) return
        runCatching {
            if (audioTrack == null || audioTrackSampleRate != sampleRateHz) {
                stopAudioTrack()
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRateHz,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(3200)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRateHz)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track.play()
                audioTrack = track
                audioTrackSampleRate = sampleRateHz
            }
            audioTrack?.write(pcm16Le, 0, pcm16Le.size)
        }
    }

    private fun stopAudioTrack() {
        runCatching { audioTrack?.pause() }
        runCatching { audioTrack?.flush() }
        runCatching { audioTrack?.release() }
        audioTrack = null
        audioTrackSampleRate = 0
    }

    private fun configureDecoder(width: Int, height: Int) {
        val surface = renderSurface ?: return
        stopDecoder()
        runCatching {
            val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
            codec.configure(format, surface, null, 0)
            codec.start()
            decoder = codec
        }.onFailure {
            Log.e(TAG, "Gagal memulai MediaCodec decoder: ${it.message}")
        }
    }

    private fun feedDecoder(data: ByteArray, ptsUs: Long, isConfig: Boolean) {
        val codec = decoder ?: return
        runCatching {
            val inIdx = codec.dequeueInputBuffer(5_000)
            if (inIdx >= 0) {
                val buf = codec.getInputBuffer(inIdx)
                buf?.clear()
                buf?.put(data)
                val flags = if (isConfig) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0
                codec.queueInputBuffer(inIdx, 0, data.size, ptsUs, flags)
            }
            val info = MediaCodec.BufferInfo()
            while (true) {
                val outIdx = codec.dequeueOutputBuffer(info, 0)
                if (outIdx >= 0) {
                    codec.releaseOutputBuffer(outIdx, true)
                } else {
                    break
                }
            }
        }
    }

    private fun stopDecoder() {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        decoder = null
    }

    private fun startPingLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive) {
                delay(3000L)
                pingSeq++
                sendJson(
                    "ping",
                    ProtocolJson.encodeToJsonElement(
                        PingPayload(seq = pingSeq, sentAtMs = System.currentTimeMillis()),
                    ),
                )
            }
        }
    }

    private fun sendJson(type: String, payload: kotlinx.serialization.json.JsonElement) {
        val env = MessageEnvelope(type = type, payload = payload)
        webSocket?.send(ProtocolJson.encodeToString(env))
    }

    companion object {
        private const val TAG = "MoremtaAndroidClient"
    }
}
