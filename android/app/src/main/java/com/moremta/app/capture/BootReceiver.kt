package com.moremta.app.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Menjalankan WakeActivity transparan (jika izin Overlay aktif) + JobScheduler + StandbyForegroundService
 * otomatis setelah HP dinyalakan ulang atau aplikasi selesai diperbarui.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val appCtx = context.applicationContext
            KeepAliveJobService.schedule(appCtx)
            if (Settings.canDrawOverlays(appCtx)) {
                val launched = runCatching {
                    appCtx.startActivity(
                        Intent(appCtx, WakeActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                            )
                        },
                    )
                }.isSuccess
                if (launched) return
            }
            StandbyForegroundService.ensureRunning(appCtx, includeMediaTypes = false)
            HostSessionManager.ensureStandbyListening(appCtx)
        }
    }
}
