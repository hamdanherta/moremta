package com.moremta.app.transfer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.moremta.app.BuildConfig
import com.moremta.app.data.MoremtaStore
import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.protocol.FileAcceptPayload
import com.moremta.app.protocol.FileCancelPayload
import com.moremta.app.protocol.FileCompletePayload
import com.moremta.app.protocol.FileOfferPayload
import com.moremta.app.protocol.FileProgressPayload
import com.moremta.app.protocol.HelloAckPayload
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
import kotlinx.coroutines.withTimeoutOrNull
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
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

data class DirectFileTransferUi(
    val transferId: String,
    val direction: String, // "outgoing" | "incoming"
    val peerName: String,
    val fileName: String,
    val sizeBytes: Long,
    val bytesTransferred: Long,
    val status: String, // "connecting" | "transferring" | "verifying" | "completed" | "failed" | "rejected" | "cancelled"
    val batchIndex: Int = 1,
    val batchTotal: Int = 1,
    val viaLan: Boolean = false,
    val savedPath: String? = null,
    val errorMessage: String? = null,
)

/**
 * Pengirim file langsung 4-arah (PC <-> HP <-> PC <-> HP) hingga 10 GB:
 * - Zero-copy streaming langsung dari Android ContentResolver URI (tidak menyalin ke cache!)
 * - LAN Fast-Path otomatis jika di satu Wi-Fi (256 KB chunks, 4 MB sliding window), fallback ke Cloudflare Relay (128 KB chunks, 1 MB sliding window)
 * - Sliding-Window Flow Control berbasis `file_progress` ACK penerima (anti stuck, anti checksum mismatch!)
 * - Mendukung pembatalan real-time (`file_cancel`) yang otomatis membatalkan di perangkat tujuan!
 */
object DirectFileTransferBus {
    private const val MAX_FILE_SIZE_BYTES = 10L * 1024L * 1024L * 1024L // 10 GB
    private const val LAN_CHUNK_SIZE = 256 * 1024
    private const val RELAY_CHUNK_SIZE = 128 * 1024

    private val _activeModal = MutableStateFlow<DirectFileTransferUi?>(null)
    val activeModal: StateFlow<DirectFileTransferUi?> = _activeModal.asStateFlow()

    private val _activeBatchList = MutableStateFlow<List<DirectFileTransferUi>>(emptyList())
    val activeBatchList: StateFlow<List<DirectFileTransferUi>> = _activeBatchList.asStateFlow()

    private val _transferStats = MutableStateFlow(0 to 0) // sent to received
    val transferStats: StateFlow<Pair<Int, Int>> = _transferStats.asStateFlow()

