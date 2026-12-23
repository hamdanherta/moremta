package com.moremta.app.server

import android.util.Log
import com.moremta.app.BuildConfig
import com.moremta.app.capture.EncodedVideoConfig
import com.moremta.app.data.MoremtaStore
import com.moremta.app.data.TrustedClient
import com.moremta.app.protocol.AuthAcceptPayload
import com.moremta.app.protocol.AuthChallengePayload
import com.moremta.app.protocol.AuthRejectPayload
import com.moremta.app.protocol.AuthRequestPayload
import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.protocol.CapabilitiesPayload
import com.moremta.app.protocol.ClipboardSyncPayload
import com.moremta.app.protocol.DisconnectPayload
import com.moremta.app.protocol.ErrorCodes
import com.moremta.app.protocol.ErrorPayload
import com.moremta.app.protocol.FileAcceptPayload
import com.moremta.app.protocol.FileCancelPayload
import com.moremta.app.protocol.FileCompletePayload
import com.moremta.app.protocol.FileOfferPayload
import com.moremta.app.protocol.FileProgressPayload
import com.moremta.app.protocol.FileRejectPayload
import com.moremta.app.protocol.FileVerifyResultPayload
import com.moremta.app.protocol.HelloAckPayload
import com.moremta.app.protocol.HelloPayload
import com.moremta.app.protocol.HostStatePayload
import com.moremta.app.protocol.InputGesturePayload
import com.moremta.app.protocol.InputKeyPayload
import com.moremta.app.protocol.InputTouchPayload
import com.moremta.app.protocol.MessageEnvelope
import com.moremta.app.protocol.PingPayload
import com.moremta.app.protocol.PongPayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import com.moremta.app.protocol.VideoConfigPayload
import com.moremta.app.protocol.VideoControlPayload
import com.moremta.app.protocol.isProtocolVersionCompatible
import com.moremta.app.security.AuthRateLimiter
import com.moremta.app.security.CryptoUtils
import com.moremta.app.security.SecurePasswordStore
import com.moremta.app.security.TlsIdentity
import com.moremta.app.transfer.FileTransferManager
import com.moremta.app.transfer.TransferStatus
import io.ktor.server.application.install
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.sslConnector
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.plugins.origin
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds

data class PendingAuthPrompt(
    val clientId: String,
    val clientName: String,
    val clientIp: String,
    val platform: String,
    val sasCode: String,
    val requireSas: Boolean,
    val timeoutSeconds: Int,
    val decision: CompletableDeferred<Boolean>,
)

data class PendingFileOfferPrompt(
    val offer: FileOfferPayload,
    val senderName: String,
    val decision: CompletableDeferred<Boolean>,
)

interface HostServerCallbacks {
    fun getVideoConfig(): EncodedVideoConfig?
    fun getCachedConfigPacket(): ByteArray?
    fun isAccessibilityActive(): Boolean
    fun isCaptureActive(): Boolean
    fun getCaptureMode(): String
    fun onPendingAuthRequest(prompt: PendingAuthPrompt)
    fun onAuthPromptDismissed()
    fun onPendingFileOffer(prompt: PendingFileOfferPrompt)
    fun onClientConnected(clientName: String, clientIp: String, clientId: String)
    fun onClientDisconnected(reason: String)
    fun onRequestKeyFrame()
    fun onVideoPresetChanged(preset: String, targetFps: Int?)
    fun onVideoPauseChanged(paused: Boolean)
    fun onGestureInput(gesture: InputGesturePayload): Boolean
    fun onTouchInput(touch: InputTouchPayload): Boolean
    fun onKeyInput(key: InputKeyPayload): Boolean
    fun onClipboardReceived(text: String)
}

/**
 * Server WebSocket TLS (wss://) menggunakan Ktor Netty dengan dua endpoint terpisah:
 * - /ws/control : handshake, auth (SAS/PBKDF2+HMAC/Accept-Reject), video H.264, input, clipboard, ping/pong
 * - /ws/file    : transfer file dua arah tanpa menghambat streaming video (Zero HoL Blocking)
 */
