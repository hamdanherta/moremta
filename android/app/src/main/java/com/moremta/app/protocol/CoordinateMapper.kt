package com.moremta.app.protocol

/**
 * Mengonversi koordinat sentuh ternormalisasi (0.0..1.0) menjadi piksel layar perangkat.
 */
object CoordinateMapper {
    data class PixelPoint(val x: Float, val y: Float)

    fun toPixel(
        normX: Float,
        normY: Float,
        screenWidth: Int,
        screenHeight: Int,
    ): PixelPoint {
        require(screenWidth > 0 && screenHeight > 0) {
            "Dimensi layar harus positif: ${screenWidth}x${screenHeight}"
        }
        val clampedX = normX.coerceIn(0f, 1f)
        val clampedY = normY.coerceIn(0f, 1f)
        val maxX = (screenWidth - 1).coerceAtLeast(0).toFloat()
        val maxY = (screenHeight - 1).coerceAtLeast(0).toFloat()
        return PixelPoint(
            x = clampedX * maxX,
            y = clampedY * maxY,
        )
    }

    fun toNormalized(
        px: Float,
        py: Float,
        screenWidth: Int,
        screenHeight: Int,
    ): PixelPoint {
        require(screenWidth > 0 && screenHeight > 0) {
            "Dimensi layar harus positif: ${screenWidth}x${screenHeight}"
        }
        return PixelPoint(
            x = (px / screenWidth.toFloat()).coerceIn(0f, 1f),
            y = (py / screenHeight.toFloat()).coerceIn(0f, 1f),
        )
    }
}
