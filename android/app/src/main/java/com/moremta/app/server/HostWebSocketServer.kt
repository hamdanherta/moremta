package com.moremta.app.server

import android.os.Build
import android.util.Log
import com.moremta.app.BuildConfig
import com.moremta.app.capture.EncodedVideoConfig
import com.moremta.app.protocol.DisconnectPayload
import com.moremta.app.protocol.ErrorCodes
import com.moremta.app.protocol.ErrorPayload
import com.moremta.app.protocol.HelloAckPayload
import com.moremta.app.protocol.HelloPayload
import com.moremta.app.protocol.HostStatePayload
import com.moremta.app.protocol.InputGesturePayload
import com.moremta.app.protocol.MessageEnvelope
import com.moremta.app.protocol.PingPayload
import com.moremta.app.protocol.PongPayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import com.moremta.app.protocol.VideoConfigPayload
import com.moremta.app.protocol.VideoControlPayload
import com.moremta.app.protocol.isProtocolVersionCompatible
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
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
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds

interface HostServerCallbacks {
    fun getVideoConfig(): EncodedVideoConfig?
    fun getCachedConfigPacket(): ByteArray?
    fun isAccessibilityActive(): Boolean
    fun onClientConnected(clientName: String, clientIp: String)
    fun onClientDisconnected(reason: String)
    fun onRequestKeyFrame()
    fun onTapGesture(normX: Float, normY: Float, durationMs: Long): Boolean
}

class HostWebSocketServer(
    private val port: Int = ProtocolConstants.DEFAULT_PORT,
    private val callbacks: HostServerCallbacks,
) {
    private val hostUuid = UUID.randomUUID().toString()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private val activeSession = AtomicReference<DefaultWebSocketServerSession?>(null)
    private val outboundVideoQueue = Channel<ByteArray>(
        capacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    fun start() {
        if (server != null) return
        val embedded = embeddedServer(CIO, port = port, host = "0.0.0.0") {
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
            }
        }
        embedded.start(wait = false)
        server = embedded
        Log.i(TAG, "HostWebSocketServer berjalan di port $port (${ProtocolConstants.WS_CONTROL_PATH})")
    }

    fun enqueueVideoPacket(packet: ByteArray) {
        if (activeSession.get() == null) return
        outboundVideoQueue.trySend(packet)
    }

    fun notifyHostState(state: HostStatePayload) {
        val session = activeSession.get() ?: return
        scope.launch {
            runCatching {
                sendEnvelope(session, "host_state", ProtocolJson.encodeToJsonElement(state))
            }
        }
    }

    fun stop() {
        val current = activeSession.getAndSet(null)
        if (current != null) {
            scope.launch {
                runCatching {
                    sendEnvelope(
                        current,
                        "disconnect",
                        ProtocolJson.encodeToJsonElement(DisconnectPayload(reason = "HOST_STOPPED")),
                    )
                    current.close(CloseReason(CloseReason.Codes.NORMAL, "Host stopped"))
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
        if (!activeSession.compareAndSet(null, session)) {
            sendError(
                session = session,
                code = ErrorCodes.HOST_BUSY,
                message = "Perangkat sedang dipakai oleh controller lain.",
                recoverable = false,
            )
            session.close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "Host busy"))
            return
        }

        // Bersihkan sisa antrean video lama
        while (outboundVideoQueue.tryReceive().isSuccess) {
            // drain
        }

        var handshakeDone = false
        var disconnectReason = "CLOSED"
        var senderJob: kotlinx.coroutines.Job? = null

        try {
            for (frame in session.incoming) {
                if (frame !is Frame.Text) continue
                val text = frame.readText()
                val envelope = runCatching {
                    ProtocolJson.decodeFromString<MessageEnvelope>(text)
                }.getOrNull()

                if (envelope == null) {
                    sendError(session, ErrorCodes.INTERNAL, "Format pesan JSON tidak valid.", recoverable = true)
                    continue
                }

                if (!isProtocolVersionCompatible(envelope.v)) {
                    sendError(
                        session = session,
                        code = ErrorCodes.PROTOCOL_VERSION_MISMATCH,
                        message = "Versi aplikasi tidak cocok. Silakan perbarui aplikasi Moremta.",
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
                        val clientName = hello?.clientName?.ifBlank { "Controller" } ?: "Controller"

                        sendEnvelope(
                            session = session,
                            type = "hello_ack",
                            id = envelope.id,
                            payload = ProtocolJson.encodeToJsonElement(
                                HelloAckPayload(
                                    hostUuid = hostUuid,
                                    hostId = "000000000",
                                    hostName = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                                    appVersion = BuildConfig.VERSION_NAME,
                                    viewOnly = false,
                                    pocUnencrypted = true,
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
                                        fps = cfg.fps,
                                        bitrateBps = cfg.bitrateBps,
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
                                    captureActive = callbacks.getVideoConfig() != null,
                                    captureMode = "mediaprojection",
                                    accessibilityActive = callbacks.isAccessibilityActive(),
                                ),
                            ),
                        )

                        callbacks.onClientConnected(clientName, remoteIp)
                        handshakeDone = true

                        // Kirim SPS/PPS tersimpan jika ada lalu minta keyframe baru
                        callbacks.getCachedConfigPacket()?.let { configPacket ->
                            session.send(Frame.Binary(true, configPacket))
                        }

                        senderJob = session.launch {
                            for (packet in outboundVideoQueue) {
                                session.send(Frame.Binary(true, packet))
                            }
                        }

                        // Minta keyframe langsung + ulangi singkat agar gambar langsung muncul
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
                        val ctrl = runCatching {
                            ProtocolJson.decodeFromJsonElement<VideoControlPayload>(envelope.payload)
                        }.getOrNull()
                        if (ctrl?.action == "request_keyframe") {
                            callbacks.onRequestKeyFrame()
                        }
                    }

                    "input_gesture" -> {
                        if (!handshakeDone) continue
                        val gesture = runCatching {
                            ProtocolJson.decodeFromJsonElement<InputGesturePayload>(envelope.payload)
                        }.getOrNull() ?: continue

                        if (gesture.gesture == "tap") {
                            val ok = callbacks.onTapGesture(gesture.x1, gesture.y1, gesture.durationMs)
                            if (!ok) {
                                sendError(
                                    session = session,
                                    code = ErrorCodes.ACCESSIBILITY_DISABLED,
                                    message = "Layanan Aksesibilitas Moremta belum aktif di HP.",
                                    recoverable = true,
                                )
                            }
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
            Log.w(TAG, "Sesi WebSocket berakhir dengan error: ${e.message}")
            disconnectReason = e.message ?: "CONNECTION_LOST"
        } finally {
            senderJob?.cancel()
            activeSession.compareAndSet(session, null)
            callbacks.onClientDisconnected(disconnectReason)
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
    ) {
        sendEnvelope(
            session = session,
            type = "error",
            payload = ProtocolJson.encodeToJsonElement(
                ErrorPayload(code = code, message = message, recoverable = recoverable),
            ),
        )
    }

    companion object {
        private const val TAG = "MoremtaWsServer"
    }
}
