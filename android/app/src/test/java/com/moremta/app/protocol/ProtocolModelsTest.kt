package com.moremta.app.protocol

import com.moremta.app.capture.ScreenCaptureEncoder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.encodeToJsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolModelsTest {

    @Test
    fun protocolVersionCheck_detectsMismatch() {
        assertTrue(isProtocolVersionCompatible(1))
        assertFalse(isProtocolVersionCompatible(0))
        assertFalse(isProtocolVersionCompatible(2))
    }

    @Test
    fun messageEnvelope_roundTripSerialization() {
        val envelope = MessageEnvelope(
            v = 1,
            type = "input_gesture",
            id = "req-42",
            ts = 1734930000000L,
            payload = ProtocolJson.encodeToJsonElement(
                InputGesturePayload(gesture = "tap", x1 = 0.25f, y1 = 0.75f, durationMs = 50L),
            ),
        )
        val encoded = ProtocolJson.encodeToString(envelope)
        val decoded = ProtocolJson.decodeFromString<MessageEnvelope>(encoded)
        assertEquals(1, decoded.v)
        assertEquals("input_gesture", decoded.type)
        assertEquals("req-42", decoded.id)
    }

    @Test
    fun encoderConfig_alignsDimensionsToMultipleOf16() {
        val cfg = ScreenCaptureEncoder.computeAlignedVideoConfig(
            rawWidth = 1080,
            rawHeight = 2340,
            fps = 30,
            bitrateBps = 2_500_000,
        )
        assertEquals(0, cfg.width % 16)
        assertEquals(0, cfg.height % 16)
        assertEquals(720, cfg.width)
    }

    @Test
    fun containsSpsNal_detectsAnnexBSps() {
        val withSps = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x42, 0xE0.toByte(), 0x1F)
        val idrOnly = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x10)
        assertTrue(ScreenCaptureEncoder.containsSpsNal(withSps))
        assertFalse(ScreenCaptureEncoder.containsSpsNal(idrOnly))
    }
}
