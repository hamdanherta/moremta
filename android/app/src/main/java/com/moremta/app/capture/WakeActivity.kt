package com.moremta.app.capture

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Activity transparan 0,15 detik (excludeFromRecents=true) yang memanfaatkan izin Overlay (SYSTEM_ALERT_WINDOW)
 * untuk membangunkan StandbyForegroundService (specialUse|camera|microphone) & Cloudflare Relay
 * secara sah menurut aturan Android 14-16 setelah tombol "Hapus Semua" Recent Apps atau pasca Restart HP.
 */
class WakeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StandbyForegroundService.ensureRunning(this, includeMediaTypes = true)
        HostSessionManager.ensureStandbyListening(this)
        KeepAliveJobService.schedule(this)
        Handler(Looper.getMainLooper()).postDelayed({
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }, 180L)
    }
}
