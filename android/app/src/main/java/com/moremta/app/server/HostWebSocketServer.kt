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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.DefaultSSLWebSocketServerFactory
import org.java_websocket.server.WebSocketServer
import java.io.File
import java.io.FileInputStream
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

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
 * Server WebSocket TLS (wss://) berbasis Java-WebSocket + SSLContext native Android (Conscrypt/TLS 1.3).
 * Bebas masalah Netty ALPN/epoll di Android 10–16, mendukung /ws/control & /ws/file di satu port TCP.
 */
class HostWebSocketServer(
    private val port: Int = ProtocolConstants.DEFAULT_PORT,
    private val tlsIdentity: TlsIdentity,
    private val store: MoremtaStore,
    private val passwordStore: SecurePasswordStore,
    private val fileTransferManager: FileTransferManager,
    private val callbacks: HostServerCallbacks,
) {
    private data class ControlSessionState(
        var authenticated: Boolean = false,
        var hello: HelloPayload? = null,
        var serverNonce: String = "",
        var sasCode: String = "",
        var isTrustedClient: Boolean = false,
        var senderJob: Job? = null,
    )

    private data class FileSessionState(
        var authorizedClientId: String? = null,
        var clientName: String = "Controller",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: InternalWssServer? = null
    private val activeControlConn = AtomicReference<WebSocket?>(null)
    private val activeFileConn = AtomicReference<WebSocket?>(null)
    private val controlStates = ConcurrentHashMap<WebSocket, ControlSessionState>()
    private val fileStates = ConcurrentHashMap<WebSocket, FileSessionState>()
    private val connPaths = ConcurrentHashMap<WebSocket, String>()
    private val validFileTokens = ConcurrentHashMap<String, String>()
    private val outgoingPendingFiles = ConcurrentHashMap<String, Triple<File, String, String>>()
    private val cancelledTransfers = ConcurrentHashMap.newKeySet<String>()
    private val rateLimiter = AuthRateLimiter()

    // Kapasitas 2 (DROP_OLDEST) agar antrean tidak pernah menumpuk -> latensi ultra-rendah!
    private val outboundVideoQueue = Channel<ByteArray>(
        capacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val isBusy: Boolean
        get() = activeControlConn.get() != null

    fun start() {
        if (server != null) return
        val sslContext = buildSslContext(tlsIdentity)
        val startedLatch = CountDownLatch(1)
        val startError = AtomicReference<Exception?>(null)

        val internal = InternalWssServer(
            address = InetSocketAddress("0.0.0.0", port),
            onStarted = { startedLatch.countDown() },
            onStartError = { ex ->
                startError.compareAndSet(null, ex)
                startedLatch.countDown()
            },
        )
        internal.isReuseAddr = true
        internal.connectionLostTimeout = 30
        internal.setWebSocketFactory(DefaultSSLWebSocketServerFactory(sslContext))
        internal.start()

        startedLatch.await(5, TimeUnit.SECONDS)
        startError.get()?.let { ex ->
            runCatching { internal.stop(500) }
            throw ex
        }

        server = internal
        store.appendLog("Server WSS aktif di port $port (fp=${tlsIdentity.fingerprintSha256Hex.take(16)}...)")
        Log.i(TAG, "HostWebSocketServer (WSS/Java-WebSocket) berjalan di port $port")
    }

    fun enqueueVideoPacket(packet: ByteArray) {
        if (activeControlConn.get() == null) return
        outboundVideoQueue.trySend(packet)
    }

    fun notifyVideoConfig(cfg: EncodedVideoConfig) {
        val conn = activeControlConn.get() ?: return
        sendEnvelope(
            conn,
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
        val conn = activeControlConn.get() ?: return
        sendEnvelope(conn, "host_state", ProtocolJson.encodeToJsonElement(state))
    }

    fun sendClipboardToController(text: String) {
        val conn = activeControlConn.get() ?: return
        if (text.toByteArray(Charsets.UTF_8).size > ProtocolConstants.MAX_CLIPBOARD_BYTES) return
        sendEnvelope(conn, "clipboard_sync", ProtocolJson.encodeToJsonElement(ClipboardSyncPayload(text = text)))
    }

    fun sendFileToController(file: File, mimeType: String = "application/octet-stream") {
        val conn = activeFileConn.get() ?: return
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
                conn,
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

    fun cancelActiveTransfer(transferId: String) {
        cancelledTransfers.add(transferId)
        fileTransferManager.cancelTransfer(transferId)
        val conn = activeFileConn.get() ?: return
        sendEnvelope(conn, "file_cancel", ProtocolJson.encodeToJsonElement(FileCancelPayload(transferId = transferId)))
    }

    fun stop() {
        val current = activeControlConn.getAndSet(null)
        val currentFile = activeFileConn.getAndSet(null)
        if (current != null && current.isOpen) {
            runCatching {
                sendEnvelope(current, "disconnect", ProtocolJson.encodeToJsonElement(DisconnectPayload("HOST_STOPPED")))
                current.close(1000, "Host stopped")
            }
        }
        if (currentFile != null && currentFile.isOpen) {
            runCatching { currentFile.close(1000, "Host stopped") }
        }
        runCatching { server?.stop(1000) }
        server = null
        scope.cancel()
        Log.i(TAG, "HostWebSocketServer dihentikan")
    }

    private inner class InternalWssServer(
        address: InetSocketAddress,
        private val onStarted: () -> Unit,
        private val onStartError: (Exception) -> Unit,
    ) : WebSocketServer(address) {

        override fun onStart() {
            onStarted()
        }

        override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
            val path = handshake.resourceDescriptor.substringBefore('?')
            connPaths[conn] = path
            if (path == ProtocolConstants.WS_FILE_PATH) {
                activeFileConn.set(conn)
                fileStates[conn] = FileSessionState()
                return
            }

            // Default: /ws/control
            if (!activeControlConn.compareAndSet(null, conn)) {
                sendError(conn, ErrorCodes.HOST_BUSY, "Perangkat sedang dipakai oleh controller lain.", recoverable = false)
                conn.close(1013, "Host busy")
                return
            }
            while (outboundVideoQueue.tryReceive().isSuccess) {
                // drain stale frames
            }
            controlStates[conn] = ControlSessionState()
        }

        override fun onMessage(conn: WebSocket, message: String) {
            val path = connPaths[conn]
            scope.launch {
                if (path == ProtocolConstants.WS_FILE_PATH) {
                    handleFileText(conn, message)
                } else {
                    handleControlText(conn, message)
                }
            }
        }

        override fun onMessage(conn: WebSocket, bytes: ByteBuffer) {
            val path = connPaths[conn]
            if (path != ProtocolConstants.WS_FILE_PATH) return
            val st = fileStates[conn] ?: return
            if (st.authorizedClientId == null) return

            val raw = ByteArray(bytes.remaining()).also { bytes.get(it) }
            if (raw.isEmpty() || raw[0] != BinaryFrameCodec.TYPE_FILE_CHUNK) return
            val chunk = runCatching { BinaryFrameCodec.decodeFileChunk(raw) }.getOrNull() ?: return
            val received = fileTransferManager.handleIncomingChunk(chunk)
            if (received != null && received % (512 * 1024L) < chunk.payload.size) {
                sendEnvelope(
                    conn,
                    "file_progress",
                    ProtocolJson.encodeToJsonElement(
                        FileProgressPayload(transferId = chunk.transferId.toString(), bytesReceived = received),
                    ),
                )
            }
        }

        override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
            val path = connPaths.remove(conn)
            if (path == ProtocolConstants.WS_FILE_PATH) {
                fileStates.remove(conn)
                activeFileConn.compareAndSet(conn, null)
                return
            }
            val st = controlStates.remove(conn)
            st?.senderJob?.cancel()
            callbacks.onAuthPromptDismissed()
            activeControlConn.compareAndSet(conn, null)
            if (st?.authenticated == true) {
                callbacks.onClientDisconnected(reason.ifBlank { "CLOSED" })
            }
        }

        override fun onError(conn: WebSocket?, ex: Exception) {
            Log.w(TAG, "WSS server error: ${ex.message}")
            if (conn == null) {
                onStartError(ex)
            }
        }
    }

    private suspend fun handleControlText(conn: WebSocket, text: String) {
        val st = controlStates[conn] ?: return
        val remoteIp = conn.remoteSocketAddress?.address?.hostAddress ?: "unknown"
        val envelope = runCatching { ProtocolJson.decodeFromString<MessageEnvelope>(text) }.getOrNull()
        if (envelope == null) {
            sendError(conn, ErrorCodes.INTERNAL, "Format pesan JSON tidak valid.", recoverable = true)
            return
        }
        if (!isProtocolVersionCompatible(envelope.v)) {
            sendError(
                conn,
                ErrorCodes.PROTOCOL_VERSION_MISMATCH,
                "Versi aplikasi tidak cocok. Silakan perbarui aplikasi Moremta di kedua perangkat.",
                recoverable = false,
            )
            conn.close(1002, "Version mismatch")
            return
        }

        when (envelope.type) {
            "hello" -> {
                val hello = runCatching { ProtocolJson.decodeFromJsonElement<HelloPayload>(envelope.payload) }.getOrNull()
                if (hello == null) {
                    sendError(conn, ErrorCodes.INTERNAL, "Payload hello tidak valid.", recoverable = false)
                    return
                }
                val persisted = store.state.value
                if (hello.connectMethod == "ip" && !persisted.settings.allowIpConnect) {
                    sendError(conn, ErrorCodes.IP_CONNECT_DISABLED, "Sambung lewat IP dinonaktifkan oleh pemilik HP.", recoverable = false)
                    conn.close(1008, "IP connect disabled")
                    return
                }
                st.hello = hello
                st.serverNonce = CryptoUtils.generateRandomHex(32)
                val cNonce = hello.clientNonce.ifBlank { CryptoUtils.generateRandomHex(32) }
                st.sasCode = CryptoUtils.computeSasCode(tlsIdentity.fingerprintSha256Hex, cNonce, st.serverNonce)
                st.isTrustedClient = store.isClientTrusted(hello.clientId)

                val pwdRecord = if (persisted.settings.passwordEnabled) passwordStore.loadRecord() else null
                val modes = buildList {
                    if (persisted.settings.requireAcceptReject || pwdRecord == null) add("accept_reject")
                    if (pwdRecord != null) add("password")
                }

                sendEnvelope(
                    conn,
                    "hello_ack",
                    ProtocolJson.encodeToJsonElement(
                        HelloAckPayload(
                            hostUuid = persisted.hostUuid,
                            hostId = persisted.deviceId9,
                            hostName = persisted.settings.deviceName,
                            appVersion = BuildConfig.VERSION_NAME,
                            serverNonce = st.serverNonce,
                            certFingerprint = tlsIdentity.fingerprintSha256Hex,
                            isTrustedClient = st.isTrustedClient,
                            requireSasVerification = !st.isTrustedClient,
                            viewOnly = persisted.settings.viewOnlyDefault,
                            supportedAuthModes = modes,
                        ),
                    ),
                    id = envelope.id,
                )

                sendEnvelope(
                    conn,
                    "auth_challenge",
                    ProtocolJson.encodeToJsonElement(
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
                val hello = st.hello ?: return
                val req = runCatching { ProtocolJson.decodeFromJsonElement<AuthRequestPayload>(envelope.payload) }.getOrNull() ?: return

                val retryAfter = rateLimiter.checkRetryAfterSeconds(hello.clientId, remoteIp)
                if (retryAfter > 0) {
                    sendEnvelope(conn, "auth_reject", ProtocolJson.encodeToJsonElement(AuthRejectPayload("RATE_LIMITED", retryAfter)), id = envelope.id)
                    sendError(conn, ErrorCodes.RATE_LIMITED, "Terlalu banyak percobaan gagal. Coba lagi dalam $retryAfter detik.", recoverable = false, retryAfterSeconds = retryAfter)
                    conn.close(1008, "Rate limited")
                    return
                }

                val authOk: Boolean
                var rejectReason = "USER_REJECTED"

                if (req.mode == "password") {
                    val ok = passwordStore.verifyProof(
                        proofHex = req.passwordProof.orEmpty(),
                        serverNonceHex = st.serverNonce,
                        clientNonceHex = hello.clientNonce,
                        certFingerprintHex = tlsIdentity.fingerprintSha256Hex,
                    )
                    if (ok) {
                        rateLimiter.recordSuccess(hello.clientId, remoteIp)
                        // Jika passwordAutoApprove aktif, langsung masuk tanpa popup Terima/Tolak!
                        if (store.state.value.settings.passwordAutoApprove) {
                            authOk = true
                        } else {
                            val deferred = CompletableDeferred<Boolean>()
                            callbacks.onPendingAuthRequest(
                                PendingAuthPrompt(
                                    clientId = hello.clientId,
                                    clientName = hello.clientName.ifBlank { "Controller" },
                                    clientIp = remoteIp,
                                    platform = hello.platform,
                                    sasCode = st.sasCode,
                                    requireSas = !st.isTrustedClient,
                                    timeoutSeconds = ProtocolConstants.ACCEPT_TIMEOUT_SECONDS,
                                    decision = deferred,
                                ),
                            )
                            val decision = withTimeoutOrNull(ProtocolConstants.ACCEPT_TIMEOUT_SECONDS * 1000L) {
                                deferred.await()
                            }
                            callbacks.onAuthPromptDismissed()
                            authOk = decision == true
                            if (!authOk) rejectReason = if (decision == null) "TIMEOUT" else "USER_REJECTED"
                        }
                    } else {
                        val lockedSec = rateLimiter.recordFailure(hello.clientId, remoteIp)
                        rejectReason = if (lockedSec > 0) "RATE_LIMITED" else "INVALID_PASSWORD"
                        sendEnvelope(conn, "auth_reject", ProtocolJson.encodeToJsonElement(AuthRejectPayload(rejectReason, lockedSec)), id = envelope.id)
                        sendError(
                            conn,
                            if (lockedSec > 0) ErrorCodes.RATE_LIMITED else ErrorCodes.AUTH_FAILED,
                            if (lockedSec > 0) "Password salah terlalu banyak kali. Diblokir $lockedSec detik." else "Password salah.",
                            recoverable = lockedSec == 0,
                            retryAfterSeconds = lockedSec.takeIf { it > 0 },
                        )
                        return
                    }
                } else {
                    val deferred = CompletableDeferred<Boolean>()
                    callbacks.onPendingAuthRequest(
                        PendingAuthPrompt(
                            clientId = hello.clientId,
                            clientName = hello.clientName.ifBlank { "Controller" },
                            clientIp = remoteIp,
                            platform = hello.platform,
                            sasCode = st.sasCode,
                            requireSas = !st.isTrustedClient,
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
                    sendEnvelope(conn, "auth_reject", ProtocolJson.encodeToJsonElement(AuthRejectPayload(rejectReason)), id = envelope.id)
                    sendError(
                        conn,
                        if (rejectReason == "TIMEOUT") ErrorCodes.AUTH_TIMEOUT else ErrorCodes.AUTH_REJECTED,
                        if (rejectReason == "TIMEOUT") "Permintaan koneksi habis waktu (30 detik)." else "Permintaan koneksi ditolak oleh pemilik HP.",
                        recoverable = false,
                    )
                    conn.close(1000, rejectReason)
                    return
                }

                st.authenticated = true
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
                    conn,
                    "auth_accept",
                    ProtocolJson.encodeToJsonElement(
                        AuthAcceptPayload(
                            sessionId = sessionId,
                            fileTransferToken = fileToken,
                            viewOnly = viewOnly,
                            trusted = st.isTrustedClient || req.rememberDevice,
                            capabilities = CapabilitiesPayload(
                                touch = callbacks.isAccessibilityActive() && !viewOnly,
                                keyboard = callbacks.isAccessibilityActive() && !viewOnly,
                                clipboard = true,
                                fileTransfer = true,
                                emergencyScreenshot = store.state.value.settings.enableEmergencyScreenshot,
                            ),
                        ),
                    ),
                    id = envelope.id,
                )

                callbacks.getVideoConfig()?.let { cfg ->
                    sendEnvelope(
                        conn,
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

                sendEnvelope(
                    conn,
                    "host_state",
                    ProtocolJson.encodeToJsonElement(
                        HostStatePayload(
                            screenLocked = false,
                            captureActive = callbacks.isCaptureActive(),
                            captureMode = callbacks.getCaptureMode(),
                            accessibilityActive = callbacks.isAccessibilityActive(),
                            viewOnly = viewOnly,
                        ),
                    ),
                )

                callbacks.onClientConnected(hello.clientName.ifBlank { "Controller" }, remoteIp, hello.clientId)

                callbacks.getCachedConfigPacket()?.let { configPacket ->
                    if (conn.isOpen) runCatching { conn.send(configPacket) }
                }

                st.senderJob = scope.launch {
                    for (packet in outboundVideoQueue) {
                        if (!conn.isOpen) break
                        runCatching { conn.send(packet) }
                    }
                }

                callbacks.onRequestKeyFrame()
                scope.launch {
                    delay(300)
                    callbacks.onRequestKeyFrame()
                }
            }

            "ping" -> {
                val ping = runCatching { ProtocolJson.decodeFromJsonElement<PingPayload>(envelope.payload) }.getOrNull() ?: return
                sendEnvelope(conn, "pong", ProtocolJson.encodeToJsonElement(PongPayload(ping.seq, ping.sentAtMs)), id = envelope.id)
            }

            "video_control" -> {
                if (!st.authenticated) return
                val ctrl = runCatching { ProtocolJson.decodeFromJsonElement<VideoControlPayload>(envelope.payload) }.getOrNull() ?: return
                when (ctrl.action) {
                    "request_keyframe" -> callbacks.onRequestKeyFrame()
                    "set_preset" -> ctrl.preset?.let { callbacks.onVideoPresetChanged(it, ctrl.targetFps) }
                    "pause" -> callbacks.onVideoPauseChanged(true)
                    "resume" -> callbacks.onVideoPauseChanged(false)
                }
            }

            "input_gesture" -> {
                if (!st.authenticated) return
                if (store.state.value.settings.viewOnlyDefault) {
                    sendError(conn, ErrorCodes.VIEW_ONLY, "Host sedang dalam mode Lihat Saja.", recoverable = true)
                    return
                }
                val gesture = runCatching { ProtocolJson.decodeFromJsonElement<InputGesturePayload>(envelope.payload) }.getOrNull() ?: return
                if (!callbacks.onGestureInput(gesture)) {
                    sendError(conn, ErrorCodes.ACCESSIBILITY_DISABLED, "Layanan Aksesibilitas Moremta belum aktif di HP.", recoverable = true)
                }
            }

            "input_touch" -> {
                if (!st.authenticated || store.state.value.settings.viewOnlyDefault) return
                val touch = runCatching { ProtocolJson.decodeFromJsonElement<InputTouchPayload>(envelope.payload) }.getOrNull() ?: return
                callbacks.onTouchInput(touch)
            }

            "input_key" -> {
                if (!st.authenticated) return
                if (store.state.value.settings.viewOnlyDefault) {
                    sendError(conn, ErrorCodes.VIEW_ONLY, "Host sedang dalam mode Lihat Saja.", recoverable = true)
                    return
                }
                val key = runCatching { ProtocolJson.decodeFromJsonElement<InputKeyPayload>(envelope.payload) }.getOrNull() ?: return
                if (!callbacks.onKeyInput(key)) {
                    sendError(conn, ErrorCodes.ACCESSIBILITY_DISABLED, "Layanan Aksesibilitas Moremta belum aktif di HP.", recoverable = true)
                }
            }

            "clipboard_sync" -> {
                if (!st.authenticated) return
                val clip = runCatching { ProtocolJson.decodeFromJsonElement<ClipboardSyncPayload>(envelope.payload) }.getOrNull() ?: return
                if (clip.text.toByteArray(Charsets.UTF_8).size <= ProtocolConstants.MAX_CLIPBOARD_BYTES) {
                    callbacks.onClipboardReceived(clip.text)
                }
            }

            "disconnect" -> {
                conn.close(1000, "Client disconnected")
            }
        }
    }

    private suspend fun handleFileText(conn: WebSocket, text: String) {
        val st = fileStates[conn] ?: return
        val envelope = runCatching { ProtocolJson.decodeFromString<MessageEnvelope>(text) }.getOrNull() ?: return
        when (envelope.type) {
            "hello" -> {
                val hello = runCatching { ProtocolJson.decodeFromJsonElement<HelloPayload>(envelope.payload) }.getOrNull() ?: return
                st.clientName = hello.clientName.ifBlank { "Controller" }
                val token = hello.fileTransferToken
                if (token != null && validFileTokens.containsKey(token)) {
                    st.authorizedClientId = validFileTokens[token]
                    sendEnvelope(
                        conn,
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
                    sendError(conn, ErrorCodes.AUTH_FAILED, "Token transfer file tidak valid.", recoverable = false)
                    conn.close(1008, "Invalid file token")
                }
            }

            "file_offer" -> {
                val clientId = st.authorizedClientId ?: return
                val offer = runCatching { ProtocolJson.decodeFromJsonElement<FileOfferPayload>(envelope.payload) }.getOrNull() ?: return
                fileTransferManager.registerIncomingOffer(offer)
                val autoAccept = store.state.value.settings.autoAcceptTrustedFiles && store.isClientTrusted(clientId)
                val accepted = if (autoAccept) {
                    true
                } else {
                    val deferred = CompletableDeferred<Boolean>()
                    callbacks.onPendingFileOffer(PendingFileOfferPrompt(offer, st.clientName, deferred))
                    withTimeoutOrNull(60_000L) { deferred.await() } == true
                }
                if (accepted) {
                    val resumeOffset = fileTransferManager.acceptIncoming(offer)
                    sendEnvelope(conn, "file_accept", ProtocolJson.encodeToJsonElement(FileAcceptPayload(offer.transferId, resumeOffset)), id = envelope.id)
                } else {
                    fileTransferManager.rejectIncoming(offer.transferId)
                    sendEnvelope(conn, "file_reject", ProtocolJson.encodeToJsonElement(FileRejectPayload(offer.transferId, "USER_REJECTED")), id = envelope.id)
                }
            }

            "file_accept" -> {
                val accept = runCatching { ProtocolJson.decodeFromJsonElement<FileAcceptPayload>(envelope.payload) }.getOrNull() ?: return
                val entry = outgoingPendingFiles.remove(accept.transferId) ?: return
                val (file, mime, sha) = entry
                scope.launch(Dispatchers.IO) {
                    streamOutgoingFile(conn, accept.transferId, file, mime, sha, accept.resumeOffset)
                }
            }

            "file_reject" -> {
                val rej = runCatching { ProtocolJson.decodeFromJsonElement<FileRejectPayload>(envelope.payload) }.getOrNull() ?: return
                outgoingPendingFiles.remove(rej.transferId)
                fileTransferManager.rejectIncoming(rej.transferId)
            }

            "file_complete" -> {
                val comp = runCatching { ProtocolJson.decodeFromJsonElement<FileCompletePayload>(envelope.payload) }.getOrNull() ?: return
                val (ok, computedSha) = fileTransferManager.finalizeIncoming(comp.transferId)
                sendEnvelope(conn, "file_verify_result", ProtocolJson.encodeToJsonElement(FileVerifyResultPayload(comp.transferId, ok, computedSha)))
            }

            "file_cancel" -> {
                val cancel = runCatching { ProtocolJson.decodeFromJsonElement<FileCancelPayload>(envelope.payload) }.getOrNull() ?: return
                cancelledTransfers.add(cancel.transferId)
                fileTransferManager.cancelTransfer(cancel.transferId)
            }
        }
    }

    private fun streamOutgoingFile(
        conn: WebSocket,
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
                while (offset < total && conn.isOpen) {
                    if (cancelledTransfers.remove(transferId)) {
                        fileTransferManager.cancelTransfer(transferId)
                        return
                    }
                    val read = fis.read(buf)
                    if (read <= 0) break
                    val chunkBytes = if (read == buf.size) buf.copyOf() else buf.copyOf(read)
                    conn.send(BinaryFrameCodec.encodeFileChunk(uuid, offset, chunkBytes))
                    offset += read
                    fileTransferManager.recordOutgoingProgress(transferId, file.name, mimeType, total, offset, sha256, TransferStatus.TRANSFERRING)
                }
            }
            sendEnvelope(conn, "file_complete", ProtocolJson.encodeToJsonElement(FileCompletePayload(transferId)))
            fileTransferManager.recordOutgoingProgress(transferId, file.name, mimeType, total, total, sha256, TransferStatus.COMPLETED)
        } catch (e: Exception) {
            fileTransferManager.recordOutgoingProgress(transferId, file.name, mimeType, total, offset, sha256, TransferStatus.FAILED, e.message)
        }
    }

    private fun sendEnvelope(conn: WebSocket, type: String, payload: JsonElement, id: String? = null) {
        if (!conn.isOpen) return
        val env = MessageEnvelope(v = ProtocolConstants.PROTOCOL_VERSION, type = type, id = id, ts = System.currentTimeMillis(), payload = payload)
        runCatching { conn.send(ProtocolJson.encodeToString(env)) }
    }

    private fun sendError(conn: WebSocket, code: String, message: String, recoverable: Boolean, retryAfterSeconds: Int? = null) {
        sendEnvelope(conn, "error", ProtocolJson.encodeToJsonElement(ErrorPayload(code, message, recoverable, retryAfterSeconds)))
    }

    private fun buildSslContext(identity: TlsIdentity): SSLContext {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(identity.keyStore, identity.password)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(kmf.keyManagers, null, SecureRandom())
        return ctx
    }

    companion object {
        private const val TAG = "MoremtaWsServer"
    }
}
