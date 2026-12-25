package com.moremta.app.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.moremta.app.MainActivity
import com.moremta.app.R

/**
 * Sesuai docs/RISKS.md R3: pasca restart Android tidak mengizinkan MediaProjection otomatis.
 * BootReceiver hanya menampilkan notifikasi jujur agar pengguna mengetuk untuk menyalakan ulang Host.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        // Langsung jalankan StandbyForegroundService pasca restart agar HP langsung terdeteksi tanpa buka app
        StandbyForegroundService.ensureRunning(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channelId = "moremta_boot_reminder"
        nm.createNotificationChannel(
            NotificationChannel(channelId, "Pengingat Host Moremta", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val openPi = PendingIntent.getActivity(
            context,
            20,
            Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_moremta)
            .setContentTitle("Moremta siap dijalankan ulang")
            .setContentText("Ketuk untuk mengizinkan tangkap layar setelah HP dinyalakan ulang.")
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .build()
        nm.notify(4789, notif)
    }
}
