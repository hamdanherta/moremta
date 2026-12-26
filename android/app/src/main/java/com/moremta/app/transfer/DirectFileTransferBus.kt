package com.moremta.app.transfer

import com.moremta.app.BuildConfig
import com.moremta.app.data.MoremtaStore
import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.protocol.FileAcceptPayload
import com.moremta.app.protocol.FileCompletePayload
import com.moremta.app.protocol.FileOfferPayload
import com.moremta.app.protocol.HelloPayload
import com.moremta.app.protocol.MessageEnvelope
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.ProtocolJson
import com.moremta.app.security.CryptoUtils
import com.moremta.app.server.RelayHostClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class DirectFileTransferUi(
    val transferId: String,
    val direction: String, // "outgoing" | "incoming"
    val peerName: String,
    val fileName: String,
    val sizeBytes: Long,
    val bytesTransferred: Long,
    val status: String, // "connecting" | "transferring" | "verifying" | "completed" | "failed" | "rejected"
    val savedPath: String? = null,
    val errorMessage: String? = null,
    val batchIndex: Int = 1,
    val batchTotal: Int = 1,
)

/**
 * Pengirim file langsung antar perangkat via Cloudflare Relay (purpose = "file_only")
 * Mendukung pengiriman satu atau banyak file sekaligus secara berurutan (batch queue)
 * TANPA perlu membuka mode layar ataupun kamera!
 */
object DirectFileTransferBus {
    private val _activeModal = MutableStateFlow<DirectFileTransferUi?>(null)
    val activeModal: StateFlow<DirectFileTransferUi?> = _activeModal.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    fun emitUpdate(ui: DirectFileTransferUi) {
        _activeModal.value = ui
    }

    fun dismissModal() {
        _activeModal.value = null
    }

    fun sendFileToDevice(
        store: MoremtaStore,
        targetDeviceId9: String,
        targetDeviceName: String,
        file: File,
        mimeType: String = "application/octet-stream",
    ) {
        sendFilesToDevice(
            store = store,
            targetDeviceId9 = targetDeviceId9,
            targetDeviceName = targetDeviceName,
            files = listOf(file to mimeType),
        )
    }

    fun sendFilesToDevice(
        store: MoremtaStore,
        targetDeviceId9: String,
        targetDeviceName: String,
        files: List<Pair<File, String>>,
    ) {
        val cleanId = targetDeviceId9.filter(Char::isDigit)
        if (cleanId.length != 9 || files.isEmpty()) return
        val total = files.size

        scope.launch {
            for (index in files.indices) {
                val (file, mimeType) = files[index]
                val isLast = index == files.lastIndex
                val ok = sendSingleFileSuspending(
                    store = store,
                    cleanId = cleanId,
                    targetDeviceName = targetDeviceName,
                    file = file,
                    mimeType = mimeType,
                    batchIndex = index + 1,
                    batchTotal = total,
                    isLast = isLast,
                )
                if (!ok) break
            }
        }
    }

