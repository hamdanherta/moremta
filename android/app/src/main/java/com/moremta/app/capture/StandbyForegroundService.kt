package com.moremta.app.capture

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.moremta.app.MainActivity
import com.moremta.app.R

/**
 * Foreground Service (specialUse|camera|microphone) yang menjaga server WSS, penemuan LAN,
 * dan kesiapan Kamera+Mikrofon tetap aktif di latar belakang meskipun aplikasi disapu dari Recent Apps.
 */
class StandbyForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val notif = buildNotification()
        val includeMedia = intent?.getBooleanExtra(EXTRA_INCLUDE_MEDIA, false) == true
        startForegroundSafe(notif, includeMedia)
        HostSessionManager.ensureStandbyListening(this)
        return START_STICKY
    }

    private fun startForegroundSafe(notif: Notification, includeMedia: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            if (includeMedia) {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                }
            }
            val started = runCatching {
                startForeground(NOTIFICATION_ID, notif, fgsType)
            }.isSuccess
            if (!started && fgsType != ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) {
                runCatching {
                    startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                }
            }
        } else {
            runCatching { startForeground(NOTIFICATION_ID, notif) }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        scheduleImmediateRestart()
        HostSessionManager.ensureStandbyListening(applicationContext)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        scheduleImmediateRestart()
        super.onDestroy()
    }

    private fun scheduleImmediateRestart() {
        val restartIntent = Intent(applicationContext, StandbyForegroundService::class.java)
        val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                applicationContext,
                4779,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            PendingIntent.getService(
                applicationContext,
                4779,
                restartIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        runCatching {
            val am = getSystemService(AlarmManager::class.java)
            am?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 800L, pi)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Layanan Latar Belakang Moremta",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
                setSound(null, null)
            },
        )
    }

    private fun buildNotification(): Notification {
        val openPi = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_moremta)
            .setContentTitle("Moremta aktif di latar belakang")
            .setContentText("Siap pantau kamera, mikrofon & transfer file via ID 9 digit.")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "moremta_standby_bg"
        private const val NOTIFICATION_ID = 4779
        private const val EXTRA_INCLUDE_MEDIA = "include_media"

        fun ensureRunning(context: Context, includeMediaTypes: Boolean = false) {
            val intent = Intent(context, StandbyForegroundService::class.java).apply {
                putExtra(EXTRA_INCLUDE_MEDIA, includeMediaTypes)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
