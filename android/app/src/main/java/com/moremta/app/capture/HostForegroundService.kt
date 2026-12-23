package com.moremta.app.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.moremta.app.MainActivity
import com.moremta.app.R
import com.moremta.app.input.MoremtaAccessibilityService
import com.moremta.app.protocol.HostStatePayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.server.HostServerCallbacks
import com.moremta.app.server.HostWebSocketServer
import com.moremta.app.util.NetworkUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

data class HostRuntimeUiState(
    val isRunning: Boolean = false,
    val localIp: String = "",
    val port: Int = ProtocolConstants.DEFAULT_PORT,
    val connectedClientName: String? = null,
    val connectedClientIp: String? = null,
    val videoResolution: String = "-",
    val framesSent: Long = 0L,
    val lastTapSummary: String = "-",
    val statusMessage: String = "Siap dijalankan",
    val errorMessage: String? = null,
)

object HostRuntimeState {
    private val _state = MutableStateFlow(
        HostRuntimeUiState(localIp = NetworkUtils.getPrimaryLocalIpv4()),
    )
    val state: StateFlow<HostRuntimeUiState> = _state.asStateFlow()

    fun refreshLocalIp() {
        _state.update { it.copy(localIp = NetworkUtils.getPrimaryLocalIpv4()) }
    }

    internal fun update(transform: (HostRuntimeUiState) -> HostRuntimeUiState) {
        _state.update(transform)
    }
}