    private val countedTransferIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val relayHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val lanHttpClient: OkHttpClient by lazy {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val ssl = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustAll), SecureRandom())
        }
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(900, TimeUnit.MILLISECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    @Volatile private var activeCancelAction: (() -> Unit)? = null
    private val batchCancelled = AtomicBoolean(false)

    fun emitUpdate(ui: DirectFileTransferUi) {
        _activeModal.value = ui
        val prev = _activeBatchList.value
        val base = if (prev.isNotEmpty() && prev.first().direction != ui.direction) emptyList() else prev
        val mutable = base.toMutableList()
        val idxById = mutable.indexOfFirst { it.transferId == ui.transferId }
        val targetIdx = when {
            idxById >= 0 -> idxById
            ui.batchIndex in 1..mutable.size && mutable[ui.batchIndex - 1].fileName == ui.fileName -> ui.batchIndex - 1
            else -> mutable.indexOfFirst { it.fileName == ui.fileName && it.status != "completed" }
        }
        if (targetIdx >= 0) {
            mutable[targetIdx] = ui
        } else {
            mutable.add(ui)
        }
        _activeBatchList.value = mutable
        if (ui.status == "completed" && countedTransferIds.add(ui.transferId)) {
            val (s, r) = _transferStats.value
            _transferStats.value = if (ui.direction == "outgoing") (s + 1) to r else s to (r + 1)
        }
    }

    fun dismissModal() {
        _activeModal.value = null
        _activeBatchList.value = emptyList()
    }

    fun cancelActiveTransfer() {
        batchCancelled.set(true)
        activeCancelAction?.invoke()
        activeCancelAction = null
    }

    private fun isPrivateLanIp(ip: String?): Boolean {
        if (ip.isNullOrBlank()) return false
        return Regex("^(192\\.168\\.|10\\.|172\\.(1[6-9]|2\\d|3[0-1])\\.)").containsMatchIn(ip.trim())
    }

    private data class UriFileMeta(
        val uri: Uri,
        val name: String,
        val mimeType: String,
        val sizeBytes: Long,
    )

    private fun resolveUriMeta(context: Context, uri: Uri): UriFileMeta? {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        var name = "file_${System.currentTimeMillis()}"
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0) name = c.getString(nIdx) ?: name
                    if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
                }
            }
        }
        if (size < 0L) {
            size = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
        }
        if (size < 0L) {
            // Fallback hitung ukuran streaming bila provider tidak melaporkan SIZE
            size = runCatching {
                var total = 0L
                val buf = ByteArray(131_072)
                resolver.openInputStream(uri)?.use { inp ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        total += n
                    }
                }
                total
            }.getOrDefault(0L)
        }
        return UriFileMeta(uri = uri, name = name, mimeType = mime, sizeBytes = size)
    }

    fun sendUrisToDevice(
        context: Context,
        store: MoremtaStore,
        targetDeviceId9: String,
        targetDeviceName: String,
        targetLastIp: String?,
        targetPort: Int,
        uris: List<Uri>,
    ) {
        val appCtx = context.applicationContext
        val cleanId = targetDeviceId9.filter(Char::isDigit)
        if (cleanId.length != 9 || uris.isEmpty()) return
        batchCancelled.set(false)

        scope.launch {
            val metas = uris.mapNotNull { resolveUriMeta(appCtx, it) }
            if (metas.isEmpty()) return@launch
            val totalFiles = metas.size
            _activeBatchList.value = metas.mapIndexed { idx, meta ->
                DirectFileTransferUi(
                    transferId = "queued-${idx + 1}-${meta.name}",
                    direction = "outgoing",
                    peerName = targetDeviceName,
                    fileName = meta.name,
                    sizeBytes = meta.sizeBytes,
                    bytesTransferred = 0L,
                    status = "waiting",
                    batchIndex = idx + 1,
                    batchTotal = totalFiles,
                )
            }
            for ((idx, meta) in metas.withIndex()) {
                if (batchCancelled.get()) break
                val batchIdx = idx + 1
                val isLast = batchIdx == totalFiles
                val ok = sendSingleStreamSuspend(
                    store = store,
                    targetDeviceId9 = cleanId,
                    targetDeviceName = targetDeviceName,
                    targetLastIp = targetLastIp,
                    targetPort = targetPort,
                    fileName = meta.name,
                    mimeType = meta.mimeType,
                    totalSize = meta.sizeBytes,
                    openStream = { appCtx.contentResolver.openInputStream(meta.uri) },
                    batchIndex = batchIdx,
                    batchTotal = totalFiles,
                    holdCompletedUntilLast = !isLast,
                )
                if (!ok) break
            }
        }
    }

    fun sendFilesToDevice(
        store: MoremtaStore,
        targetDeviceId9: String,
        targetDeviceName: String,
        files: List<Pair<File, String>>,
        targetLastIp: String? = null,
        targetPort: Int = ProtocolConstants.DEFAULT_PORT,
    ) {
        val cleanId = targetDeviceId9.filter(Char::isDigit)
        if (cleanId.length != 9 || files.isEmpty()) return
        batchCancelled.set(false)

        scope.launch {
            val totalFiles = files.size
            for ((idx, pair) in files.withIndex()) {
                if (batchCancelled.get()) break
                val (file, mime) = pair
                val batchIdx = idx + 1
                val isLast = batchIdx == totalFiles
                val ok = sendSingleStreamSuspend(
                    store = store,
                    targetDeviceId9 = cleanId,
                    targetDeviceName = targetDeviceName,
                    targetLastIp = targetLastIp,
                    targetPort = targetPort,
                    fileName = file.name,
                    mimeType = mime,
                    totalSize = file.length(),
                    openStream = { FileInputStream(file) },
                    batchIndex = batchIdx,
                    batchTotal = totalFiles,
                    holdCompletedUntilLast = !isLast,
                )
                if (!ok) break
            }
        }
    }

    private suspend fun sendSingleStreamSuspend(
        store: MoremtaStore,
        targetDeviceId9: String,
        targetDeviceName: String,
        targetLastIp: String?,
        targetPort: Int,
        fileName: String,
        mimeType: String,
        totalSize: Long,
        openStream: () -> InputStream?,
        batchIndex: Int,
        batchTotal: Int,
        holdCompletedUntilLast: Boolean,
    ): Boolean {
        val transferUuid = UUID.randomUUID()
        val transferId = transferUuid.toString()

        if (totalSize > MAX_FILE_SIZE_BYTES) {
            emitUpdate(
                DirectFileTransferUi(
                    transferId = transferId,
                    direction = "outgoing",
                    peerName = targetDeviceName,
                    fileName = fileName,
                    sizeBytes = totalSize,
                    bytesTransferred = 0L,
                    status = "failed",
                    batchIndex = batchIndex,
                    batchTotal = batchTotal,
                    errorMessage = "Ukuran file melebihi batas maksimal 10 GB.",
                ),
            )
            return false
        }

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

        // Streaming SHA-256 (buffer 256 KB, aman untuk file hingga 10 GB!)
        val sha256 = computeStreamSha256(openStream) ?: run {
            emitUpdate(
                DirectFileTransferUi(
                    transferId = transferId,
                    direction = "outgoing",
                    peerName = targetDeviceName,
                    fileName = fileName,
                    sizeBytes = totalSize,
                    bytesTransferred = 0L,
                    status = "failed",
                    batchIndex = batchIndex,
                    batchTotal = batchTotal,
                    errorMessage = "Gagal membaca file dari penyimpanan HP.",
                ),
            )
            return false
        }

        if (batchCancelled.get()) {
            emitUpdate(
                DirectFileTransferUi(
                    transferId = transferId,
                    direction = "outgoing",
                    peerName = targetDeviceName,
                    fileName = fileName,
                    sizeBytes = totalSize,
                    bytesTransferred = 0L,
                    status = "cancelled",
                    batchIndex = batchIndex,
                    batchTotal = batchTotal,
                    errorMessage = "Pengiriman dibatalkan.",
                ),
            )
            return false
        }

        // Coba LAN Fast-Path terlebih dahulu bila target berada di satu jaringan lokal!
        var viaLan = false
        val wsUrl: String
        val chosenClient: OkHttpClient
        if (isPrivateLanIp(targetLastIp)) {
            val lanReachable = runCatching {
                java.net.Socket().use { s ->
                    s.connect(java.net.InetSocketAddress(targetLastIp, targetPort), 750)
                    true
                }
            }.getOrDefault(false)
            if (lanReachable) {
                viaLan = true
                wsUrl = "wss://$targetLastIp:$targetPort/ws/control"
                chosenClient = lanHttpClient
            } else {
                wsUrl = "${RelayHostClient.DEFAULT_RELAY_URL.trimEnd('/')}/ws/control?target=$targetDeviceId9"
                chosenClient = relayHttpClient
            }
        } else {
            wsUrl = "${RelayHostClient.DEFAULT_RELAY_URL.trimEnd('/')}/ws/control?target=$targetDeviceId9"
            chosenClient = relayHttpClient
        }

        val chunkSize = if (viaLan) LAN_CHUNK_SIZE else RELAY_CHUNK_SIZE
        val maxInFlight = if (viaLan) 4L * 1024 * 1024 else 1L * 1024 * 1024

        val persisted = store.state.value
        val resultDeferred = CompletableDeferred<Boolean>()
        val settled = AtomicBoolean(false)
        val sending = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        val ackedBytes = AtomicLong(0L)
        var wsRef: WebSocket? = null

        fun finish(ok: Boolean, ui: DirectFileTransferUi) {
            if (settled.compareAndSet(false, true)) {
                activeCancelAction = null
                emitUpdate(ui)
                runCatching { wsRef?.close(1000, if (ok) "Done" else "Cancelled") }
                resultDeferred.complete(ok)
            }
        }

        activeCancelAction = {
            if (!settled.get()) {
                cancelled.set(true)
                wsRef?.let { ws ->
                    runCatching {
                        sendEnv(ws, "file_cancel", ProtocolJson.encodeToJsonElement(FileCancelPayload(transferId, "USER_CANCELLED")))
                    }
                }
                finish(
                    false,
                    DirectFileTransferUi(
                        transferId = transferId,
                        direction = "outgoing",
                        peerName = targetDeviceName,
                        fileName = fileName,
                        sizeBytes = totalSize,
                        bytesTransferred = ackedBytes.get(),
                        status = "cancelled",
                        batchIndex = batchIndex,
                        batchTotal = batchTotal,
                        viaLan = viaLan,
                        errorMessage = "Pengiriman dibatalkan.",
                    ),
                )
            }
        }

        val req = Request.Builder().url(wsUrl).build()
        wsRef = chosenClient.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    val hello = HelloPayload(
                        clientId = persisted.hostUuid,
                        clientName = persisted.settings.deviceName,
                        platform = "android",
                        appVersion = BuildConfig.VERSION_NAME,
                        connectMethod = "id",
                        targetId = targetDeviceId9,
                        clientNonce = CryptoUtils.generateRandomHex(16),
                        purpose = "file_only",
                    )
                    sendEnv(ws, "hello", ProtocolJson.encodeToJsonElement(hello))
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    val env = runCatching { ProtocolJson.decodeFromString<MessageEnvelope>(text) }.getOrNull() ?: return
                    when (env.type) {
                        "hello_ack" -> {
                            val ack = runCatching { ProtocolJson.decodeFromJsonElement<HelloAckPayload>(env.payload) }.getOrNull()
                            val remoteId = ack?.hostId?.filter(Char::isDigit).orEmpty()
                            if (viaLan && remoteId.isNotEmpty() && remoteId != targetDeviceId9) {
                                finish(
                                    false,
                                    DirectFileTransferUi(
                                        transferId = transferId,
                                        direction = "outgoing",
                                        peerName = targetDeviceName,
                                        fileName = fileName,
                                        sizeBytes = totalSize,
                                        bytesTransferred = 0L,
                                        status = "failed",
                                        batchIndex = batchIndex,
                                        batchTotal = batchTotal,
                                        errorMessage = "ID perangkat tujuan tidak cocok.",
                                    ),
                                )
                            }
                        }

                        "error" -> {
                            val msg = runCatching {
                                ProtocolJson.decodeFromJsonElement<com.moremta.app.protocol.ErrorPayload>(env.payload).message
                            }.getOrDefault("Perangkat tujuan sedang offline.")
                            finish(
                                false,
                                DirectFileTransferUi(
                                    transferId = transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = fileName,
                                    sizeBytes = totalSize,
                                    bytesTransferred = ackedBytes.get(),
                                    status = "failed",
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                    viaLan = viaLan,
                                    errorMessage = msg,
                                ),
                            )
                        }

                        "file_cancel" -> {
                            cancelled.set(true)
                            finish(
                                false,
                                DirectFileTransferUi(
                                    transferId = transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = fileName,
                                    sizeBytes = totalSize,
                                    bytesTransferred = ackedBytes.get(),
                                    status = "cancelled",
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                    viaLan = viaLan,
                                    errorMessage = "Pengiriman dibatalkan oleh perangkat tujuan.",
                                ),
                            )
                        }

                        "file_progress" -> {
                            val prog = runCatching { ProtocolJson.decodeFromJsonElement<FileProgressPayload>(env.payload) }.getOrNull() ?: return
                            if (prog.bytesReceived > ackedBytes.get()) {
                                val clamped = prog.bytesReceived.coerceAtMost(totalSize)
                                ackedBytes.set(clamped)
                                emitUpdate(
                                    DirectFileTransferUi(
                                        transferId = transferId,
                                        direction = "outgoing",
                                        peerName = targetDeviceName,
                                        fileName = fileName,
                                        sizeBytes = totalSize,
                                        bytesTransferred = clamped,
                                        status = "transferring",
                                        batchIndex = batchIndex,
                                        batchTotal = batchTotal,
                                        viaLan = viaLan,
                                    ),
                                )
                            }
                        }

                        "auth_accept" -> {
                            val offer = FileOfferPayload(
                                transferId = transferId,
                                fileName = fileName,
                                mimeType = mimeType,
                                sizeBytes = totalSize,
                                sha256 = sha256,
                                chunkSize = chunkSize,
                            )
                            sendEnv(ws, "file_offer", ProtocolJson.encodeToJsonElement(offer))
                        }

                        "file_reject" -> {
                            finish(
                                false,
                                DirectFileTransferUi(
                                    transferId = transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = fileName,
                                    sizeBytes = totalSize,
                                    bytesTransferred = 0L,
                                    status = "rejected",
                                    batchIndex = batchIndex,
                                    batchTotal = batchTotal,
                                    viaLan = viaLan,
                                    errorMessage = "Pengiriman file ditolak perangkat tujuan.",
                                ),
                            )
                        }

                        "file_accept" -> {
                            if (!sending.compareAndSet(false, true)) return
                            val accept = runCatching { ProtocolJson.decodeFromJsonElement<FileAcceptPayload>(env.payload) }.getOrNull()
                            val startOffset = accept?.resumeOffset ?: 0L
                            ackedBytes.set(startOffset)
                            scope.launch {
                                try {
                                    openStream()?.use { inp ->
                                        if (startOffset > 0L) inp.skip(startOffset)
                                        val buf = ByteArray(chunkSize)
                                        var offset = startOffset
                                        while (offset < totalSize) {
                                            if (cancelled.get() || settled.get()) break

                                            // Sliding-Window Flow Control: tunggu ACK penerima agar tidak pernah drop chunk!
                                            var waitedMs = 0L
                                            while (offset - ackedBytes.get() >= maxInFlight && !cancelled.get() && !settled.get() && waitedMs < 1500L) {
                                                delay(15L)
                                                waitedMs += 15L
                                            }
                                            if (cancelled.get() || settled.get()) break

                                            // Backpressure OkHttp outbound queue
                                            while (ws.queueSize() > maxInFlight && !cancelled.get() && !settled.get()) {
                                                delay(15L)
                                            }
                                            if (cancelled.get() || settled.get()) break

                                            val read = readFullyChunk(inp, buf)
                                            if (read <= 0) break
                                            val slice = if (read == buf.size) buf else buf.copyOf(read)
                                            val pkt = BinaryFrameCodec.encodeFileChunk(transferUuid, offset, slice)
                                            ws.send(pkt.toByteString())
                                            offset += read

                                            if (ackedBytes.get() == 0L && totalSize > 0L) {
                                                val soft = minOf((totalSize * 95L) / 100L, offset)
                                                emitUpdate(
                                                    DirectFileTransferUi(
                                                        transferId = transferId,
                                                        direction = "outgoing",
                                                        peerName = targetDeviceName,
                                                        fileName = fileName,
                                                        sizeBytes = totalSize,
                                                        bytesTransferred = soft,
                                                        status = "transferring",
                                                        batchIndex = batchIndex,
                                                        batchTotal = batchTotal,
                                                        viaLan = viaLan,
                                                    ),
                                                )
                                            }
                                        }
                                    } ?: throw IllegalStateException("Tidak dapat membuka file.")

                                    if (cancelled.get() || settled.get()) return@launch

                                    // Tunggu seluruh queue OkHttp terkirim bersih sebelum file_complete
                                    while (ws.queueSize() > 0L && !cancelled.get() && !settled.get()) {
                                        delay(20L)
                                    }
                                    if (cancelled.get() || settled.get()) return@launch

                                    emitUpdate(
                                        DirectFileTransferUi(
                                            transferId = transferId,
                                            direction = "outgoing",
                                            peerName = targetDeviceName,
                                            fileName = fileName,
                                            sizeBytes = totalSize,
                                            bytesTransferred = maxOf(ackedBytes.get(), (totalSize * 98L) / 100L),
                                            status = "verifying",
                                            batchIndex = batchIndex,
                                            batchTotal = batchTotal,
                                            viaLan = viaLan,
                                        ),
                                    )
                                    sendEnv(
                                        ws,
                                        "file_complete",
                                        ProtocolJson.encodeToJsonElement(FileCompletePayload(transferId = transferId)),
                                    )
                                } catch (t: Throwable) {
                                    if (!cancelled.get() && !settled.get()) {
                                        finish(
                                            false,
                                            DirectFileTransferUi(
                                                transferId = transferId,
                                                direction = "outgoing",
                                                peerName = targetDeviceName,
                                                fileName = fileName,
                                                sizeBytes = totalSize,
                                                bytesTransferred = ackedBytes.get(),
                                                status = "failed",
                                                batchIndex = batchIndex,
                                                batchTotal = batchTotal,
                                                viaLan = viaLan,
                                                errorMessage = t.message ?: "Gagal mengirim file.",
                                            ),
                                        )
                                    }
                                }
                            }
                        }

                        "file_complete" -> {
                            finish(
                                true,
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
                                    viaLan = viaLan,
                                ),
                            )
                        }
                    }
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    finish(
                        false,
                        DirectFileTransferUi(
                            transferId = transferId,
                            direction = "outgoing",
                            peerName = targetDeviceName,
                            fileName = fileName,
                            sizeBytes = totalSize,
                            bytesTransferred = ackedBytes.get(),
                            status = "failed",
                            batchIndex = batchIndex,
                            batchTotal = batchTotal,
                            viaLan = viaLan,
                            errorMessage = "Gagal terhubung ke perangkat tujuan. Periksa koneksi internet.",
                        ),
                    )
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    if (!settled.get()) {
                        finish(
                            false,
                            DirectFileTransferUi(
                                transferId = transferId,
                                direction = "outgoing",
                                peerName = targetDeviceName,
                                fileName = fileName,
                                sizeBytes = totalSize,
                                bytesTransferred = ackedBytes.get(),
                                status = "failed",
                                batchIndex = batchIndex,
                                batchTotal = batchTotal,
                                viaLan = viaLan,
                                errorMessage = "Koneksi terputus sebelum file selesai dikirim.",
                            ),
                        )
                    }
                }
            },
        )

        return withTimeoutOrNull(4L * 60 * 60 * 1000L) { resultDeferred.await() } ?: false
    }

    private fun readFullyChunk(inp: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val n = inp.read(buf, total, buf.size - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun sendEnv(ws: WebSocket, type: String, payload: JsonElement) {
        val env = MessageEnvelope(
            v = ProtocolConstants.PROTOCOL_VERSION,
            type = type,
            payload = payload,
        )
        ws.send(ProtocolJson.encodeToString(env))
    }

    private fun computeStreamSha256(openStream: () -> InputStream?): String? {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(256 * 1024)
            openStream()?.use { inp ->
                while (true) {
                    if (batchCancelled.get()) return null
                    val n = inp.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
