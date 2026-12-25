package com.moremta.app.transfer

import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.protocol.FileOfferPayload
import com.moremta.app.security.CryptoUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class TransferDirection { INCOMING, OUTGOING }
enum class TransferStatus { OFFERED, TRANSFERRING, VERIFYING, COMPLETED, FAILED, CANCELLED, REJECTED }

data class TransferItemState(
    val transferId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val bytesTransferred: Long,
    val sha256: String,
    val direction: TransferDirection,
    val status: TransferStatus,
    val savedPath: String? = null,
    val errorMessage: String? = null,
) {
    val progress: Float
        get() = if (sizeBytes <= 0L) 0f else (bytesTransferred.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
}

/**
 * Mengelola transfer file dua arah (chunk 64 KB, resume offset, verifikasi SHA-256, batal).
 */
class FileTransferManager(initialDownloadDir: File) {
    @Volatile
    private var downloadDir: File = initialDownloadDir

    fun updateDownloadDir(newDir: File) {
        newDir.mkdirs()
        downloadDir = newDir
    }
    private data class IncomingSession(
        val offer: FileOfferPayload,
        val tempFile: File,
        val finalFile: File,
        val raf: RandomAccessFile,
        var bytesReceived: Long,
    )

    private val incoming = ConcurrentHashMap<String, IncomingSession>()
    private val _transfers = MutableStateFlow<List<TransferItemState>>(emptyList())
    val transfers: StateFlow<List<TransferItemState>> = _transfers.asStateFlow()

    fun registerIncomingOffer(offer: FileOfferPayload): Long {
        downloadDir.mkdirs()
        val safeName = sanitizeFileName(offer.fileName)
        val tempFile = File(downloadDir, ".${offer.transferId}.part")
        val finalFile = resolveUniqueFile(downloadDir, safeName)

        val existingOffset = if (tempFile.exists() && tempFile.length() <= offer.sizeBytes) {
            tempFile.length()
        } else {
            if (tempFile.exists()) tempFile.delete()
            0L
        }

        upsertTransfer(
            TransferItemState(
                transferId = offer.transferId,
                fileName = safeName,
                mimeType = offer.mimeType,
                sizeBytes = offer.sizeBytes,
                bytesTransferred = existingOffset,
                sha256 = offer.sha256,
                direction = TransferDirection.INCOMING,
                status = TransferStatus.OFFERED,
                savedPath = finalFile.absolutePath,
            ),
        )
        return existingOffset
    }

    fun acceptIncoming(offer: FileOfferPayload): Long {
        downloadDir.mkdirs()
        val safeName = sanitizeFileName(offer.fileName)
        val tempFile = File(downloadDir, ".${offer.transferId}.part")
        val finalFile = resolveUniqueFile(downloadDir, safeName)

        val resumeOffset = if (tempFile.exists() && tempFile.length() <= offer.sizeBytes) {
            tempFile.length()
        } else {
            if (tempFile.exists()) tempFile.delete()
            0L
        }

        val raf = RandomAccessFile(tempFile, "rw")
        raf.seek(resumeOffset)
        incoming[offer.transferId] = IncomingSession(
            offer = offer,
            tempFile = tempFile,
            finalFile = finalFile,
            raf = raf,
            bytesReceived = resumeOffset,
        )

        updateTransfer(offer.transferId) {
            it.copy(status = TransferStatus.TRANSFERRING, bytesTransferred = resumeOffset)
        }
        return resumeOffset
    }

    fun rejectIncoming(transferId: String) {
        updateTransfer(transferId) { it.copy(status = TransferStatus.REJECTED) }
    }

    fun handleIncomingChunk(packet: BinaryFrameCodec.FileChunkPacket): Long? {
        val id = packet.transferId.toString()
        val session = incoming[id] ?: return null
        synchronized(session) {
            session.raf.seek(packet.offset)
            session.raf.write(packet.payload)
            session.bytesReceived = maxOf(session.bytesReceived, packet.offset + packet.payload.size)
            updateTransfer(id) { it.copy(bytesTransferred = session.bytesReceived) }
            return session.bytesReceived
        }
    }

    fun finalizeIncoming(transferId: String): Pair<Boolean, String> {
        val session = incoming.remove(transferId) ?: return false to ""
        updateTransfer(transferId) { it.copy(status = TransferStatus.VERIFYING) }

        return try {
            synchronized(session) {
                session.raf.fd.sync()
                session.raf.close()
            }
            val computed = computeFileSha256(session.tempFile)
            val ok = computed.equals(session.offer.sha256, ignoreCase = true)
            if (ok) {
                if (session.finalFile.exists()) session.finalFile.delete()
                val renamed = session.tempFile.renameTo(session.finalFile)
                if (!renamed) {
                    session.tempFile.copyTo(session.finalFile, overwrite = true)
                    session.tempFile.delete()
                }
                updateTransfer(transferId) {
                    it.copy(
                        status = TransferStatus.COMPLETED,
                        bytesTransferred = session.offer.sizeBytes,
                        savedPath = session.finalFile.absolutePath,
                    )
                }
            } else {
                session.tempFile.delete()
                updateTransfer(transferId) {
                    it.copy(
                        status = TransferStatus.FAILED,
                        errorMessage = "Checksum SHA-256 tidak cocok (file korup).",
                    )
                }
            }
            ok to computed
        } catch (e: Exception) {
            runCatching { session.raf.close() }
            updateTransfer(transferId) {
                it.copy(status = TransferStatus.FAILED, errorMessage = e.message ?: "Gagal menyimpan file")
            }
            false to ""
        }
    }

    fun cancelTransfer(transferId: String) {
        incoming.remove(transferId)?.let { session ->
            runCatching { session.raf.close() }
        }
        updateTransfer(transferId) { it.copy(status = TransferStatus.CANCELLED) }
    }

    fun recordOutgoingProgress(
        transferId: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        bytesSent: Long,
        sha256: String,
        status: TransferStatus,
        errorMessage: String? = null,
    ) {
        upsertTransfer(
            TransferItemState(
                transferId = transferId,
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                bytesTransferred = bytesSent,
                sha256 = sha256,
                direction = TransferDirection.OUTGOING,
                status = status,
                errorMessage = errorMessage,
            ),
        )
    }

    private fun upsertTransfer(item: TransferItemState) {
        val current = _transfers.value.filterNot { it.transferId == item.transferId }
        _transfers.value = listOf(item) + current
    }

    private fun updateTransfer(transferId: String, transform: (TransferItemState) -> TransferItemState) {
        _transfers.value = _transfers.value.map {
            if (it.transferId == transferId) transform(it) else it
        }
    }

    companion object {
        fun computeFileSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(65_536)
            FileInputStream(file).use { fis ->
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            return CryptoUtils.bytesToHex(md.digest())
        }

        fun sanitizeFileName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
            val cleaned = base.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1F]"), "_")
            return cleaned.ifBlank { "file_${System.currentTimeMillis()}" }
        }

        fun resolveUniqueFile(dir: File, fileName: String): File {
            var candidate = File(dir, fileName)
            if (!candidate.exists()) return candidate
            val dot = fileName.lastIndexOf('.')
            val stem = if (dot > 0) fileName.substring(0, dot) else fileName
            val ext = if (dot > 0) fileName.substring(dot) else ""
            var idx = 1
            while (candidate.exists()) {
                candidate = File(dir, "${stem}_($idx)$ext")
                idx++
            }
            return candidate
        }
    }
}