class HostWebSocketServer(
    private val port: Int = ProtocolConstants.DEFAULT_PORT,
    private val tlsIdentity: TlsIdentity,
    private val store: MoremtaStore,
    private val passwordStore: SecurePasswordStore,
    private val fileTransferManager: FileTransferManager,
    private val callbacks: HostServerCallbacks,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>? = null
    private val activeControlSession = AtomicReference<DefaultWebSocketServerSession?>(null)
    private val activeFileSession = AtomicReference<DefaultWebSocketServerSession?>(null)
    private val validFileTokens = ConcurrentHashMap<String, String>() // token -> clientId
    private val rateLimiter = AuthRateLimiter()

    private val outboundVideoQueue = Channel<ByteArray>(
        capacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val isBusy: Boolean
        get() = activeControlSession.get() != null

    fun start() {
        if (server != null) return
        val embedded = embeddedServer(
            Netty,
            environment = applicationEnvironment {},
            configure = {
                sslConnector(
                    keyStore = tlsIdentity.keyStore,
                    keyAlias = tlsIdentity.keyAlias,
                    keyStorePassword = { tlsIdentity.password },
                    privateKeyPassword = { tlsIdentity.password },
                ) {
                    host = "0.0.0.0"
                    this.port = this@HostWebSocketServer.port
                }
            },
        ) {
            install(WebSockets) {
                pingPeriod = 15.seconds
                timeout = 30.seconds
                maxFrameSize = 4 * 1024 * 1024
                masking = false
            }

            routing {
                webSocket(ProtocolConstants.WS_CONTROL_PATH) {
                    handleControlSession(this)
                }
                webSocket(ProtocolConstants.WS_FILE_PATH) {
                    handleFileSession(this)
                }
            }
        }
        embedded.start(wait = false)
        server = embedded
        store.appendLog("Server WSS aktif di port $port (fp=${tlsIdentity.fingerprintSha256Hex.take(16)}...)")
        Log.i(TAG, "HostWebSocketServer (WSS) berjalan di port $port")
    }

    fun enqueueVideoPacket(packet: ByteArray) {
        if (activeControlSession.get() == null) return
        outboundVideoQueue.trySend(packet)
    }

    fun notifyVideoConfig(cfg: EncodedVideoConfig) {
        val session = activeControlSession.get() ?: return
        scope.launch {
            runCatching {
                sendEnvelope(
                    session,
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
        }
    }

    fun notifyHostState(state: HostStatePayload) {
        val session = activeControlSession.get() ?: return
        scope.launch {
            runCatching {
                sendEnvelope(session, "host_state", ProtocolJson.encodeToJsonElement(state))
            }
        }
    }

    fun sendClipboardToController(text: String) {
        val session = activeControlSession.get() ?: return
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > ProtocolConstants.MAX_CLIPBOARD_BYTES) return
        scope.launch {
            runCatching {
                sendEnvelope(
                    session,
                    "clipboard_sync",
                    ProtocolJson.encodeToJsonElement(ClipboardSyncPayload(text = text)),
                )
            }
        }
    }

    fun sendFileToController(file: File, mimeType: String = "application/octet-stream") {
        val session = activeFileSession.get() ?: return
        scope.launch {
            val transferId = UUID.randomUUID()
            val sha = FileTransferManager.computeFileSha256(file)
            val size = file.length()
            fileTransferManager.recordOutgoingProgress(
                transferId = transferId.toString(),
                fileName = file.name,
                mimeType = mimeType,
                sizeBytes = size,
                bytesSent = 0L,
                sha256 = sha,
                status = TransferStatus.OFFERED,
            )
            sendEnvelope(
                session,
                "file_offer",
                ProtocolJson.encodeToJsonElement(
                    FileOfferPayload(
                        transferId = transferId.toString(),
                        fileName = file.name,
                        mimeType = mimeType,
                        sizeBytes = size,
                        sha256 = sha,
                        chunkSize = ProtocolConstants.FILE_CHUNK_SIZE,
                    ),
                ),
            )
            outgoingPendingFiles[transferId.toString()] = Triple(file, mimeType, sha)
        }
    }

    private val outgoingPendingFiles = ConcurrentHashMap<String, Triple<File, String, String>>()
    private val cancelledTransfers = ConcurrentHashMap.newKeySet<String>()

    fun cancelActiveTransfer(transferId: String) {
        cancelledTransfers.add(transferId)
        fileTransferManager.cancelTransfer(transferId)
        val session = activeFileSession.get() ?: return
        scope.launch {
            runCatching {
                sendEnvelope(
                    session,
                    "file_cancel",
                    ProtocolJson.encodeToJsonElement(FileCancelPayload(transferId = transferId)),
                )
            }
        }
    }

    fun stop() {
        val current = activeControlSession.getAndSet(null)
        val currentFile = activeFileSession.getAndSet(null)
        scope.launch {
            if (current != null) {
                runCatching {
                    sendEnvelope(
                        current,
                        "disconnect",
                        ProtocolJson.encodeToJsonElement(DisconnectPayload(reason = "HOST_STOPPED")),
                    )
                    current.close(CloseReason(CloseReason.Codes.NORMAL, "Host stopped"))
                }
            }
            if (currentFile != null) {
                runCatching {
                    currentFile.close(CloseReason(CloseReason.Codes.NORMAL, "Host stopped"))
                }
            }
        }
        runCatching { server?.stop(300, 1000) }
        server = null
        scope.cancel()
        Log.i(TAG, "HostWebSocketServer dihentikan")
    }

    private suspend fun handleControlSession(session: DefaultWebSocketServerSession) {
        val remoteIp = session.call.request.origin.remoteAddress
        if (!activeControlSession.compareAndSet(null, session)) {
            sendError(
                session = session,
                code = ErrorCodes.HOST_BUSY,
                message = "Perangkat sedang dipakai oleh controller lain.",
                recoverable = false,
            )
            session.close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "Host busy"))
            return
        }

        while (outboundVideoQueue.tryReceive().isSuccess) {
            // drain stale frames
        }

        var authenticated = false
        var helloPayload: HelloPayload? = null
        var serverNonce = ""
        var sasCode = ""
        var isTrustedClient = false
        var disconnectReason = "CLOSED"
        var senderJob: kotlinx.coroutines.Job? = null

        try {
            for (frame in session.incoming) {
                if (frame !is Frame.Text) continue
                val envelope = runCatching {
                    ProtocolJson.decodeFromString<MessageEnvelope>(frame.readText())
                }.getOrNull()

                if (envelope == null) {
                    sendError(session, ErrorCodes.INTERNAL, "Format pesan JSON tidak valid.", recoverable = true)
                    continue
                }

                if (!isProtocolVersionCompatible(envelope.v)) {
                    sendError(
                        session = session,
                        code = ErrorCodes.PROTOCOL_VERSION_MISMATCH,
                        message = "Versi aplikasi tidak cocok. Silakan perbarui aplikasi Moremta di kedua perangkat.",
                        recoverable = false,
                    )
                    disconnectReason = "VERSION_MISMATCH"
                    session.close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "Version mismatch"))
                    break
                }

                when (envelope.type) {
                    "hello" -> {
                        val hello = runCatching {
                            ProtocolJson.decodeFromJsonElement<HelloPayload>(envelope.payload)
                        }.getOrNull()
                        if (hello == null) {
                            sendError(session, ErrorCodes.INTERNAL, "Payload hello tidak valid.", recoverable = false)
                            break
                        }

                        val persisted = store.state.value
                        if (hello.connectMethod == "ip" && !persisted.settings.allowIpConnect) {
                            sendError(
                                session = session,
                                code = ErrorCodes.IP_CONNECT_DISABLED,
                                message = "Sambung lewat IP dinonaktifkan oleh pemilik HP.",
                                recoverable = false,
                            )
                            session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "IP connect disabled"))
                            break
                        }

                        helloPayload = hello
                        serverNonce = CryptoUtils.generateRandomHex(32)
                        val clientNonce = hello.clientNonce.ifBlank { CryptoUtils.generateRandomHex(32) }
                        sasCode = CryptoUtils.computeSasCode(
                            certFingerprintHex = tlsIdentity.fingerprintSha256Hex,
                            clientNonceHex = clientNonce,
                            serverNonceHex = serverNonce,
                        )
                        isTrustedClient = store.isClientTrusted(hello.clientId)

                        val pwdRecord = if (persisted.settings.passwordEnabled) passwordStore.loadRecord() else null
                        val modes = buildList {
                            if (persisted.settings.requireAcceptReject || pwdRecord == null) add("accept_reject")
                            if (pwdRecord != null) add("password")
                        }

                        sendEnvelope(
                            session = session,
                            type = "hello_ack",
                            id = envelope.id,
                            payload = ProtocolJson.encodeToJsonElement(
                                HelloAckPayload(
                                    hostUuid = persisted.hostUuid,
                                    hostId = persisted.deviceId9,
                                    hostName = persisted.settings.deviceName,
                                    appVersion = BuildConfig.VERSION_NAME,
                                    serverNonce = serverNonce,
                                    certFingerprint = tlsIdentity.fingerprintSha256Hex,
                                    isTrustedClient = isTrustedClient,
                                    requireSasVerification = !isTrustedClient,
                                    viewOnly = persisted.settings.viewOnlyDefault,
                                    supportedAuthModes = modes,
                                ),
                            ),
                        )

                        sendEnvelope(
                            session = session,
                            type = "auth_challenge",
                            payload = ProtocolJson.encodeToJsonElement(
                                AuthChallengePayload(
                                    modes = modes,
                                    passwordSalt = pwdRecord?.saltHex,
                                    pbkdf2Iterations = pwdRecord?.iterations ?: ProtocolConstants.PBKDF2_ITERATIONS,
                                    acceptTimeoutSeconds = ProtocolConstants.ACCEPT_TIMEOUT_SECONDS,
                                ),
                            ),
                        )
                    }

                    "auth_request" -> {
                        val hello = helloPayload ?: continue
                        val req = runCatching {
                            ProtocolJson.decodeFromJsonElement<AuthRequestPayload>(envelope.payload)
                        }.getOrNull() ?: continue

                        val retryAfter = rateLimiter.checkRetryAfterSeconds(hello.clientId, remoteIp)
                        if (retryAfter > 0) {
                            sendEnvelope(
                                session = session,
                                type = "auth_reject",
                                id = envelope.id,
                                payload = ProtocolJson.encodeToJsonElement(
                                    AuthRejectPayload(reason = "RATE_LIMITED", retryAfterSeconds = retryAfter),
                                ),
                            )
                            sendError(
                                session = session,
                                code = ErrorCodes.RATE_LIMITED,
                                message = "Terlalu banyak percobaan gagal. Coba lagi dalam $retryAfter detik.",
                                recoverable = false,
                                retryAfterSeconds = retryAfter,
                            )
                            session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Rate limited"))
                            break
                        }

                        val authOk: Boolean
                        var rejectReason = "USER_REJECTED"

                        if (req.mode == "password") {
                            val proof = req.passwordProof.orEmpty()
                            val ok = passwordStore.verifyProof(
                                proofHex = proof,
                                serverNonceHex = serverNonce,
                                clientNonceHex = hello.clientNonce,
                                certFingerprintHex = tlsIdentity.fingerprintSha256Hex,
                            )
                            if (ok) {
                                rateLimiter.recordSuccess(hello.clientId, remoteIp)
                                authOk = true
                            } else {
                                val lockedSec = rateLimiter.recordFailure(hello.clientId, remoteIp)
                                rejectReason = if (lockedSec > 0) "RATE_LIMITED" else "INVALID_PASSWORD"
                                sendEnvelope(
                                    session = session,
                                    type = "auth_reject",
                                    id = envelope.id,
                                    payload = ProtocolJson.encodeToJsonElement(
                                        AuthRejectPayload(reason = rejectReason, retryAfterSeconds = lockedSec),
                                    ),
                                )
                                sendError(
                                    session = session,
                                    code = if (lockedSec > 0) ErrorCodes.RATE_LIMITED else ErrorCodes.AUTH_FAILED,
                                    message = if (lockedSec > 0) {
                                        "Password salah terlalu banyak kali. Diblokir $lockedSec detik."
                                    } else {
                                        "Password salah."
                                    },
                                    recoverable = lockedSec == 0,
                                    retryAfterSeconds = lockedSec.takeIf { it > 0 },
                                )
                                continue
                            }
                        } else {
                            // Mode accept_reject: tampilkan popup Terima/Tolak dengan countdown 30 detik
                            val deferred = CompletableDeferred<Boolean>()
                            callbacks.onPendingAuthRequest(
                                PendingAuthPrompt(
                                    clientId = hello.clientId,
                                    clientName = hello.clientName.ifBlank { "Controller" },
                                    clientIp = remoteIp,
                                    platform = hello.platform,
                                    sasCode = sasCode,
                                    requireSas = !isTrustedClient,
                                    timeoutSeconds = ProtocolConstants.ACCEPT_TIMEOUT_SECONDS,
                                    decision = deferred,
                                ),
                            )
                            val decision = withTimeoutOrNull(ProtocolConstants.ACCEPT_TIMEOUT_SECONDS * 1000L) {
                                deferred.await()
                            }
                            callbacks.onAuthPromptDismissed()
                            if (decision == true) {
                                authOk = true
                            } else {
                                authOk = false
                                rejectReason = if (decision == null) "TIMEOUT" else "USER_REJECTED"
                            }
                        }

                        if (!authOk) {
                            sendEnvelope(
                                session = session,
                                type = "auth_reject",
                                id = envelope.id,
                                payload = ProtocolJson.encodeToJsonElement(
                                    AuthRejectPayload(reason = rejectReason),
                                ),
                            )
                            sendError(
                                session = session,
                                code = if (rejectReason == "TIMEOUT") ErrorCodes.AUTH_TIMEOUT else ErrorCodes.AUTH_REJECTED,
                                message = if (rejectReason == "TIMEOUT") {
                                    "Permintaan koneksi habis waktu (30 detik)."
                                } else {
                                    "Permintaan koneksi ditolak oleh pemilik HP."
                                },
                                recoverable = false,
                            )
                            session.close(CloseReason(CloseReason.Codes.NORMAL, rejectReason))
                            break
                        }

                        // Autentikasi berhasil!
                        authenticated = true
                        if (req.rememberDevice) {
                            store.trustClient(
                                TrustedClient(
                                    clientId = hello.clientId,
                                    clientName = hello.clientName.ifBlank { "Controller" },
                                    platform = hello.platform,
                                ),
                            )
                        }
                        val sessionId = UUID.randomUUID().toString()
                        val fileToken = CryptoUtils.generateRandomHex(32)
                        validFileTokens[fileToken] = hello.clientId
                        val viewOnly = store.state.value.settings.viewOnlyDefault

                        sendEnvelope(
                            session = session,
                            type = "auth_accept",
                            id = envelope.id,
                            payload = ProtocolJson.encodeToJsonElement(
                                AuthAcceptPayload(
                                    sessionId = sessionId,
                                    fileTransferToken = fileToken,
                                    viewOnly = viewOnly,
                                    trusted = isTrustedClient || req.rememberDevice,
                                    capabilities = CapabilitiesPayload(
                                        touch = callbacks.isAccessibilityActive() && !viewOnly,
                                        keyboard = callbacks.isAccessibilityActive() && !viewOnly,
                                        clipboard = true,
                                        fileTransfer = true,
                                        emergencyScreenshot = store.state.value.settings.enableEmergencyScreenshot,
                                    ),
                                ),
                            ),
                        )

                        callbacks.getVideoConfig()?.let { cfg ->
                            sendEnvelope(
                                session = session,
                                type = "video_config",
                                payload = ProtocolJson.encodeToJsonElement(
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

                        sendEnvelope(
                            session = session,
                            type = "host_state",
                            payload = ProtocolJson.encodeToJsonElement(
                                HostStatePayload(
                                    screenLocked = false,
                                    captureActive = callbacks.isCaptureActive(),
                                    captureMode = callbacks.getCaptureMode(),
                                    accessibilityActive = callbacks.isAccessibilityActive(),
                                    viewOnly = viewOnly,
                                ),
                            ),
                        )

                        callbacks.onClientConnected(
                            hello.clientName.ifBlank { "Controller" },
                            remoteIp,
                            hello.clientId,
                        )

                        callbacks.getCachedConfigPacket()?.let { configPacket ->
                            session.send(Frame.Binary(true, configPacket))
                        }

                        senderJob = session.launch {
                            for (packet in outboundVideoQueue) {
                                session.send(Frame.Binary(true, packet))
                            }
                        }

                        callbacks.onRequestKeyFrame()
                        session.launch {
                            delay(300)
                            callbacks.onRequestKeyFrame()
                        }
                    }

                    "ping" -> {
                        val ping = runCatching {
                            ProtocolJson.decodeFromJsonElement<PingPayload>(envelope.payload)
                        }.getOrNull()
                        if (ping != null) {
                            sendEnvelope(
                                session = session,
                                type = "pong",
                                id = envelope.id,
                                payload = ProtocolJson.encodeToJsonElement(
                                    PongPayload(seq = ping.seq, echoSentAtMs = ping.sentAtMs),
                                ),
                            )
                        }
                    }

                    "video_control" -> {
                        if (!authenticated) continue
                        val ctrl = runCatching {
                            ProtocolJson.decodeFromJsonElement<VideoControlPayload>(envelope.payload)
                        }.getOrNull() ?: continue
                        when (ctrl.action) {
                            "request_keyframe" -> callbacks.onRequestKeyFrame()
                            "set_preset" -> ctrl.preset?.let { callbacks.onVideoPresetChanged(it, ctrl.targetFps) }
                            "pause" -> callbacks.onVideoPauseChanged(true)
                            "resume" -> callbacks.onVideoPauseChanged(false)
                        }
                    }

                    "input_gesture" -> {
                        if (!authenticated) continue
                        if (store.state.value.settings.viewOnlyDefault) {
                            sendError(session, ErrorCodes.VIEW_ONLY, "Host sedang dalam mode Lihat Saja.", recoverable = true)
                            continue
                        }
                        val gesture = runCatching {
                            ProtocolJson.decodeFromJsonElement<InputGesturePayload>(envelope.payload)
                        }.getOrNull() ?: continue
                        if (!callbacks.onGestureInput(gesture)) {
                            sendError(
                                session,
                                ErrorCodes.ACCESSIBILITY_DISABLED,
                                "Layanan Aksesibilitas Moremta belum aktif di HP.",
                                recoverable = true,
                            )
                        }
                    }

                    "input_touch" -> {
                        if (!authenticated) continue
                        if (store.state.value.settings.viewOnlyDefault) {
                            sendError(session, ErrorCodes.VIEW_ONLY, "Host sedang dalam mode Lihat Saja.", recoverable = true)
                            continue
                        }
                        val touch = runCatching {
                            ProtocolJson.decodeFromJsonElement<InputTouchPayload>(envelope.payload)
                        }.getOrNull() ?: continue
                        callbacks.onTouchInput(touch)
                    }

                    "input_key" -> {
                        if (!authenticated) continue
                        if (store.state.value.settings.viewOnlyDefault) {
                            sendError(session, ErrorCodes.VIEW_ONLY, "Host sedang dalam mode Lihat Saja.", recoverable = true)
                            continue
                        }
                        val key = runCatching {
                            ProtocolJson.decodeFromJsonElement<InputKeyPayload>(envelope.payload)
                        }.getOrNull() ?: continue
                        if (!callbacks.onKeyInput(key)) {
                            sendError(
                                session,
                                ErrorCodes.ACCESSIBILITY_DISABLED,
                                "Layanan Aksesibilitas Moremta belum aktif di HP.",
                                recoverable = true,
                            )
                        }
                    }

                    "clipboard_sync" -> {
                        if (!authenticated) continue
                        val clip = runCatching {
                            ProtocolJson.decodeFromJsonElement<ClipboardSyncPayload>(envelope.payload)
                        }.getOrNull() ?: continue
                        if (clip.text.toByteArray(Charsets.UTF_8).size <= ProtocolConstants.MAX_CLIPBOARD_BYTES) {
                            callbacks.onClipboardReceived(clip.text)
                        }
                    }

                    "disconnect" -> {
                        disconnectReason = "CLIENT_DISCONNECTED"
                        session.close(CloseReason(CloseReason.Codes.NORMAL, "Client disconnected"))
                        break
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sesi kontrol berakhir: ${e.message}")
            disconnectReason = e.message ?: "CONNECTION_LOST"
        } finally {
            callbacks.onAuthPromptDismissed()
            senderJob?.cancel()
            activeControlSession.compareAndSet(session, null)
            if (authenticated) {
                callbacks.onClientDisconnected(disconnectReason)
            }
        }
    }

    private suspend fun handleFileSession(session: DefaultWebSocketServerSession) {
        activeFileSession.set(session)
        var authorizedClientId: String? = null
        var clientName = "Controller"

        try {
            for (frame in session.incoming) {
                when (frame) {
                    is Frame.Text -> {
                        val envelope = runCatching {
                            ProtocolJson.decodeFromString<MessageEnvelope>(frame.readText())
                        }.getOrNull() ?: continue

                        when (envelope.type) {
                            "hello" -> {
                                val hello = runCatching {
                                    ProtocolJson.decodeFromJsonElement<HelloPayload>(envelope.payload)
                                }.getOrNull() ?: continue
                                clientName = hello.clientName.ifBlank { "Controller" }
                                val token = hello.fileTransferToken
                                if (token != null && validFileTokens.containsKey(token)) {
                                    authorizedClientId = validFileTokens[token]
                                    sendEnvelope(
                                        session,
                                        "hello_ack",
                                        ProtocolJson.encodeToJsonElement(
                                            HelloAckPayload(
                                                hostUuid = store.state.value.hostUuid,
                                                hostId = store.state.value.deviceId9,
                                                hostName = store.state.value.settings.deviceName,
                                                appVersion = BuildConfig.VERSION_NAME,
                                                certFingerprint = tlsIdentity.fingerprintSha256Hex,
                                                isTrustedClient = true,
                                                requireSasVerification = false,
                                            ),
                                        ),
                                        id = envelope.id,
                                    )
                                } else {
                                    sendError(session, ErrorCodes.AUTH_FAILED, "Token transfer file tidak valid.", recoverable = false)
                                    session.close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid file token"))
                                    break
                                }
                            }

                            "file_offer" -> {
                                val clientId = authorizedClientId ?: continue
                                val offer = runCatching {
                                    ProtocolJson.decodeFromJsonElement<FileOfferPayload>(envelope.payload)
                                }.getOrNull() ?: continue

                                fileTransferManager.registerIncomingOffer(offer)
                                val autoAccept = store.state.value.settings.autoAcceptTrustedFiles &&
                                    store.isClientTrusted(clientId)

                                val accepted = if (autoAccept) {
                                    true
                                } else {
                                    val deferred = CompletableDeferred<Boolean>()
                                    callbacks.onPendingFileOffer(
                                        PendingFileOfferPrompt(offer = offer, senderName = clientName, decision = deferred),
                                    )
                                    withTimeoutOrNull(60_000L) { deferred.await() } == true
                                }

                                if (accepted) {
                                    val resumeOffset = fileTransferManager.acceptIncoming(offer)
                                    sendEnvelope(
                                        session,
                                        "file_accept",
                                        ProtocolJson.encodeToJsonElement(
                                            FileAcceptPayload(transferId = offer.transferId, resumeOffset = resumeOffset),
                                        ),
                                        id = envelope.id,
                                    )
                                } else {
                                    fileTransferManager.rejectIncoming(offer.transferId)
                                    sendEnvelope(
                                        session,
                                        "file_reject",
                                        ProtocolJson.encodeToJsonElement(
                                            FileRejectPayload(transferId = offer.transferId, reason = "USER_REJECTED"),
                                        ),
                                        id = envelope.id,
                                    )
                                }
                            }

                            "file_accept" -> {
                                val accept = runCatching {
                                    ProtocolJson.decodeFromJsonElement<FileAcceptPayload>(envelope.payload)
                                }.getOrNull() ?: continue
                                val entry = outgoingPendingFiles.remove(accept.transferId) ?: continue
                                val (file, mime, sha) = entry
                                session.launch(Dispatchers.IO) {
                                    streamOutgoingFile(session, accept.transferId, file, mime, sha, accept.resumeOffset)
                                }
                            }

                            "file_reject" -> {
                                val rej = runCatching {
                                    ProtocolJson.decodeFromJsonElement<FileRejectPayload>(envelope.payload)
                                }.getOrNull() ?: continue
                                outgoingPendingFiles.remove(rej.transferId)
                                fileTransferManager.rejectIncoming(rej.transferId)
                            }

                            "file_complete" -> {
                                val comp = runCatching {
                                    ProtocolJson.decodeFromJsonElement<FileCompletePayload>(envelope.payload)
                                }.getOrNull() ?: continue
                                val (ok, computedSha) = fileTransferManager.finalizeIncoming(comp.transferId)
                                sendEnvelope(
                                    session,
                                    "file_verify_result",
                                    ProtocolJson.encodeToJsonElement(
                                        FileVerifyResultPayload(
                                            transferId = comp.transferId,
                                            ok = ok,
                                            computedSha256 = computedSha,
                                        ),
                                    ),
                                )
                            }

                            "file_verify_result" -> {
                                val res = runCatching {
                                    ProtocolJson.decodeFromJsonElement<FileVerifyResultPayload>(envelope.payload)
                                }.getOrNull() ?: continue
                                if (!res.ok) {
                                    fileTransferManager.cancelTransfer(res.transferId)
                                }
                            }

                            "file_cancel" -> {
                                val cancel = runCatching {
                                    ProtocolJson.decodeFromJsonElement<FileCancelPayload>(envelope.payload)
                                }.getOrNull() ?: continue
                                cancelledTransfers.add(cancel.transferId)
                                fileTransferManager.cancelTransfer(cancel.transferId)
                            }
                        }
                    }

                    is Frame.Binary -> {
                        if (authorizedClientId == null) continue
                        val raw = frame.readBytes()
                        if (raw.isEmpty() || raw[0] != BinaryFrameCodec.TYPE_FILE_CHUNK) continue
                        val chunk = runCatching { BinaryFrameCodec.decodeFileChunk(raw) }.getOrNull() ?: continue
                        val received = fileTransferManager.handleIncomingChunk(chunk)
                        if (received != null && received % (512 * 1024L) < chunk.payload.size) {
                            sendEnvelope(
                                session,
                                "file_progress",
                                ProtocolJson.encodeToJsonElement(
                                    FileProgressPayload(
                                        transferId = chunk.transferId.toString(),
                                        bytesReceived = received,
                                    ),
                                ),
                            )
                        }
                    }

                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Sesi file berakhir: ${e.message}")
        } finally {
            activeFileSession.compareAndSet(session, null)
        }
    }

    private suspend fun streamOutgoingFile(
        session: DefaultWebSocketServerSession,
        transferId: String,
        file: File,
        mimeType: String,
        sha256: String,
        resumeOffset: Long,
    ) {
        val uuid = UUID.fromString(transferId)
        val total = file.length()
        val buf = ByteArray(ProtocolConstants.FILE_CHUNK_SIZE)
        var offset = resumeOffset.coerceIn(0L, total)

        try {
            FileInputStream(file).use { fis ->
                if (offset > 0L) fis.skip(offset)
                while (offset < total) {
                    if (cancelledTransfers.remove(transferId)) {
                        fileTransferManager.cancelTransfer(transferId)
                        return
                    }
                    val read = fis.read(buf)
                    if (read <= 0) break
                    val chunkBytes = if (read == buf.size) buf.copyOf() else buf.copyOf(read)
                    val packet = BinaryFrameCodec.encodeFileChunk(uuid, offset, chunkBytes)
                    session.send(Frame.Binary(true, packet))
                    offset += read
                    fileTransferManager.recordOutgoingProgress(
                        transferId = transferId,
                        fileName = file.name,
                        mimeType = mimeType,
                        sizeBytes = total,
                        bytesSent = offset,
                        sha256 = sha256,
                        status = TransferStatus.TRANSFERRING,
                    )
                }
            }
            sendEnvelope(
                session,
                "file_complete",
                ProtocolJson.encodeToJsonElement(FileCompletePayload(transferId = transferId)),
            )
            fileTransferManager.recordOutgoingProgress(
                transferId = transferId,
                fileName = file.name,
                mimeType = mimeType,
                sizeBytes = total,
                bytesSent = total,
                sha256 = sha256,
                status = TransferStatus.COMPLETED,
            )
        } catch (e: Exception) {
            fileTransferManager.recordOutgoingProgress(
                transferId = transferId,
                fileName = file.name,
                mimeType = mimeType,
                sizeBytes = total,
                bytesSent = offset,
                sha256 = sha256,
                status = TransferStatus.FAILED,
                errorMessage = e.message ?: "Gagal mengirim file",
            )
        }
    }

    private suspend fun sendEnvelope(
        session: DefaultWebSocketServerSession,
        type: String,
        payload: kotlinx.serialization.json.JsonElement,
        id: String? = null,
    ) {
        val env = MessageEnvelope(
            v = ProtocolConstants.PROTOCOL_VERSION,
            type = type,
            id = id,
            ts = System.currentTimeMillis(),
            payload = payload,
        )
        session.send(Frame.Text(ProtocolJson.encodeToString(env)))
    }

    private suspend fun sendError(
        session: DefaultWebSocketServerSession,
        code: String,
        message: String,
        recoverable: Boolean,
        retryAfterSeconds: Int? = null,
    ) {
        sendEnvelope(
            session = session,
            type = "error",
            payload = ProtocolJson.encodeToJsonElement(
                ErrorPayload(
                    code = code,
                    message = message,
                    recoverable = recoverable,
                    retryAfterSeconds = retryAfterSeconds,
                ),
            ),
        )
    }

    companion object {
        private const val TAG = "MoremtaWsServer"
    }
}
