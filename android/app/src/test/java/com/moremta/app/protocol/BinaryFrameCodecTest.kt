package com.moremta.app.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BinaryFrameCodecTest {

    @Test
    fun encodeAndDecodeVideoFrame_roundTripMatchesSpec() {
        val annexBPayload = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x42)
        val encoded = BinaryFrameCodec.encodeVideoFrame(
            flags = BinaryFrameCodec.FLAG_KEYFRAME,
            seq = 123456,
            ptsUs = 9_876_543_210L,
            payload = annexBPayload,
        )

        // Header harus tepat 18 byte + payload
        assertEquals(18 + annexBPayload.size, encoded.size)
        // Byte pertama harus 0x01 (video)
        assertEquals(0x01.toByte(), encoded[0])
        assertEquals(0x01.toByte(), encoded[1])

        val decoded = BinaryFrameCodec.decodeVideoFrame(encoded)
        assertTrue(decoded.isKeyframe)
        assertFalse(decoded.isCodecConfig)
        assertEquals(123456, decoded.seq)
        assertEquals(9_876_543_210L, decoded.ptsUs)
        assertArrayEquals(annexBPayload, decoded.payload)
    }

    @Test(expected = IllegalArgumentException::class)
    fun decodeVideoFrame_rejectsTruncatedPacket() {
        val tooShort = ByteArray(10)
        BinaryFrameCodec.decodeVideoFrame(tooShort)
    }

    @Test(expected = IllegalArgumentException::class)
    fun decodeVideoFrame_rejectsUnknownFrameType() {
        val invalid = ByteArray(18)
        invalid[0] = 0x7F
        BinaryFrameCodec.decodeVideoFrame(invalid)
    }
}