class HostForegroundService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var encoder: ScreenCaptureEncoder? = null
    private var wsServer: HostWebSocketServer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val frameCounter = AtomicLong(0L)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.w(TAG, "MediaProjection dihentikan oleh sistem atau pengguna (mis. layar terkunci)")
            wsServer?.notifyHostState(
                HostStatePayload(
                    screenLocked = true,
                    captureActive = false,
                    captureMode = "stopped",
                    accessibilityActive = MoremtaAccessibilityService.isConnected.value,
                    reason = "MEDIA_PROJECTION_STOPPED",
                ),
            )
            HostRuntimeState.update {
                it.copy(
                    statusMessage = "Tangkap layar dihentikan oleh sistem/pengguna.",
                    errorMessage = "Sesi tangkap layar berhenti (layar terkunci atau izin dicabut).",
                )
            }
            stopHostAndSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopHostAndSelf()
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val port = intent.getIntExtra(EXTRA_PORT, ProtocolConstants.DEFAULT_PORT)

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    HostRuntimeState.update {
                        it.copy(
                            isRunning = false,
                            errorMessage = "Izin tangkap layar tidak diberikan.",
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                startHostSession(resultCode, resultData, port)
            }
        }
        return START_NOT_STICKY
    }

    private fun startHostSession(resultCode: Int, resultData: Intent, port: Int) {
        stopResourcesOnly()
        createNotificationChannel()
        val notification = buildNotification("Menunggu koneksi controller di port $port")

        // Wajib dipanggil SEBELUM getMediaProjection() di Android 14+
        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )

        val projectionManager = getSystemService(MediaProjectionManager::class.java)
        val projection = projectionManager?.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            HostRuntimeState.update {
                it.copy(
                    isRunning = false,
                    errorMessage = "Gagal memperoleh objek MediaProjection dari sistem.",
                )
            }
            stopHostAndSelf()
            return
        }

        // Android 14+ mewajibkan registerCallback SEBELUM createVirtualDisplay
        projection.registerCallback(projectionCallback, mainHandler)
        mediaProjection = projection

        val (screenW, screenH, densityDpi) = getDisplayMetricsInfo()
        frameCounter.set(0L)

        val server = HostWebSocketServer(
            port = port,
            callbacks = object : HostServerCallbacks {
                override fun getVideoConfig(): EncodedVideoConfig? = encoder?.videoConfig
                override fun getCachedConfigPacket(): ByteArray? = encoder?.getCachedConfigPacket()
                override fun isAccessibilityActive(): Boolean = MoremtaAccessibilityService.isConnected.value

                override fun onClientConnected(clientName: String, clientIp: String) {
                    HostRuntimeState.update {
                        it.copy(
                            connectedClientName = clientName,
                            connectedClientIp = clientIp,
                            statusMessage = "Terhubung dengan $clientName ($clientIp)",
                            errorMessage = null,
                        )
                    }
                    updateNotification("Terhubung: $clientName ($clientIp)")
                }

                override fun onClientDisconnected(reason: String) {
                    HostRuntimeState.update {
                        it.copy(
                            connectedClientName = null,
                            connectedClientIp = null,
                            statusMessage = "Menunggu koneksi controller...",
                        )
                    }
                    updateNotification("Menunggu koneksi controller di port $port")
                }

                override fun onRequestKeyFrame() {
                    encoder?.requestKeyFrame()
                }

                override fun onTapGesture(normX: Float, normY: Float, durationMs: Long): Boolean {
                    val service = MoremtaAccessibilityService.instance ?: return false
                    return service.performTap(normX, normY, durationMs) { ok, px, py ->
                        HostRuntimeState.update {
                            it.copy(
                                lastTapSummary = if (ok) {
                                    "Tap (${String.format("%.2f", normX)}, ${String.format("%.2f", normY)}) -> ${px.toInt()}x${py.toInt()}px"
                                } else {
                                    "Tap dibatalkan oleh sistem"
                                },
                            )
                        }
                    }
                }
            },
        )

        val captureEncoder = ScreenCaptureEncoder(
            mediaProjection = projection,
            rawScreenWidth = screenW,
            rawScreenHeight = screenH,
            densityDpi = densityDpi,
            onEncodedPacket = { packet ->
                val count = frameCounter.incrementAndGet()
                server.enqueueVideoPacket(packet)
                if (count == 1L || count % 30L == 0L) {
                    HostRuntimeState.update { it.copy(framesSent = count) }
                }
            },
            onEncoderError = { msg ->
                HostRuntimeState.update { it.copy(errorMessage = msg) }
            },
        )

        encoder = captureEncoder
        wsServer = server

        try {
            server.start()
            captureEncoder.start()
            val ip = NetworkUtils.getPrimaryLocalIpv4()
            HostRuntimeState.update {
                it.copy(
                    isRunning = true,
                    localIp = ip,
                    port = port,
                    connectedClientName = null,
                    connectedClientIp = null,
                    videoResolution = "${captureEncoder.videoConfig.width}x${captureEncoder.videoConfig.height}",
                    framesSent = 0L,
                    lastTapSummary = "-",
                    statusMessage = "Host aktif — masukkan $ip:$port di Windows",
                    errorMessage = null,
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal menjalankan HostForegroundService", e)
            HostRuntimeState.update {
                it.copy(
                    isRunning = false,
                    errorMessage = "Gagal menjalankan server: ${e.message ?: e.javaClass.simpleName}",
                )
            }
            stopHostAndSelf()
        }
    }

    private fun stopResourcesOnly() {
        runCatching { encoder?.stop() }
        encoder = null

        runCatching { wsServer?.stop() }
        wsServer = null

        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun stopHostAndSelf() {
        stopResourcesOnly()
        HostRuntimeState.update {
            it.copy(
                isRunning = false,
                connectedClientName = null,
                connectedClientIp = null,
                statusMessage = "Host dihentikan",
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopResourcesOnly()
        super.onDestroy()
    }

    private fun getDisplayMetricsInfo(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val densityDpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)
        if (wm == null) return Triple(1080, 1920, densityDpi)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            @Suppress("DEPRECATION")
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.getRealMetrics(metrics)
            Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi.coerceAtLeast(160))
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Sesi Remote Moremta",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Menampilkan status sesi berbagi layar Moremta dan tombol putuskan."
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, HostForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_moremta)
            .setContentTitle("Moremta Host Aktif")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Putuskan", stopPendingIntent)
            .build()
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    companion object {
        private const val TAG = "MoremtaHostService"
        private const val CHANNEL_ID = "moremta_host_session"
        private const val NOTIFICATION_ID = 4780

        const val ACTION_START = "com.moremta.app.action.START_HOST"
        const val ACTION_STOP = "com.moremta.app.action.STOP_HOST"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_PORT = "extra_port"

        fun createStartIntent(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            port: Int = ProtocolConstants.DEFAULT_PORT,
        ): Intent {
            return Intent(context, HostForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                putExtra(EXTRA_PORT, port)
            }
        }

        fun createStopIntent(context: Context): Intent {
            return Intent(context, HostForegroundService::class.java).apply {
                action = ACTION_STOP
            }
        }
    }
}
