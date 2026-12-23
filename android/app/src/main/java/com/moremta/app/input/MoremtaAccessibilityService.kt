package com.moremta.app.input

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.moremta.app.protocol.CoordinateMapper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MoremtaAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        Log.i(TAG, "MoremtaAccessibilityService terhubung")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Tidak memantau isi layar di Fase 1; layanan ini hanya untuk injeksi sentuhan.
    }

    override fun onInterrupt() {
        Log.w(TAG, "MoremtaAccessibilityService terinterupsi")
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    fun performTap(
        normX: Float,
        normY: Float,
        durationMs: Long = 50L,
        onCompleted: ((Boolean, Float, Float) -> Unit)? = null,
    ): Boolean {
        val (screenWidth, screenHeight) = getRealDisplaySize()
        if (screenWidth <= 0 || screenHeight <= 0) {
            onCompleted?.invoke(false, 0f, 0f)
            return false
        }
        val point = CoordinateMapper.toPixel(normX, normY, screenWidth, screenHeight)
        val safeDuration = durationMs.coerceIn(20L, 500L)
        val path = Path().apply {
            moveTo(point.x, point.y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, safeDuration)
        val gesture = GestureDescription.Builder()
            .addStroke(stroke)
            .build()

        return dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    onCompleted?.invoke(true, point.x, point.y)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    onCompleted?.invoke(false, point.x, point.y)
                }
            },
            null,
        )
    }

    private fun getRealDisplaySize(): Pair<Int, Int> {
        val wm = getSystemService(WindowManager::class.java) ?: return 0 to 0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    companion object {
        private const val TAG = "MoremtaA11y"

        @Volatile
        var instance: MoremtaAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
