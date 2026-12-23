package com.moremta.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class CoordinateMapperTest {

    @Test
    fun toPixel_mapsCenterAndCornersAccurately() {
        val center = CoordinateMapper.toPixel(0.5f, 0.5f, 1080, 2400)
        assertEquals(539.5f, center.x, 0.01f)
        assertEquals(1199.5f, center.y, 0.01f)

        val topLeft = CoordinateMapper.toPixel(0f, 0f, 1080, 2400)
        assertEquals(0f, topLeft.x, 0.01f)
        assertEquals(0f, topLeft.y, 0.01f)

        val bottomRight = CoordinateMapper.toPixel(1f, 1f, 1080, 2400)
        assertEquals(1079f, bottomRight.x, 0.01f)
        assertEquals(2399f, bottomRight.y, 0.01f)
    }

    @Test
    fun toPixel_clampsOutOfRangeCoordinates() {
        val clamped = CoordinateMapper.toPixel(-0.25f, 1.8f, 720, 1280)
        assertEquals(0f, clamped.x, 0.01f)
        assertEquals(1279f, clamped.y, 0.01f)
    }
}
