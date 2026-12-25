package com.moremta.app.capture

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.moremta.app.MainActivity
import com.moremta.app.R

/**
 * Foreground Service ringan (specialUse) yang menjaga server WSS, penemuan LAN,
 * dan proses Layanan Aksesibilitas tetap aktif di latar belakang meskipun aplikasi ditutup.
 */
class StandbyForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val notif = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        }
        HostSessionManager.ensureStandbyListening(this)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Jika pengguna menghapus Moremta dari Recent Apps, jadwalkan restart otomatis dalam 1 detik agar port 47800 tetap hidup!
        val restartIntent = Intent(applicationContext, StandbyForegroundService::class.java)
        val pi = PendingIntent.getService(
            applicationContext,
            4779,
            restartIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            val am = getSystemService(AlarmManager::class.java)
            am?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1000L, pi)
        }
        HostSessionManager.ensureStandbyListening(applicationContext)
        super.onTaskRemoved(rootIntent)
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Layanan Latar Belakang Moremta",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                setShowBadge(false)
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
            .setContentText("Siap menerima koneksi remote via ID 9 digit.")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openPi)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "moremta_standby_bg"
        private const val NOTIFICATION_ID = 4779

        fun ensureRunning(context: Context) {
            val intent = Intent(context, StandbyForegroundService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
