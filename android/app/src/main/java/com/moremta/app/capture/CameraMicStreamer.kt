package com.moremta.app.capture

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.Image
import android.media.ImageReader
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import androidx.core.content.ContextCompat
import com.moremta.app.protocol.BinaryFrameCodec
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Streamer Kamera Depan/Belakang (Camera2) + Senter/Flash + Mikrofon (AudioRecord 16kHz PCM)
 * tanpa MediaProjection dan tanpa Layanan Aksesibilitas!
 */
class CameraMicStreamer(
    private val context: Context,
    private val onVideoPacket: (ByteArray) -> Unit,
    private val onAudioPacket: (ByteArray) -> Unit,
    private val onVideoDimensions: (width: Int, height: Int, fps: Int) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val videoSeq = AtomicInteger(0)
    private val audioSeq = AtomicInteger(0)
    private val running = AtomicBoolean(false)

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var sensorOrientation: Int = 90
    private var hasFlash: Boolean = false

    private var audioThread: Thread? = null
    private var audioRecord: AudioRecord? = null

    @Volatile var currentFacing: String = "back"
        private set
    @Volatile var torchEnabled: Boolean = false
        private set
    @Volatile var micEnabled: Boolean = true
        private set
    @Volatile var currentPreset: String = "balanced"
        private set

    @Volatile private var lastFrameSentMs: Long = 0L

    fun start(facing: String = "back", micOn: Boolean = true, preset: String = "balanced") {
        stop()
        running.set(true)
        currentFacing = if (facing == "front") "front" else "back"
        torchEnabled = false
        micEnabled = micOn
        currentPreset = preset

        startCameraInternal()
        if (micOn) {
            startAudioInternal()
        }
    }

    fun switchCamera(facing: String) {
        val next = if (facing == "front") "front" else "back"
        if (next == currentFacing && cameraDevice != null) return
        currentFacing = next
        torchEnabled = false
        if (running.get()) {
            stopCameraOnly()
            startCameraInternal()
        }
    }

    fun setPreset(preset: String) {
        if (preset == currentPreset) return
        currentPreset = preset
        if (running.get()) {
            stopCameraOnly()
            startCameraInternal()
        }
    }

    fun setTorch(enable: Boolean): Boolean {
        if (currentFacing == "front" || !hasFlash) {
            torchEnabled = false
            return false
        }
        torchEnabled = enable
        applyRepeatingRequest()
        return torchEnabled
    }

    fun setMicEnabled(enable: Boolean) {
        micEnabled = enable
        if (!running.get()) return
        if (enable && audioThread == null) {
            startAudioInternal()
        } else if (!enable) {
            stopAudioOnly()
        }
    }

    fun stop() {
        running.set(false)
        torchEnabled = false
        stopCameraOnly()
        stopAudioOnly()
    }

    private fun targetFps(): Int = when (currentPreset) {
        "default" -> 15
        "data_saver" -> 8
        else -> 12
    }

    private fun targetMaxWidth(): Int = when (currentPreset) {
        "default" -> 720
        "data_saver" -> 360
        else -> 480
    }

    private fun jpegQuality(): Int = when (currentPreset) {
        "default" -> 72
        "data_saver" -> 52
        else -> 64
    }

    @SuppressLint("MissingPermission")
    private fun startCameraInternal() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            onError("Izin Kamera belum diberikan di HP. Buka Moremta di HP lalu izinkan Kamera.")
            return
        }
        val mgr = cameraManager ?: run {
            onError("CameraManager tidak tersedia di perangkat ini.")
            return
        }
        val targetLens = if (currentFacing == "front") {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val cameraId = runCatching {
            mgr.cameraIdList.firstOrNull { id ->
                mgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == targetLens
            } ?: mgr.cameraIdList.firstOrNull()
        }.getOrNull()

        if (cameraId == null) {
            onError("Kamera tidak ditemukan di HP ini.")
            return
        }

        val chars = runCatching { mgr.getCameraCharacteristics(cameraId) }.getOrNull()
        sensorOrientation = chars?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        hasFlash = chars?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

        val chosenSize = chooseBestSize(chars, targetMaxWidth())
        val isPortrait = sensorOrientation == 90 || sensorOrientation == 270
        val outW = if (isPortrait) chosenSize.height else chosenSize.width
        val outH = if (isPortrait) chosenSize.width else chosenSize.height
        onVideoDimensions(outW, outH, targetFps())

        val thread = HandlerThread("MoremtaCamera2").apply { start() }
        val handler = Handler(thread.looper)
        cameraThread = thread
        cameraHandler = handler

        val reader = ImageReader.newInstance(chosenSize.width, chosenSize.height, ImageFormat.YUV_420_888, 2)
        reader.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                if (!running.get()) return@setOnImageAvailableListener
                val now = System.currentTimeMillis()
                val minInterval = (1000L / targetFps()).coerceAtLeast(45L)
                if (now - lastFrameSentMs < minInterval) return@setOnImageAvailableListener
                lastFrameSentMs = now

                val jpeg = yuv420ImageToRotatedJpeg(img, sensorOrientation, jpegQuality())
                if (jpeg != null) {
                    val pkt = BinaryFrameCodec.encodeVideoFrame(
                        flags = BinaryFrameCodec.FLAG_EMERGENCY_JPEG or BinaryFrameCodec.FLAG_KEYFRAME,
                        seq = videoSeq.getAndIncrement(),
                        ptsUs = System.nanoTime() / 1000L,
                        payload = jpeg,
                    )
                    onVideoPacket(pkt)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Frame kamera dilewati: ${e.message}")
            } finally {
                img.close()
            }
        }, handler)
        imageReader = reader

        try {
            mgr.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (!running.get()) {
                            camera.close()
                            return
                        }
                        cameraDevice = camera
                        createSession(camera, reader)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        if (cameraDevice === camera) cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        if (cameraDevice === camera) cameraDevice = null
                        onError("Kamera gagal dibuka (kode $error). Pastikan aplikasi tidak sedang diblokir sistem.")
                    }
                },
                handler,
            )
        } catch (e: Exception) {
            onError("Gagal membuka kamera: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun createSession(camera: CameraDevice, reader: ImageReader) {
        val handler = cameraHandler ?: return
        try {
            camera.createCaptureSession(
                listOf(reader.surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (!running.get()) {
                            runCatching { session.close() }
                            return
                        }
                        captureSession = session
                        applyRepeatingRequest()
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        onError("Gagal mengonfigurasi sesi kamera.")
                    }
                },
                handler,
            )
        } catch (e: Exception) {
            onError("Sesi kamera error: ${e.message}")
        }
    }

    private fun applyRepeatingRequest() {
        val camera = cameraDevice ?: return
        val session = captureSession ?: return
        val reader = imageReader ?: return
        val handler = cameraHandler ?: return
        runCatching {
            val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(reader.surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                set(
                    CaptureRequest.FLASH_MODE,
                    if (torchEnabled && hasFlash && currentFacing == "back") {
                        CaptureRequest.FLASH_MODE_TORCH
                    } else {
                        CaptureRequest.FLASH_MODE_OFF
                    },
                )
            }
            session.setRepeatingRequest(req.build(), null, handler)
        }
    }

    private fun stopCameraOnly() {
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
        cameraThread?.quitSafely()
        cameraThread = null
        cameraHandler = null
    }

    @SuppressLint("MissingPermission")
    private fun startAudioInternal() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "Izin mikrofon belum diberikan")
            return
        }
        stopAudioOnly()
        val sampleRate = AUDIO_SAMPLE_RATE
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(3200)

        val recorder = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2,
            )
        }.getOrNull()

        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder?.release() }
            return
        }
        audioRecord = recorder
        val t = Thread({
            val chunk = ByteArray(1600) // 50ms @ 16kHz 16-bit mono
            try {
                recorder.startRecording()
                while (running.get() && micEnabled) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        val payload = if (read == chunk.size) chunk.copyOf() else chunk.copyOf(read)
                        val pkt = BinaryFrameCodec.encodeAudioPcm(
                            seq = audioSeq.getAndIncrement(),
                            sampleRateHz = sampleRate,
                            pcm16Le = payload,
                        )
                        onAudioPacket(pkt)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "AudioRecord loop berakhir: ${e.message}")
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }
        }, "MoremtaMicCapture")
        audioThread = t
        t.start()
    }

    private fun stopAudioOnly() {
        val rec = audioRecord
        audioRecord = null
        runCatching { rec?.stop() }
        runCatching { rec?.release() }
        audioThread?.interrupt()
        audioThread = null
    }

    private fun chooseBestSize(chars: CameraCharacteristics?, maxDim: Int): Size {
        val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.YUV_420_888)
        if (sizes.isNullOrEmpty()) return Size(640, 480)
        return sizes
            .filter { it.width <= 1280 && it.height <= 960 && it.width >= 320 }
            .minByOrNull { abs(it.width - maxDim) + abs(it.height - (maxDim * 3 / 4)) }
            ?: sizes.minByOrNull { abs(it.width - 640) }
            ?: Size(640, 480)
    }

    private fun yuv420ImageToRotatedJpeg(image: Image, rotationDeg: Int, quality: Int): ByteArray? {
        val w = image.width
        val h = image.height
        val nv21 = yuv420ToNv21(image) ?: return null
        val rawOut = ByteArrayOutputStream()
        val yuv = YuvImage(nv21, ImageFormat.NV21, w, h, null)
        yuv.compressToJpeg(Rect(0, 0, w, h), quality, rawOut)
        val rawBytes = rawOut.toByteArray()
        if (rotationDeg == 0) return rawBytes

        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return rawBytes
        val matrix = Matrix().apply { postRotate(rotationDeg.toFloat()) }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        bmp.recycle()
        val finalOut = ByteArrayOutputStream()
        rotated.compress(Bitmap.CompressFormat.JPEG, quality, finalOut)
        rotated.recycle()
        return finalOut.toByteArray()
    }

    private fun yuv420ToNv21(image: Image): ByteArray? {
        val planes = image.planes
        if (planes.size < 3) return null
        val w = image.width
        val h = image.height
        val nv21 = ByteArray(w * h * 3 / 2)

        val yBuf = planes[0].buffer
        val yRowStride = planes[0].rowStride
        var dstPos = 0
        for (row in 0 until h) {
            yBuf.position(row * yRowStride)
            yBuf.get(nv21, dstPos, w)
            dstPos += w
        }

        val uBuf = planes[1].buffer
        val vBuf = planes[2].buffer
        val uvRowStride = planes[1].rowStride
        val uvPixelStride = planes[1].pixelStride
        val halfH = h / 2
        val halfW = w / 2
        for (row in 0 until halfH) {
            for (col in 0 until halfW) {
                val idx = row * uvRowStride + col * uvPixelStride
                nv21[dstPos++] = vBuf.get(idx)
                nv21[dstPos++] = uBuf.get(idx)
            }
        }
        return nv21
    }

    companion object {
        private const val TAG = "MoremtaCamMic"
        const val AUDIO_SAMPLE_RATE = 16000
    }
}
