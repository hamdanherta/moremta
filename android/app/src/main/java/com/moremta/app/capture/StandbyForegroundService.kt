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
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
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

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private val watchdogHandler = Handler(Looper.getMainLooper())
    private val watchdogRunnable = object : Runnable {
        override fun run() {
            HostSessionManager.verifyStandbyServerAlive(applicationContext)
            watchdogHandler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val notif = buildNotification()
        val includeMedia = intent?.getBooleanExtra(EXTRA_INCLUDE_MEDIA, false) == true
        startForegroundSafe(notif, includeMedia)
        acquireKeepAliveLocks()
        HostSessionManager.ensureStandbyListening(this)
        KeepAliveJobService.schedule(this)
        watchdogHandler.removeCallbacks(watchdogRunnable)
        watchdogHandler.postDelayed(watchdogRunnable, WATCHDOG_INTERVAL_MS)
        return START_STICKY
    }

    private fun acquireKeepAliveLocks() {
        runCatching {
            if (wakeLock == null || wakeLock?.isHeld != true) {
                val pm = getSystemService(PowerManager::class.java)
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "moremta:standby_wake")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        runCatching {
            if (wifiLock == null || wifiLock?.isHeld != true) {
                val wm = applicationContext.getSystemService(WifiManager::class.java)
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "moremta:standby_wifi")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
    }

    private fun releaseKeepAliveLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun startForegroundSafe(notif: Notification, includeMedia: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var fgsType = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            val hasLoc = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasLoc) {
                fgsType = fgsType or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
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
        watchdogHandler.removeCallbacks(watchdogRunnable)
        releaseKeepAliveLocks()
        scheduleImmediateRestart()
        super.onDestroy()
    }

    private fun scheduleImmediateRestart() {
        // Pakai PendingIntent.getBroadcast ke KeepAliveReceiver (SAH di background Android 14-16, tidak kena blokir getForegroundService!)
        val wakeBroadcast = Intent(applicationContext, KeepAliveReceiver::class.java).apply {
            action = KeepAliveReceiver.ACTION_WAKE_STANDBY
        }
        val pi = PendingIntent.getBroadcast(
            applicationContext,
            4779,
            wakeBroadcast,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            val am = getSystemService(AlarmManager::class.java)
            am?.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1500L, pi)
        }
        KeepAliveJobService.schedule(applicationContext)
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
        private const val WATCHDOG_INTERVAL_MS = 15_000L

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
