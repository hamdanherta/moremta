package com.moremta.app.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Codec biner untuk frame video (type = 0x01) sesuai protocol/PROTOCOL.md Bagian 6.1.
 *
 * Struktur header 18 byte (Big-Endian):
 *  - offset 0  (1 byte) : type (0x01 = video)
 *  - offset 1  (1 byte) : flags (bit0 = keyframe, bit1 = codec config, bit2 = emergency jpeg)
 *  - offset 2  (4 byte) : seq (uint32)
 *  - offset 6  (8 byte) : ptsUs (uint64)
 *  - offset 14 (4 byte) : payloadLen (uint32)
 *  - offset 18 (N byte) : payload H.264 Annex B
 */
object BinaryFrameCodec {
    const val TYPE_VIDEO: Byte = 0x01
    const val VIDEO_HEADER_SIZE = 18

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
}
