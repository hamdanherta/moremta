package com.moremta.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.moremta.app.protocol.LocationUpdatePayload
import com.moremta.app.security.MoremtaDeviceAdminReceiver

object DeviceTelemetryHelper {

    fun getBatteryStatus(context: Context): Pair<Int, Boolean> {
        return runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else {
                val bm = context.getSystemService(BatteryManager::class.java)
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: -1
            }
            pct to charging
        }.getOrDefault(-1 to false)
    }

    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        return dpm.isAdminActive(MoremtaDeviceAdminReceiver.componentName(context))
    }

    fun lockDeviceNow(context: Context): Boolean {
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        if (!dpm.isAdminActive(MoremtaDeviceAdminReceiver.componentName(context))) return false
        return runCatching {
            dpm.lockNow()
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun fetchAccurateLocation(context: Context, onResult: (LocationUpdatePayload?) -> Unit) {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            onResult(null)
            return
        }
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm == null) {
            onResult(null)
            return
        }

        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.allProviders.contains(LocationManager.FUSED_PROVIDER)) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (lm.allProviders.contains(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }

        // Kirim lokasi terakhir terbaik dulu secara instan sambil meminta fix GPS terbaru!
        val bestLast: Location? = providers
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }

        if (bestLast != null) {
            onResult(
                LocationUpdatePayload(
                    lat = bestLast.latitude,
                    lng = bestLast.longitude,
                    accuracyM = bestLast.accuracy,
                    provider = bestLast.provider ?: "last_known",
                    timestampMs = bestLast.time,
                ),
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val chosenProvider = providers.firstOrNull { p -> runCatching { lm.isProviderEnabled(p) }.getOrDefault(false) }
                ?: providers.firstOrNull()
            if (chosenProvider != null) {
                val signal = CancellationSignal()
                Handler(Looper.getMainLooper()).postDelayed({ runCatching { signal.cancel() } }, 10_000L)
                runCatching {
                    lm.getCurrentLocation(chosenProvider, signal, context.mainExecutor) { loc ->
                        if (loc != null) {
                            onResult(
                                LocationUpdatePayload(
                                    lat = loc.latitude,
                                    lng = loc.longitude,
                                    accuracyM = loc.accuracy,
                                    provider = loc.provider ?: chosenProvider,
                                    timestampMs = loc.time,
                                ),
                            )
                        } else if (bestLast == null) {
                            onResult(null)
                        }
                    }
                }.onFailure {
                    if (bestLast == null) onResult(null)
                }
                return
            }
        }

        if (bestLast == null) {
            onResult(null)
        }
    }
}
