package com.moremta.app.capture

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import com.moremta.app.protocol.BinaryFrameCodec
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class EncodedVideoConfig(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateBps: Int,
)

/**
 * Menangkap layar lewat MediaProjection + VirtualDisplay dan mengodekannya ke H.264 Annex B.
 * SPS/PPS disimpan dan selalu ditempel di depan setiap IDR keyframe agar WebCodecs/MediaCodec
 * dapat langsung melakukan decode setelah koneksi baru atau pemulihan.
 */
class ScreenCaptureEncoder(
    private val mediaProjection: MediaProjection,
    rawScreenWidth: Int,
    rawScreenHeight: Int,
    private val densityDpi: Int,
    private val targetFps: Int = 30,
    private val bitrateBps: Int = 2_500_000,
    private val onEncodedPacket: (ByteArray) -> Unit,
    private val onEncoderError: (String) -> Unit,
) {
    val videoConfig: EncodedVideoConfig = computeAlignedVideoConfig(
        rawWidth = rawScreenWidth,
        rawHeight = rawScreenHeight,
        fps = targetFps,
        bitrateBps = bitrateBps,
    )

    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var mediaCodec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null

    private val isStarted = AtomicBoolean(false)
    private val frameSeq = AtomicInteger(0)

    @Volatile
    private var cachedSpsPps: ByteArray? = null

    fun start() {
        if (!isStarted.compareAndSet(false, true)) return

        val thread = HandlerThread("MoremtaVideoEncoder").apply { start() }
        handlerThread = thread
        val codecHandler = Handler(thread.looper)
        handler = codecHandler

        try {
            val codec = createAndConfigureCodec()
            mediaCodec = codec

            codec.setCallback(
                object : MediaCodec.Callback() {
                    override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {
                        // Tidak dipakai pada mode COLOR_FormatSurface
                    }

                    override fun onOutputBufferAvailable(
                        codec: MediaCodec,
                        index: Int,
                        info: MediaCodec.BufferInfo,
                    ) {
                        try {
                            val outputBuffer = codec.getOutputBuffer(index)
                            if (outputBuffer != null && info.size > 0) {
                                outputBuffer.position(info.offset)
                                outputBuffer.limit(info.offset + info.size)
                                val raw = ByteArray(info.size)
                                outputBuffer.get(raw)
                                handleEncodedOutput(raw, info)
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Gagal membaca output encoder", e)
                        } finally {
                            runCatching { codec.releaseOutputBuffer(index, false) }
                        }
                    }

                    override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                        Log.e(TAG, "MediaCodec error: ${e.diagnosticInfo}", e)
                        onEncoderError("Encoder video error: ${e.message ?: "unknown"}")
                    }

                    override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                        Log.i(TAG, "MediaCodec output format berubah: $format")
                        extractCsdFromFormat(format)
                    }
                },
                codecHandler,
            )

            val surface = codec.createInputSurface()
            inputSurface = surface

            virtualDisplay = mediaProjection.createVirtualDisplay(
                "MoremtaDisplay",
                videoConfig.width,
                videoConfig.height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                surface,
                null,
                codecHandler,
            )

            codec.start()
            Log.i(
                TAG,
                "Encoder dimulai: ${videoConfig.width}x${videoConfig.height} @ ${videoConfig.fps}fps (${videoConfig.bitrateBps}bps)",
            )
        } catch (e: Exception) {
            Log.e(TAG, "Gagal memulai ScreenCaptureEncoder", e)
            stop()
            onEncoderError("Gagal memulai encoder H.264: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun requestKeyFrame() {
        val codec = mediaCodec ?: return
        if (!isStarted.get()) return
        runCatching {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            codec.setParameters(params)
        }.onFailure {
            Log.w(TAG, "Gagal meminta keyframe: ${it.message}")
        }
    }

    fun getCachedConfigPacket(): ByteArray? {
        val config = cachedSpsPps ?: return null
        return BinaryFrameCodec.encodeVideoFrame(
            flags = BinaryFrameCodec.FLAG_CODEC_CONFIG,
            seq = frameSeq.getAndIncrement(),
            ptsUs = 0L,
            payload = config,
        )
    }

    fun stop() {
        if (!isStarted.compareAndSet(true, false)) return
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        runCatching { mediaCodec?.stop() }
        runCatching { mediaCodec?.release() }
        mediaCodec = null

        runCatching { inputSurface?.release() }
        inputSurface = null

        runCatching { handlerThread?.quitSafely() }
        handlerThread = null
        handler = null
        cachedSpsPps = null
        Log.i(TAG, "ScreenCaptureEncoder dihentikan")
    }

    private fun createAndConfigureCodec(): MediaCodec {
        val formatBaseline = buildMediaFormat(includeBaselineProfile = true)
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        return try {
            codec.configure(formatBaseline, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec
        } catch (e: Exception) {
            Log.w(TAG, "Configure dengan Baseline profile ditolak (${e.message}), mencoba format standar")
            codec.reset()
            val fallbackFormat = buildMediaFormat(includeBaselineProfile = false)
            codec.configure(fallbackFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec
        }
    }

    private fun buildMediaFormat(includeBaselineProfile: Boolean): MediaFormat {
        return MediaFormat.createVideoFormat(
            MediaFormat.MIMETYPE_VIDEO_AVC,
            videoConfig.width,
            videoConfig.height,
        ).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, videoConfig.bitrateBps)
            setInteger(MediaFormat.KEY_FRAME_RATE, videoConfig.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            }
            if (includeBaselineProfile) {
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
                setInteger(MediaFormat.KEY_LEVEL, MediaCodecInfo.CodecProfileLevel.AVCLevel31)
            }
        }
    }

    private fun extractCsdFromFormat(format: MediaFormat) {
        val csd0 = format.getByteBuffer("csd-0")
        val csd1 = format.getByteBuffer("csd-1")
        if (csd0 != null) {
            val sps = ByteArray(csd0.remaining()).also {
                val dup = csd0.duplicate()
                dup.get(it)
            }
            val pps = if (csd1 != null) {
                ByteArray(csd1.remaining()).also {
                    val dup = csd1.duplicate()
                    dup.get(it)
                }
            } else {
                ByteArray(0)
            }
            if (sps.isNotEmpty()) {
                cachedSpsPps = sps + pps
            }
        }
    }

    private fun handleEncodedOutput(raw: ByteArray, info: MediaCodec.BufferInfo) {
        val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
        val isKeyFrame = (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

        if (isConfig) {
            cachedSpsPps = raw.copyOf()
            val packet = BinaryFrameCodec.encodeVideoFrame(
                flags = BinaryFrameCodec.FLAG_CODEC_CONFIG,
                seq = frameSeq.getAndIncrement(),
                ptsUs = info.presentationTimeUs,
                payload = raw,
            )
            onEncodedPacket(packet)
            return
        }

        val payload = if (isKeyFrame && !containsSpsNal(raw)) {
            val spsPps = cachedSpsPps
            if (spsPps != null) spsPps + raw else raw
        } else {
            raw
        }

        val flags = if (isKeyFrame) BinaryFrameCodec.FLAG_KEYFRAME else 0
        val packet = BinaryFrameCodec.encodeVideoFrame(
            flags = flags,
            seq = frameSeq.getAndIncrement(),
            ptsUs = info.presentationTimeUs,
            payload = payload,
        )
        onEncodedPacket(packet)
    }

    companion object {
        private const val TAG = "MoremtaEncoder"
        private const val MAX_SHORT_SIDE = 720

        fun computeAlignedVideoConfig(
            rawWidth: Int,
            rawHeight: Int,
            fps: Int,
            bitrateBps: Int,
        ): EncodedVideoConfig {
            val safeW = rawWidth.coerceAtLeast(320)
            val safeH = rawHeight.coerceAtLeast(320)
            val shortSide = minOf(safeW, safeH)
            val scale = if (shortSide > MAX_SHORT_SIDE) {
                MAX_SHORT_SIDE.toFloat() / shortSide.toFloat()
            } else {
                1f
            }
            val alignedW = alignTo16((safeW * scale).toInt())
            val alignedH = alignTo16((safeH * scale).toInt())
            return EncodedVideoConfig(
                width = alignedW,
                height = alignedH,
                fps = fps,
                bitrateBps = bitrateBps,
            )
        }

        private fun alignTo16(value: Int): Int {
            val rounded = ((value + 8) / 16) * 16
            return rounded.coerceAtLeast(320)
        }

        internal fun containsSpsNal(data: ByteArray): Boolean {
            var i = 0
            while (i + 4 < data.size) {
                val is4Byte = data[i] == 0.toByte() &&
                    data[i + 1] == 0.toByte() &&
                    data[i + 2] == 0.toByte() &&
                    data[i + 3] == 1.toByte()
                if (is4Byte) {
                    val nalType = data[i + 4].toInt() and 0x1F
                    if (nalType == 7) return true
                    i += 4
                    continue
                }
                val is3Byte = data[i] == 0.toByte() &&
                    data[i + 1] == 0.toByte() &&
                    data[i + 2] == 1.toByte()
                if (is3Byte && i + 3 < data.size) {
                    val nalType = data[i + 3].toInt() and 0x1F
                    if (nalType == 7) return true
                    i += 3
                    continue
                }
                i++
            }
            return false
        }
    }
}
