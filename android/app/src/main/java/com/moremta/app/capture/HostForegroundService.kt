package com.moremta.app.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.moremta.app.MainActivity
import com.moremta.app.R
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.server.PendingAuthPrompt
import com.moremta.app.server.PendingFileOfferPrompt
import com.moremta.app.transfer.TransferItemState
import com.moremta.app.util.NetworkUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

data class HostRuntimeUiState(
    val isStandbyOnline: Boolean = false,
    val isRunning: Boolean = false,
    val needsAutoScreenCapture: Boolean = false,
    val localIp: String = "",
    val port: Int = ProtocolConstants.DEFAULT_PORT,
    val certFingerprint: String = "",
    val connectedClientName: String? = null,
    val connectedClientIp: String? = null,
    val videoResolution: String = "-",
    val videoPreset: String = "balanced",
    val captureMode: String = "stopped",
    val framesSent: Long = 0L,
    val lastTapSummary: String = "-",
    val lastClipboardNotice: String? = null,
    val statusMessage: String = "Menyiapkan koneksi LAN...",
    val errorMessage: String? = null,
    val pendingAuth: PendingAuthPrompt? = null,
    val pendingFileOffer: PendingFileOfferPrompt? = null,
    val transfers: List<TransferItemState> = emptyList(),
)

object HostRuntimeState {
    private val _state = MutableStateFlow(
        HostRuntimeUiState(localIp = NetworkUtils.getPrimaryLocalIpv4()),
    )
    val state: StateFlow<HostRuntimeUiState> = _state.asStateFlow()

    fun refreshLocalIp() {
        _state.update { it.copy(localIp = NetworkUtils.getPrimaryLocalIpv4()) }
    }

    fun respondAuth(accept: Boolean) {
        val pending = _state.value.pendingAuth ?: return
        pending.decision.complete(accept)
        _state.update { it.copy(pendingAuth = null) }
    }

    fun respondFileOffer(accept: Boolean) {
        val pending = _state.value.pendingFileOffer ?: return
        pending.decision.complete(accept)
        _state.update { it.copy(pendingFileOffer = null) }
    }

    fun sendClipboardFromHost(context: Context): Boolean {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: return false
        if (text.isBlank()) return false
        HostSessionManager.sendClipboard(text)
        return true
    }

    fun sendFileFromHost(file: File, mimeType: String = "application/octet-stream") {
        HostSessionManager.sendFile(file, mimeType)
    }

    fun cancelTransfer(transferId: String) {
        HostSessionManager.cancelTransfer(transferId)
    }

    internal fun update(transform: (HostRuntimeUiState) -> HostRuntimeUiState) {
        _state.update(transform)
    }
}

/**
 * Foreground Service resmi Android 14+ (foregroundServiceType="mediaProjection").
 * Hanya bertugas memegang sesi MediaProjection dan menempelkannya ke HostSessionManager yang sudah aktif.
 */
class HostForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        HostSessionManager.onDisplayRotationChanged(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                HostSessionManager.detachMediaProjectionOnly()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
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

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    HostRuntimeState.respondAuth(false)
                    stopSelf()
                    return START_NOT_STICKY
                }

                try {
                    createNotificationChannel()
                    startForeground(
                        NOTIFICATION_ID,
                        buildNotification("Berbagi layar aktif (TLS / WSS)"),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
                    )
                    val pm = getSystemService(MediaProjectionManager::class.java)
                    val projection = pm?.getMediaProjection(resultCode, resultData)
                    if (projection == null) {
                        HostRuntimeState.respondAuth(false)
                        HostRuntimeState.update { it.copy(errorMessage = "Gagal memperoleh izin MediaProjection.") }
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return START_NOT_STICKY
                    }

                    HostSessionManager.attachMediaProjection(this, projection) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Gagal memulai MediaProjection ForegroundService", t)
                    HostRuntimeState.respondAuth(false)
                    HostRuntimeState.update {
                        it.copy(errorMessage = "Gagal berbagi layar: ${t.javaClass.simpleName}: ${t.message}")
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        HostSessionManager.detachMediaProjectionOnly()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Sesi Remote Moremta",
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun buildNotification(contentText: String): Notification {
        val openPi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            1,
            Intent(this, HostForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_moremta)
            .setContentTitle("Moremta Berbagi Layar")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "Hentikan", stopPi)
            .build()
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
