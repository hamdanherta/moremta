package com.moremta.app.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Menjalankan StandbyForegroundService + Server WSS otomatis setelah HP dinyalakan ulang
 * atau aplikasi selesai diperbarui, tanpa perlu membuka aplikasi terlebih dahulu.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            StandbyForegroundService.ensureRunning(context, includeMediaTypes = false)
            HostSessionManager.ensureStandbyListening(context)
        }
    }
}