    private suspend fun sendSingleFileSuspending(
        store: MoremtaStore,
        cleanId: String,
        targetDeviceName: String,
        file: File,
        mimeType: String,
        batchIndex: Int,
        batchTotal: Int,
        isLast: Boolean,
    ): Boolean {
        val transferUuid = UUID.randomUUID()
        val transferId = transferUuid.toString()
        val totalSize = file.length()
        val fileName = file.name

        emitUpdate(
            DirectFileTransferUi(
                transferId = transferId,
                direction = "outgoing",
                peerName = targetDeviceName,
                fileName = fileName,
                sizeBytes = totalSize,
                bytesTransferred = 0L,
                status = "connecting",
                batchIndex = batchIndex,
                batchTotal = batchTotal,
            ),
        )

        val sha256 = computeFileSha256(file)
        val persisted = store.state.value
        val wsUrl = "${RelayHostClient.DEFAULT_RELAY_URL.trimEnd('/')}/ws/control?target=$cleanId"
        val req = Request.Builder().url(wsUrl).build()
        val settled = AtomicBoolean(false)
        val sending = AtomicBoolean(false)
        val doneSignal = CompletableDeferred<Boolean>()

        var wsRef: WebSocket? = null

        fun finish(ui: DirectFileTransferUi, ok: Boolean) {
            if (settled.compareAndSet(false, true)) {
                // Tahan status "completed" sampai file terakhir dalam batch selesai terkirim
                val finalUi = if (ok && !isLast && ui.status == "completed") {
                    ui.copy(status = "verifying")
                } else {
                    ui
                }
                emitUpdate(finalUi)
                runCatching { wsRef?.close(1000, if (ok) "Done" else "Error") }
                doneSignal.complete(ok)
            }
        }

        wsRef = httpClient.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    val hello = HelloPayload(
                        clientId = persisted.hostUuid,
                        clientName = persisted.settings.deviceName,
                        platform = "android",
                        appVersion = BuildConfig.VERSION_NAME,
                        connectMethod = "id",
                        targetId = cleanId,
                        clientNonce = CryptoUtils.generateRandomHex(16),
                        purpose = "file_only",
                    )
                    sendEnv(ws, "hello", ProtocolJson.encodeToJsonElement(hello))
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    val env = runCatching { ProtocolJson.decodeFromString<MessageEnvelope>(text) }.getOrNull() ?: return
                    when (env.type) {
                        "error" -> {
                            val msg = runCatching {
                                ProtocolJson.decodeFromJsonElement<com.moremta.app.protocol.ErrorPayload>(env.payload).message
                            }.getOrDefault("Perangkat tujuan sedang offline.")
                            finish(
                                DirectFileTransferUi(
                                    transferId = transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = fileName,
                                    sizeBytes = totalSize,
                                    bytesTransferred = 0L,
                                    status = "failed",
                                    errorMessage = msg,
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                ),
                                ok = false,
                            )
                        }

                        "auth_accept" -> {
                            val offer = FileOfferPayload(
                                transferId = transferId,
                                fileName = fileName,
                                mimeType = mimeType,
                                sizeBytes = totalSize,
                                sha256 = sha256,
                                chunkSize = ProtocolConstants.FILE_CHUNK_SIZE,
                            )
                            sendEnv(ws, "file_offer", ProtocolJson.encodeToJsonElement(offer))
                        }

                        "file_reject" -> {
                            finish(
                                DirectFileTransferUi(
                                    transferId = transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = fileName,
                                    sizeBytes = totalSize,
                                    bytesTransferred = 0L,
                                    status = "rejected",
                                    errorMessage = "Pengiriman file ditolak perangkat tujuan.",
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                ),
                                ok = false,
                            )
                        }

                        "file_accept" -> {
                            if (!sending.compareAndSet(false, true)) return
                            val accept = runCatching { ProtocolJson.decodeFromJsonElement<FileAcceptPayload>(env.payload) }.getOrNull()
                            val startOffset = accept?.resumeOffset ?: 0L
                            scope.launch {
                                try {
                                    RandomAccessFile(file, "r").use { raf ->
                                        raf.seek(startOffset)
                                        val buf = ByteArray(ProtocolConstants.FILE_CHUNK_SIZE)
                                        var offset = startOffset
                                        var lastEmit = 0L
                                        while (offset < totalSize) {
                                            if (settled.get()) break
                                            while (ws.queueSize() > 512 * 1024L && !settled.get()) {
                                                delay(15L)
                                            }
                                            val read = raf.read(buf)
                                            if (read <= 0) break
                                            val slice = if (read == buf.size) buf else buf.copyOf(read)
                                            val pkt = BinaryFrameCodec.encodeFileChunk(transferUuid, offset, slice)
                                            ws.send(pkt.toByteString())
                                            offset += read
                                            val now = System.currentTimeMillis()
                                            if (now - lastEmit >= 80L || offset >= totalSize) {
                                                lastEmit = now
                                                emitUpdate(
                                                    DirectFileTransferUi(
                                                        transferId = transferId,
                                                        direction = "outgoing",
                                                        peerName = targetDeviceName,
                                                        fileName = fileName,
                                                        sizeBytes = totalSize,
                                                        bytesTransferred = offset,
                                                        status = "transferring",
                                                        batchIndex = batchIndex,
                                                        batchTotal = batchTotal,
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                    emitUpdate(
                                        DirectFileTransferUi(
                                            transferId = transferId,
                                            direction = "outgoing",
                                            peerName = targetDeviceName,
                                            fileName = fileName,
                                            sizeBytes = totalSize,
                                            bytesTransferred = totalSize,
                                            status = "verifying",
                                            batchIndex = batchIndex,
                                            batchTotal = batchTotal,
                                        ),
                                    )
                                    sendEnv(
                                        ws,
                                        "file_complete",
                                        ProtocolJson.encodeToJsonElement(
                                            FileCompletePayload(transferId = transferId),
                                        ),
                                    )
                                } catch (t: Throwable) {
                                    finish(
                                        DirectFileTransferUi(
                                            transferId = transferId,
                                            direction = "outgoing",
                                            peerName = targetDeviceName,
                                            fileName = fileName,
                                            sizeBytes = totalSize,
                                            bytesTransferred = 0L,
                                            status = "failed",
                                            errorMessage = t.message ?: "Gagal mengirim file.",
                                            batchIndex = batchIndex,
                                            batchTotal = batchTotal,
                                        ),
                                        ok = false,
                                    )
                                }
                            }
                        }

                        "file_complete" -> {
                            finish(
                                DirectFileTransferUi(
                                    transferId = transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = fileName,
                                    sizeBytes = totalSize,
                                    bytesTransferred = totalSize,
                                    status = "completed",
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                ),
                                ok = true,
                            )
                        }
                    }
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    finish(
                        DirectFileTransferUi(
                            transferId = transferId,
                            direction = "outgoing",
                            peerName = targetDeviceName,
                            fileName = fileName,
                            sizeBytes = totalSize,
                            bytesTransferred = 0L,
                            status = "failed",
                            errorMessage = "Gagal terhubung ke server relay. Periksa koneksi internet.",
                            batchIndex = batchIndex,
                            batchTotal = batchTotal,
                        ),
                        ok = false,
                    )
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    if (!settled.get()) {
                        finish(
                            DirectFileTransferUi(
                                transferId = transferId,
                                direction = "outgoing",
                                peerName = targetDeviceName,
                                fileName = fileName,
                                sizeBytes = totalSize,
                                bytesTransferred = 0L,
                                status = "failed",
                                errorMessage = "Koneksi terputus sebelum file selesai dikirim.",
                                batchIndex = batchIndex,
                                batchTotal = batchTotal,
                            ),
                            ok = false,
                        )
                    }
                }
            },
        )

        return doneSignal.await()
    }

    private fun sendEnv(ws: WebSocket, type: String, payload: JsonElement) {
        val env = MessageEnvelope(
            v = ProtocolConstants.PROTOCOL_VERSION,
            type = type,
            payload = payload,
        )
        ws.send(ProtocolJson.encodeToString(env))
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(65_536)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
