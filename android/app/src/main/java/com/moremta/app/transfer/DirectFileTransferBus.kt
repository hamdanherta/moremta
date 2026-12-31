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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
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
    val status: String, // "waiting" | "connecting" | "transferring" | "verifying" | "completed" | "failed" | "rejected" | "cancelled"
    val batchIndex: Int = 1,
    val batchTotal: Int = 1,
    val viaLan: Boolean = false,
    val savedPath: String? = null,
    val errorMessage: String? = null,
)

/**
 * Pengirim file langsung 4-arah (PC <-> HP <-> PC <-> HP) hingga 10 GB SECARA PARALEL:
 * - Semua file yang dipilih langsung dikirim & berjalan progresnya bersamaan lewat 1 koneksi WebSocket (multiplexed by transferId)
 * - Zero-copy streaming langsung dari Android ContentResolver URI (tidak menyalin ke cache!)
 * - LAN Fast-Path otomatis jika di satu Wi-Fi, fallback ke Cloudflare Relay
 * - Pembatalan real-time (`file_cancel` untuk semua file aktif) + langsung tutup modal pengirim & munculkan feedback di penerima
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
    private val listLock = Any()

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
        if (ui.direction == "outgoing" && batchCancelled.get()) return
        synchronized(listLock) {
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
        }
        if (ui.status == "completed" && countedTransferIds.add(ui.transferId)) {
            val (s, r) = _transferStats.value
            _transferStats.value = if (ui.direction == "outgoing") (s + 1) to r else s to (r + 1)
        }
    }

    fun dismissModal() {
        synchronized(listLock) {
            _activeModal.value = null
            _activeBatchList.value = emptyList()
        }
    }

    fun cancelActiveTransfer() {
        batchCancelled.set(true)
        val act = activeCancelAction
        activeCancelAction = null
        act?.invoke()
        dismissModal()
    }

    private fun isPrivateLanIp(ip: String?): Boolean {
        if (ip.isNullOrBlank()) return false
        return Regex("^(192\\.168\\.|10\\.|172\\.(1[6-9]|2\\d|3[0-1])\\.)").containsMatchIn(ip.trim())
    }

    private data class StreamFileSource(
        val name: String,
        val mimeType: String,
        val sizeBytes: Long,
        val openStream: () -> InputStream?,
    )

    private class BatchFileItem(
        val transferUuid: UUID,
        val source: StreamFileSource,
        val batchIndex: Int,
        var sha256: String = "",
        val sending: AtomicBoolean = AtomicBoolean(false),
        val done: AtomicBoolean = AtomicBoolean(false),
        val ackedBytes: AtomicLong = AtomicLong(0L),
    ) {
        val transferId: String get() = transferUuid.toString()
    }

    private fun resolveUriSource(context: Context, uri: Uri): StreamFileSource? {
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
        return StreamFileSource(
            name = name,
            mimeType = mime,
            sizeBytes = size,
            openStream = { resolver.openInputStream(uri) },
        )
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
            val sources = uris.mapNotNull { resolveUriSource(appCtx, it) }
            if (sources.isEmpty()) return@launch
            sendBatchStreamSuspend(
                store = store,
                targetDeviceId9 = cleanId,
                targetDeviceName = targetDeviceName,
                targetLastIp = targetLastIp,
                targetPort = targetPort,
                sources = sources,
            )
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
            val sources = files.map { (file, mime) ->
                StreamFileSource(
                    name = file.name,
                    mimeType = mime,
                    sizeBytes = file.length(),
                    openStream = { FileInputStream(file) },
                )
            }
            sendBatchStreamSuspend(
                store = store,
                targetDeviceId9 = cleanId,
                targetDeviceName = targetDeviceName,
                targetLastIp = targetLastIp,
                targetPort = targetPort,
                sources = sources,
            )
        }
    }

    private suspend fun sendBatchStreamSuspend(
        store: MoremtaStore,
        targetDeviceId9: String,
        targetDeviceName: String,
        targetLastIp: String?,
        targetPort: Int,
        sources: List<StreamFileSource>,
    ): Boolean {
        val total = sources.size
        val items = sources.mapIndexed { idx, src ->
            BatchFileItem(
                transferUuid = UUID.randomUUID(),
                source = src,
                batchIndex = idx + 1,
            )
        }

        val oversized = items.firstOrNull { it.source.sizeBytes > MAX_FILE_SIZE_BYTES }
        if (oversized != null) {
            emitUpdate(
                DirectFileTransferUi(
                    transferId = oversized.transferId,
                    direction = "outgoing",
                    peerName = targetDeviceName,
                    fileName = oversized.source.name,
                    sizeBytes = oversized.source.sizeBytes,
                    bytesTransferred = 0L,
                    status = "failed",
                    batchIndex = oversized.batchIndex,
                    batchTotal = total,
                    errorMessage = "Ukuran file melebihi batas maksimal 10 GB.",
                ),
            )
            return false
        }

        // Langsung tampilkan SEMUA file di UI sejak awal!
        synchronized(listLock) {
            val initialRows = items.map { it ->
                DirectFileTransferUi(
                    transferId = it.transferId,
                    direction = "outgoing",
                    peerName = targetDeviceName,
                    fileName = it.source.name,
                    sizeBytes = it.source.sizeBytes,
                    bytesTransferred = 0L,
                    status = "connecting",
                    batchIndex = it.batchIndex,
                    batchTotal = total,
                )
            }
            _activeBatchList.value = initialRows
            _activeModal.value = initialRows.first()
        }

        // Hitung SHA-256 streaming semua file secara paralel
        val hashOk = coroutineScope {
            items.map { item ->
                async(Dispatchers.IO) {
                    val h = computeStreamSha256(item.source.openStream)
                    if (h != null) {
                        item.sha256 = h
                        true
                    } else {
                        false
                    }
                }
            }.awaitAll().all { it }
        }

        if (batchCancelled.get()) return false
        if (!hashOk) {
            items.forEach { item ->
                emitUpdate(
                    DirectFileTransferUi(
                        transferId = item.transferId,
                        direction = "outgoing",
                        peerName = targetDeviceName,
                        fileName = item.source.name,
                        sizeBytes = item.source.sizeBytes,
                        bytesTransferred = 0L,
                        status = "failed",
                        batchIndex = item.batchIndex,
                        batchTotal = total,
                        errorMessage = "Gagal membaca file dari penyimpanan HP.",
                    ),
                )
            }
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
        val maxInFlightPerFile = if (viaLan) 2L * 1024 * 1024 else 512L * 1024
        val maxSocketQueue = if (viaLan) 6L * 1024 * 1024 else 2L * 1024 * 1024
        val itemMap = ConcurrentHashMap<String, BatchFileItem>().apply {
            items.forEach { put(it.transferId, it) }
        }

        val persisted = store.state.value
        val resultDeferred = CompletableDeferred<Boolean>()
        val settled = AtomicBoolean(false)
        val cancelled = AtomicBoolean(false)
        val completedCount = AtomicInteger(0)
        var wsRef: WebSocket? = null

        fun finish(ok: Boolean, delayCloseMs: Long = 0L) {
            if (settled.compareAndSet(false, true)) {
                activeCancelAction = null
                if (delayCloseMs > 0L) {
                    scope.launch {
                        delay(delayCloseMs)
                        runCatching { wsRef?.close(1000, if (ok) "Done" else "Cancelled") }
                    }
                } else {
                    runCatching { wsRef?.close(1000, if (ok) "Done" else "Cancelled") }
                }
                resultDeferred.complete(ok)
            }
        }

        activeCancelAction = {
            if (!settled.get()) {
                cancelled.set(true)
                wsRef?.let { ws ->
                    runCatching {
                        items.forEach { item ->
                            if (!item.done.get()) {
                                sendEnv(
                                    ws,
                                    "file_cancel",
                                    ProtocolJson.encodeToJsonElement(FileCancelPayload(item.transferId, "USER_CANCELLED")),
                                )
                            }
                        }
                    }
                }
                finish(false, delayCloseMs = 150L)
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
                                items.forEach { item ->
                                    emitUpdate(
                                        DirectFileTransferUi(
                                            transferId = item.transferId,
                                            direction = "outgoing",
                                            peerName = targetDeviceName,
                                            fileName = item.source.name,
                                            sizeBytes = item.source.sizeBytes,
                                            bytesTransferred = 0L,
                                            status = "failed",
                                            batchIndex = item.batchIndex,
                                            batchTotal = total,
                                            errorMessage = "ID perangkat tujuan tidak cocok.",
                                        ),
                                    )
                                }
                                finish(false)
                            }
                        }

                        "error" -> {
                            val msg = runCatching {
                                ProtocolJson.decodeFromJsonElement<com.moremta.app.protocol.ErrorPayload>(env.payload).message
                            }.getOrDefault("Perangkat tujuan sedang offline.")
                            items.forEach { item ->
                                if (!item.done.get()) {
                                    emitUpdate(
                                        DirectFileTransferUi(
                                            transferId = item.transferId,
                                            direction = "outgoing",
                                            peerName = targetDeviceName,
                                            fileName = item.source.name,
                                            sizeBytes = item.source.sizeBytes,
                                            bytesTransferred = item.ackedBytes.get(),
                                            status = "failed",
                                            batchIndex = item.batchIndex,
                                            batchTotal = total,
                                            viaLan = viaLan,
                                            errorMessage = msg,
                                        ),
                                    )
                                }
                            }
                            finish(false)
                        }

                        "file_cancel" -> {
                            cancelled.set(true)
                            finish(false)
                        }

                        "file_progress" -> {
                            val prog = runCatching { ProtocolJson.decodeFromJsonElement<FileProgressPayload>(env.payload) }.getOrNull() ?: return
                            val item = itemMap[prog.transferId] ?: return
                            if (item.done.get()) return
                            if (prog.bytesReceived > item.ackedBytes.get()) {
                                val clamped = prog.bytesReceived.coerceAtMost(item.source.sizeBytes)
                                item.ackedBytes.set(clamped)
                                emitUpdate(
                                    DirectFileTransferUi(
                                        transferId = item.transferId,
                                        direction = "outgoing",
                                        peerName = targetDeviceName,
                                        fileName = item.source.name,
                                        sizeBytes = item.source.sizeBytes,
                                        bytesTransferred = clamped,
                                        status = "transferring",
                                        batchIndex = item.batchIndex,
                                        batchTotal = total,
                                        viaLan = viaLan,
                                    ),
                                )
                            }
                        }

                        "auth_accept" -> {
                            // Kirim file_offer untuk SEMUA file sekaligus agar penerima membuka semua stream paralel!
                            items.forEach { item ->
                                val offer = FileOfferPayload(
                                    transferId = item.transferId,
                                    fileName = item.source.name,
                                    mimeType = item.source.mimeType,
                                    sizeBytes = item.source.sizeBytes,
                                    sha256 = item.sha256,
                                    chunkSize = chunkSize,
                                )
                                sendEnv(ws, "file_offer", ProtocolJson.encodeToJsonElement(offer))
                            }
                        }

                        "file_reject" -> {
                            items.forEach { item ->
                                if (!item.done.get()) {
                                    emitUpdate(
                                        DirectFileTransferUi(
                                            transferId = item.transferId,
                                            direction = "outgoing",
                                            peerName = targetDeviceName,
                                            fileName = item.source.name,
                                            sizeBytes = item.source.sizeBytes,
                                            bytesTransferred = 0L,
                                            status = "rejected",
                                            batchIndex = item.batchIndex,
                                            batchTotal = total,
                                            viaLan = viaLan,
                                            errorMessage = "Pengiriman file ditolak perangkat tujuan.",
                                        ),
                                    )
                                }
                            }
                            finish(false)
                        }

                        "file_accept" -> {
                            val accept = runCatching { ProtocolJson.decodeFromJsonElement<FileAcceptPayload>(env.payload) }.getOrNull() ?: return
                            val item = itemMap[accept.transferId] ?: return
                            if (!item.sending.compareAndSet(false, true)) return
                            val startOffset = accept.resumeOffset
                            item.ackedBytes.set(startOffset)
                            emitUpdate(
                                DirectFileTransferUi(
                                    transferId = item.transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = item.source.name,
                                    sizeBytes = item.source.sizeBytes,
                                    bytesTransferred = startOffset,
                                    status = "transferring",
                                    batchIndex = item.batchIndex,
                                    batchTotal = total,
                                    viaLan = viaLan,
                                ),
                            )
                            // Luncurkan coroutine paralel untuk setiap file!
                            scope.launch {
                                try {
                                    item.source.openStream()?.use { inp ->
                                        if (startOffset > 0L) inp.skip(startOffset)
                                        val buf = ByteArray(chunkSize)
                                        var offset = startOffset
                                        while (offset < item.source.sizeBytes) {
                                            if (cancelled.get() || settled.get() || item.done.get()) break

                                            var waitedMs = 0L
                                            while (offset - item.ackedBytes.get() >= maxInFlightPerFile && !cancelled.get() && !settled.get() && !item.done.get() && waitedMs < 1200L) {
                                                delay(15L)
                                                waitedMs += 15L
                                            }
                                            if (cancelled.get() || settled.get() || item.done.get()) break

                                            while (ws.queueSize() > maxSocketQueue && !cancelled.get() && !settled.get() && !item.done.get()) {
                                                delay(15L)
                                            }
                                            if (cancelled.get() || settled.get() || item.done.get()) break

                                            val read = readFullyChunk(inp, buf)
                                            if (read <= 0) break
                                            val slice = if (read == buf.size) buf else buf.copyOf(read)
                                            val pkt = BinaryFrameCodec.encodeFileChunk(item.transferUuid, offset, slice)
                                            ws.send(pkt.toByteString())
                                            offset += read

                                            if (item.ackedBytes.get() == 0L && item.source.sizeBytes > 0L) {
                                                val soft = minOf((item.source.sizeBytes * 95L) / 100L, offset)
                                                emitUpdate(
                                                    DirectFileTransferUi(
                                                        transferId = item.transferId,
                                                        direction = "outgoing",
                                                        peerName = targetDeviceName,
                                                        fileName = item.source.name,
                                                        sizeBytes = item.source.sizeBytes,
                                                        bytesTransferred = soft,
                                                        status = "transferring",
                                                        batchIndex = item.batchIndex,
                                                        batchTotal = total,
                                                        viaLan = viaLan,
                                                    ),
                                                )
                                            }
                                            if (total > 1) yield()
                                        }
                                    } ?: throw IllegalStateException("Tidak dapat membuka file.")

                                    if (cancelled.get() || settled.get() || item.done.get()) return@launch

                                    while (ws.queueSize() > maxSocketQueue && !cancelled.get() && !settled.get()) {
                                        delay(20L)
                                    }
                                    if (cancelled.get() || settled.get() || item.done.get()) return@launch

                                    emitUpdate(
                                        DirectFileTransferUi(
                                            transferId = item.transferId,
                                            direction = "outgoing",
                                            peerName = targetDeviceName,
                                            fileName = item.source.name,
                                            sizeBytes = item.source.sizeBytes,
                                            bytesTransferred = maxOf(item.ackedBytes.get(), (item.source.sizeBytes * 98L) / 100L),
                                            status = "verifying",
                                            batchIndex = item.batchIndex,
                                            batchTotal = total,
                                            viaLan = viaLan,
                                        ),
                                    )
                                    sendEnv(
                                        ws,
                                        "file_complete",
                                        ProtocolJson.encodeToJsonElement(FileCompletePayload(transferId = item.transferId)),
                                    )
                                } catch (t: Throwable) {
                                    if (!cancelled.get() && !settled.get()) {
                                        item.done.set(true)
                                        emitUpdate(
                                            DirectFileTransferUi(
                                                transferId = item.transferId,
                                                direction = "outgoing",
                                                peerName = targetDeviceName,
                                                fileName = item.source.name,
                                                sizeBytes = item.source.sizeBytes,
                                                bytesTransferred = item.ackedBytes.get(),
                                                status = "failed",
                                                batchIndex = item.batchIndex,
                                                batchTotal = total,
                                                viaLan = viaLan,
                                                errorMessage = t.message ?: "Gagal mengirim file.",
                                            ),
                                        )
                                        finish(false)
                                    }
                                }
                            }
                        }

                        "file_complete" -> {
                            val comp = runCatching { ProtocolJson.decodeFromJsonElement<FileCompletePayload>(env.payload) }.getOrNull() ?: return
                            val item = itemMap[comp.transferId] ?: return
                            if (!item.done.compareAndSet(false, true)) return
                            emitUpdate(
                                DirectFileTransferUi(
                                    transferId = item.transferId,
                                    direction = "outgoing",
                                    peerName = targetDeviceName,
                                    fileName = item.source.name,
                                    sizeBytes = item.source.sizeBytes,
                                    bytesTransferred = item.source.sizeBytes,
                                    status = "completed",
                                    batchIndex = item.batchIndex,
                                    batchTotal = total,
                                    viaLan = viaLan,
                                ),
                            )
                            if (completedCount.incrementAndGet() >= total) {
                                finish(true)
                            }
                        }
                    }
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    if (!cancelled.get() && !settled.get()) {
                        items.forEach { item ->
                            if (!item.done.get()) {
                                emitUpdate(
                                    DirectFileTransferUi(
                                        transferId = item.transferId,
                                        direction = "outgoing",
                                        peerName = targetDeviceName,
                                        fileName = item.source.name,
                                        sizeBytes = item.source.sizeBytes,
                                        bytesTransferred = item.ackedBytes.get(),
                                        status = "failed",
                                        batchIndex = item.batchIndex,
                                        batchTotal = total,
                                        viaLan = viaLan,
                                        errorMessage = "Gagal terhubung ke perangkat tujuan. Periksa koneksi internet.",
                                    ),
                                )
                            }
                        }
                        finish(false)
                    }
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    if (!cancelled.get() && !settled.get()) {
                        items.forEach { item ->
                            if (!item.done.get()) {
                                emitUpdate(
                                    DirectFileTransferUi(
                                        transferId = item.transferId,
                                        direction = "outgoing",
                                        peerName = targetDeviceName,
                                        fileName = item.source.name,
                                        sizeBytes = item.source.sizeBytes,
                                        bytesTransferred = item.ackedBytes.get(),
                                        status = "failed",
                                        batchIndex = item.batchIndex,
                                        batchTotal = total,
                                        viaLan = viaLan,
                                        errorMessage = "Koneksi terputus sebelum file selesai dikirim.",
                                    ),
                                )
                            }
                        }
                        finish(false)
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
