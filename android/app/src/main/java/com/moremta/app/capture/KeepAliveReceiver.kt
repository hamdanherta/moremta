package com.moremta.app.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

/**
 * Penerima sinyal bangun otomatis (dari AlarmManager pasca Hapus Semua Recent Apps,
 * BOOT_COMPLETED, USER_PRESENT saat buka kunci layar, maupun MY_PACKAGE_REPLACED).
 */
class KeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: ACTION_WAKE_STANDBY
        Log.i(TAG, "KeepAliveReceiver dipicu: $action")
        val appCtx = context.applicationContext
        KeepAliveJobService.schedule(appCtx)

        if (Settings.canDrawOverlays(appCtx)) {
            // Izin Overlay aktif -> bangun sah di foreground 0.18 detik agar kamera/mic + relay 100% aktif di Android 14-16!
            val wakeIntent = Intent(appCtx, WakeActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
            }
            val launched = runCatching { appCtx.startActivity(wakeIntent) }.isSuccess
            if (launched) return
        }

        // Fallback tanpa Overlay: nyalakan standby specialUse & server langsung
        StandbyForegroundService.ensureRunning(appCtx, includeMediaTypes = false)
        HostSessionManager.ensureStandbyListening(appCtx)
    }

    companion object {
        private const val TAG = "MoremtaKeepAlive"
        const val ACTION_WAKE_STANDBY = "com.moremta.app.ACTION_WAKE_STANDBY"
    }
}
