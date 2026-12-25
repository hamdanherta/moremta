package com.moremta.app.input

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.moremta.app.capture.HostSessionManager
import com.moremta.app.capture.StandbyForegroundService
import com.moremta.app.protocol.CoordinateMapper
import com.moremta.app.protocol.InputGesturePayload
import com.moremta.app.protocol.InputKeyPayload
import com.moremta.app.protocol.InputTouchPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import kotlin.math.hypot

class MoremtaAccessibilityService : AccessibilityService() {

    private var activeDragStartX: Float = 0f
    private var activeDragStartY: Float = 0f
    private var activeDragStartMs: Long = 0L
    private var isDragging: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var privacyOverlayView: View? = null

    @Volatile
    var isPrivacyScreenActive: Boolean = false
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true
        // Jaga server WSS & penemuan LAN tetap hidup lewat Aksesibilitas meski app dihapus dari Recent Apps!
        // Dibungkus runCatching agar ForegroundServiceStartNotAllowedException di Android 14–16 TIDAK PERNAH mematikan layanan Aksesibilitas!
        runCatching { HostSessionManager.ensureStandbyListening(applicationContext) }
            .onFailure { Log.w(TAG, "Gagal mulai standby WSS dari Aksesibilitas: ${it.message}") }
        runCatching { StandbyForegroundService.ensureRunning(applicationContext) }
            .onFailure { Log.w(TAG, "StandbyFGS dilewati di latar belakang (Android 14+): ${it.message}") }
        Log.i(TAG, "MoremtaAccessibilityService terhubung — Standby WSS aktif")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Layanan ini hanya untuk injeksi input/navigasi dan emergency screenshot bila diminta.
    }

    override fun onInterrupt() {
        Log.w(TAG, "MoremtaAccessibilityService terinterupsi")
    }

    override fun onDestroy() {
        setPrivacyScreen(false)
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        super.onDestroy()
    }

    /**
     * Gelapkan / matikan lampu layar fisik HP tanpa memblokir sentuhan & tanpa menghitamkan stream video.
     * Memakai 1x1 TYPE_ACCESSIBILITY_OVERLAY transparan dengan screenBrightness = BRIGHTNESS_OVERRIDE_OFF (0.0f)
     * + FLAG_KEEP_SCREEN_ON agar layar tetap hidup untuk remote kontrol tapi gelap secara fisik.
     */
    fun setPrivacyScreen(enable: Boolean): Boolean {
        isPrivacyScreenActive = enable
        mainHandler.post {
            val wm = getSystemService(WindowManager::class.java) ?: return@post
            if (!enable) {
                privacyOverlayView?.let { v ->
                    runCatching { wm.removeViewImmediate(v) }
                }
                privacyOverlayView = null
                return@post
            }
            if (privacyOverlayView != null) return@post
            try {
                val view = View(this)
                val params = WindowManager.LayoutParams(
                    1,
                    1,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
                }
                wm.addView(view, params)
                privacyOverlayView = view
            } catch (e: Exception) {
                Log.w(TAG, "Gagal memasang overlay gelapkan layar: ${e.message}")
                isPrivacyScreenActive = false
            }
        }
        return true
    }

    fun performGesture(
        payload: InputGesturePayload,
        onCompleted: ((Boolean, String) -> Unit)? = null,
    ): Boolean {
        val (w, h) = getRealDisplaySize()
        if (w <= 0 || h <= 0) {
            onCompleted?.invoke(false, "Ukuran layar tidak valid")
            return false
        }

        return when (payload.gesture) {
            "tap" -> dispatchSingleStroke(
                x1 = payload.x1,
                y1 = payload.y1,
                x2 = payload.x1,
                y2 = payload.y1,
                w = w,
                h = h,
                durationMs = payload.durationMs.coerceIn(20L, 200L),
                label = "Tap",
                onCompleted = onCompleted,
            )

            "long_press" -> dispatchSingleStroke(
                x1 = payload.x1,
                y1 = payload.y1,
                x2 = payload.x1,
                y2 = payload.y1,
                w = w,
                h = h,
                durationMs = payload.durationMs.coerceIn(450L, 2500L),
                label = "Long Press",
                onCompleted = onCompleted,
            )

            "swipe", "scroll" -> dispatchSingleStroke(
                x1 = payload.x1,
                y1 = payload.y1,
                x2 = payload.x2 ?: payload.x1,
                y2 = payload.y2 ?: payload.y1,
                w = w,
                h = h,
                durationMs = payload.durationMs.coerceIn(60L, 1200L),
                label = if (payload.gesture == "scroll") "Scroll" else "Swipe",
                onCompleted = onCompleted,
            )

            "pinch" -> dispatchPinch(payload, w, h, onCompleted)
            else -> false
        }
    }

    fun performTouch(
        payload: InputTouchPayload,
        onCompleted: ((Boolean, String) -> Unit)? = null,
    ): Boolean {
        val first = payload.pointers.firstOrNull() ?: return false
        return when (payload.action) {
            "down" -> {
                activeDragStartX = first.x
                activeDragStartY = first.y
                activeDragStartMs = System.currentTimeMillis()
                isDragging = true
                true
            }

            "move" -> true

            "up" -> {
                if (!isDragging) return true
                isDragging = false
                val elapsed = (System.currentTimeMillis() - activeDragStartMs).coerceIn(30L, 1500L)
                val dist = hypot((first.x - activeDragStartX).toDouble(), (first.y - activeDragStartY).toDouble())
                val gestureName = when {
                    dist > 0.02 -> "swipe"
                    elapsed >= 450L -> "long_press"
                    else -> "tap"
                }
                performGesture(
                    InputGesturePayload(
                        gesture = gestureName,
                        x1 = activeDragStartX,
                        y1 = activeDragStartY,
                        x2 = first.x,
                        y2 = first.y,
                        durationMs = if (gestureName == "tap") 50L else elapsed,
                    ),
                    onCompleted,
                )
            }

            "cancel" -> {
                isDragging = false
                true
            }

            else -> false
        }
    }

    fun performKey(payload: InputKeyPayload): Boolean {
        return when (payload.kind) {
            "system" -> when (payload.action) {
                "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
                "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
                "lock_screen" -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                "volume_up" -> adjustVolume(AudioManager.ADJUST_RAISE)
                "volume_down" -> adjustVolume(AudioManager.ADJUST_LOWER)
                "volume_mute" -> adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE)
                "rotate" -> true // Diinformasikan ke Host untuk rotasi/orientasi
                else -> false
            }

            "text" -> {
                val text = payload.text ?: return false
                injectTextToFocusedNode(text)
            }

            "key" -> when (payload.action) {
                "backspace" -> deleteLastCharInFocusedNode()
                "enter" -> {
                    val node = findFocusedEditableNode()
                    if (node != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    } else {
                        injectTextToFocusedNode("\n")
                    }
                }
                "escape" -> performGlobalAction(GLOBAL_ACTION_BACK)
                "tab" -> injectTextToFocusedNode("\t")
                else -> true
            }

            else -> false
        }
    }

    /**
     * Mode tanpa popup MediaProjection (API 30+): takeScreenshot() untuk akses otomatis via Password
     * maupun fallback saat MediaProjection tidak aktif. Di-scale ke 540px agar ringan & cepat.
     */
    fun captureEmergencyScreenshotJpeg(onResult: (ByteArray?, Int) -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            onResult(null, -1)
            return
        }
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuffer = screenshot.hardwareBuffer
                        val colorSpace = screenshot.colorSpace
                        try {
                            val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                            val swBitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                            hwBitmap?.recycle()
                            if (swBitmap != null) {
                                val maxW = 540
                                val finalBmp = if (swBitmap.width > maxW && swBitmap.width > 0) {
                                    val newH = (swBitmap.height * maxW / swBitmap.width).coerceAtLeast(1)
                                    val scaled = Bitmap.createScaledBitmap(swBitmap, maxW, newH, true)
                                    swBitmap.recycle()
                                    scaled
                                } else {
                                    swBitmap
                                }
                                val out = ByteArrayOutputStream()
                                finalBmp.compress(Bitmap.CompressFormat.JPEG, 65, out)
                                finalBmp.recycle()
                                onResult(out.toByteArray(), 0)
                            } else {
                                onResult(null, -2)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Gagal konversi emergency screenshot: ${e.message}")
                            onResult(null, -3)
                        } finally {
                            hwBuffer.close()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "takeScreenshot ditolak OS (errorCode=$errorCode)")
                        onResult(null, errorCode)
                    }
                },
            )
        } catch (e: Exception) {
            Log.w(TAG, "takeScreenshot exception: ${e.message}")
            onResult(null, -4)
        }
    }

    private fun dispatchSingleStroke(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        w: Int,
        h: Int,
        durationMs: Long,
        label: String,
        onCompleted: ((Boolean, String) -> Unit)?,
    ): Boolean {
        val p1 = CoordinateMapper.toPixel(x1, y1, w, h)
        val p2 = CoordinateMapper.toPixel(x2, y2, w, h)
        val path = Path().apply {
            moveTo(p1.x, p1.y)
            if (p1.x != p2.x || p1.y != p2.y) {
                lineTo(p2.x, p2.y)
            }
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    onCompleted?.invoke(true, "$label (${p1.x.toInt()},${p1.y.toInt()})")
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    onCompleted?.invoke(false, "$label dibatalkan")
                }
            },
            null,
        )
    }

    private fun dispatchPinch(
        payload: InputGesturePayload,
        w: Int,
        h: Int,
        onCompleted: ((Boolean, String) -> Unit)?,
    ): Boolean {
        val cx = (payload.centerX ?: 0.5f).coerceIn(0.1f, 0.9f)
        val cy = (payload.centerY ?: 0.5f).coerceIn(0.1f, 0.9f)
        val startHalf = ((payload.startDistance ?: 0.12f) / 2f).coerceIn(0.03f, 0.4f)
        val endHalf = ((payload.endDistance ?: 0.30f) / 2f).coerceIn(0.03f, 0.45f)
        val duration = payload.durationMs.coerceIn(120L, 1000L)

        val f1Start = CoordinateMapper.toPixel(cx - startHalf, cy, w, h)
        val f1End = CoordinateMapper.toPixel(cx - endHalf, cy, w, h)
        val f2Start = CoordinateMapper.toPixel(cx + startHalf, cy, w, h)
        val f2End = CoordinateMapper.toPixel(cx + endHalf, cy, w, h)

        val path1 = Path().apply {
            moveTo(f1Start.x, f1Start.y)
            lineTo(f1End.x, f1End.y)
        }
        val path2 = Path().apply {
            moveTo(f2Start.x, f2Start.y)
            lineTo(f2End.x, f2End.y)
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path1, 0L, duration))
            .addStroke(GestureDescription.StrokeDescription(path2, 0L, duration))
            .build()

        return dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    onCompleted?.invoke(true, "Pinch zoom")
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    onCompleted?.invoke(false, "Pinch dibatalkan")
                }
            },
            null,
        )
    }

    private fun adjustVolume(direction: Int): Boolean {
        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return true
    }

    private fun findFocusedEditableNode(): AccessibilityNodeInfo? {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) return focused
        return null
    }

    private fun injectTextToFocusedNode(appendText: String): Boolean {
        val node = findFocusedEditableNode() ?: return false
        val current = node.text?.toString() ?: ""
        val hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null
        val base = if (hint != null && current == hint) "" else current
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, base + appendText)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun deleteLastCharInFocusedNode(): Boolean {
        val node = findFocusedEditableNode() ?: return false
        val current = node.text?.toString() ?: ""
        if (current.isEmpty()) return true
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                current.dropLast(1),
            )
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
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
