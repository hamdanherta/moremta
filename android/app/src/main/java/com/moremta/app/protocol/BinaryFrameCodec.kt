package com.moremta.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Codec biner untuk frame video (0x01), audio (0x02, reserved), dan file chunk (0x03)
 * sesuai protocol/PROTOCOL.md Bagian 6.
 */
object BinaryFrameCodec {
    const val TYPE_VIDEO: Byte = 0x01
    const val TYPE_AUDIO: Byte = 0x02
    const val TYPE_FILE_CHUNK: Byte = 0x03

    const val VIDEO_HEADER_SIZE = 18
    const val AUDIO_HEADER_SIZE = 10
    const val FILE_CHUNK_HEADER_SIZE = 29

    const val FLAG_KEYFRAME: Int = 0x01
    const val FLAG_CODEC_CONFIG: Int = 0x02
    const val FLAG_EMERGENCY_JPEG: Int = 0x04

    data class VideoFramePacket(
        val flags: Int,
        val seq: Int,
        val ptsUs: Long,
        val payload: ByteArray,
    ) {
        val isKeyframe: Boolean get() = (flags and FLAG_KEYFRAME) != 0
        val isCodecConfig: Boolean get() = (flags and FLAG_CODEC_CONFIG) != 0
        val isEmergencyJpeg: Boolean get() = (flags and FLAG_EMERGENCY_JPEG) != 0

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is VideoFramePacket) return false
            return flags == other.flags &&
                seq == other.seq &&
                ptsUs == other.ptsUs &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = flags
            result = 31 * result + seq
            result = 31 * result + ptsUs.hashCode()
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    data class FileChunkPacket(
        val transferId: UUID,
        val offset: Long,
        val payload: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is FileChunkPacket) return false
            return transferId == other.transferId &&
                offset == other.offset &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = transferId.hashCode()
            result = 31 * result + offset.hashCode()
            result = 31 * result + payload.contentHashCode()
            return result
        }
    }

    fun encodeVideoFrame(
        flags: Int,
        seq: Int,
        ptsUs: Long,
        payload: ByteArray,
    ): ByteArray {
        val out = ByteArray(VIDEO_HEADER_SIZE + payload.size)
        val buffer = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        buffer.put(TYPE_VIDEO)
        buffer.put((flags and 0xFF).toByte())
        buffer.putInt(seq)
        buffer.putLong(ptsUs)
        buffer.putInt(payload.size)
        buffer.put(payload)
        return out
    }

    fun decodeVideoFrame(bytes: ByteArray): VideoFramePacket {
        require(bytes.size >= VIDEO_HEADER_SIZE) {
            "Frame biner terlalu pendek: ${bytes.size} byte (minimum $VIDEO_HEADER_SIZE)"
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val type = buffer.get()
        require(type == TYPE_VIDEO) {
            "Tipe frame tidak dikenal: 0x${type.toUByte().toString(16)}"
        }
        val flags = buffer.get().toInt() and 0xFF
        val seq = buffer.getInt()
        val ptsUs = buffer.getLong()
        val payloadLen = buffer.getInt()
        require(payloadLen >= 0 && bytes.size == VIDEO_HEADER_SIZE + payloadLen) {
            "Panjang payload tidak cocok: header=$payloadLen, aktual=${bytes.size - VIDEO_HEADER_SIZE}"
        }
        val payload = ByteArray(payloadLen)
        buffer.get(payload)
        return VideoFramePacket(
            flags = flags,
            seq = seq,
            ptsUs = ptsUs,
            payload = payload,
        )
    }

    fun encodeFileChunk(
        transferId: UUID,
        offset: Long,
        payload: ByteArray,
    ): ByteArray {
        require(offset >= 0L) { "Offset tidak boleh negatif: $offset" }
        val out = ByteArray(FILE_CHUNK_HEADER_SIZE + payload.size)
        val buffer = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        buffer.put(TYPE_FILE_CHUNK)
        buffer.putLong(transferId.mostSignificantBits)
        buffer.putLong(transferId.leastSignificantBits)
        buffer.putLong(offset)
        buffer.putInt(payload.size)
        buffer.put(payload)
        return out
    }

    data class AudioPcmPacket(
        val flags: Int,
        val seq: Int,
        val sampleRateHz: Int,
        val pcm16Le: ByteArray,
    )

    fun encodeAudioPcm(
        seq: Int,
        sampleRateHz: Int,
        pcm16Le: ByteArray,
        flags: Int = 0,
    ): ByteArray {
        val out = ByteArray(AUDIO_HEADER_SIZE + pcm16Le.size)
        val buffer = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        buffer.put(TYPE_AUDIO)
        buffer.put((flags and 0xFF).toByte())
        buffer.putInt(seq)
        buffer.putInt(sampleRateHz)
        buffer.put(pcm16Le)
        return out
    }

    fun decodeAudioPcm(bytes: ByteArray): AudioPcmPacket {
        require(bytes.size >= AUDIO_HEADER_SIZE) {
            "Frame audio terlalu pendek: ${bytes.size}"
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val type = buffer.get()
        require(type == TYPE_AUDIO) { "Bukan frame audio: $type" }
        val flags = buffer.get().toInt() and 0xFF
        val seq = buffer.getInt()
        val sampleRateHz = buffer.getInt()
        val pcm = ByteArray(bytes.size - AUDIO_HEADER_SIZE)
        buffer.get(pcm)
        return AudioPcmPacket(flags = flags, seq = seq, sampleRateHz = sampleRateHz, pcm16Le = pcm)
    }

    fun decodeFileChunk(bytes: ByteArray): FileChunkPacket {
        require(bytes.size >= FILE_CHUNK_HEADER_SIZE) {
            "Frame chunk terlalu pendek: ${bytes.size} byte (minimum $FILE_CHUNK_HEADER_SIZE)"
        }
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val type = buffer.get()
        require(type == TYPE_FILE_CHUNK) {
            "Tipe frame bukan file chunk: 0x${type.toUByte().toString(16)}"
        }
        val msb = buffer.getLong()
        val lsb = buffer.getLong()
        val offset = buffer.getLong()
        val chunkLen = buffer.getInt()
        require(offset >= 0L && chunkLen >= 0 && bytes.size == FILE_CHUNK_HEADER_SIZE + chunkLen) {
            "Header chunk tidak valid: offset=$offset, len=$chunkLen, actual=${bytes.size - FILE_CHUNK_HEADER_SIZE}"
        }
        val payload = ByteArray(chunkLen)
        buffer.get(payload)
        return FileChunkPacket(
            transferId = UUID(msb, lsb),
            offset = offset,
            payload = payload,
        )
    }
}
