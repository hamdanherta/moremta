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
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.moremta.app.protocol.LocationUpdatePayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.security.MoremtaDeviceAdminReceiver
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

object DeviceTelemetryHelper {

    fun fetchOnlineStatus(ids: List<String>): Map<String, Boolean> {
        val cleanIds = ids.map { it.filter(Char::isDigit) }.filter { it.length == 9 }.distinct()
        if (cleanIds.isEmpty()) return emptyMap()
        return runCatching {
            val url = URL("${ProtocolConstants.RELAY_BASE_URL.trimEnd('/')}/status?ids=${cleanIds.joinToString(",")}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            if (conn.responseCode !in 200..299) return emptyMap()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val statusObj = json.optJSONObject("status") ?: return emptyMap()
            buildMap {
                for (id in cleanIds) {
                    put(id, statusObj.optBoolean(id, false))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun fetchIpLocationFallback(onResult: (LocationUpdatePayload?) -> Unit) {
        Thread {
            val payload = runCatching {
                val conn = (URL("https://ipwho.is/").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4_000
                    readTimeout = 4_000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                if (!json.optBoolean("success", false)) return@runCatching null
                val lat = json.optDouble("latitude", Double.NaN)
                val lng = json.optDouble("longitude", Double.NaN)
                if (lat.isNaN() || lng.isNaN()) return@runCatching null
                LocationUpdatePayload(
                    lat = lat,
                    lng = lng,
                    accuracyM = 2500f,
                    provider = "ip_network",
                    timestampMs = System.currentTimeMillis(),
                )
            }.getOrNull()
            onResult(payload)
        }.start()
    }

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

    @Volatile private var activeRingtone: Ringtone? = null

    fun ringDevice(context: Context) {
        val appCtx = context.applicationContext
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            runCatching {
                activeRingtone?.stop()
                val am = appCtx.getSystemService(AudioManager::class.java)
                val prevVol = am?.getStreamVolume(AudioManager.STREAM_ALARM) ?: -1
                val maxVol = am?.getStreamMaxVolume(AudioManager.STREAM_ALARM) ?: -1
                if (am != null && maxVol > 0) {
                    runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0) }
                }
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val ringtone = RingtoneManager.getRingtone(appCtx, uri)
                if (ringtone != null) {
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    activeRingtone = ringtone
                    ringtone.play()
                    mainHandler.postDelayed({
                        runCatching {
                            if (activeRingtone === ringtone) {
                                ringtone.stop()
                                activeRingtone = null
                            }
                            if (am != null && prevVol >= 0) {
                                am.setStreamVolume(AudioManager.STREAM_ALARM, prevVol, 0)
                            }
                        }
                    }, 6_000L)
                }
            }
        }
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
            fetchIpLocationFallback(onResult)
            return
        }
        val lm = context.getSystemService(LocationManager::class.java)
        if (lm == null) {
            fetchIpLocationFallback(onResult)
            return
        }

        val providers = buildList {
            // Prioritaskan GPS satelit terlebih dulu agar akurasi maksimal (meter), lalu Fused & Network
            if (lm.allProviders.contains(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.allProviders.contains(LocationManager.FUSED_PROVIDER)) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }

        val deliveredAny = AtomicBoolean(false)

        // Kirim lokasi terakhir terbaik dulu secara instan sambil meminta fix GPS terbaru!
        val bestLast: Location? = providers
            .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }

        if (bestLast != null) {
            deliveredAny.set(true)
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

        val mainHandler = Handler(Looper.getMainLooper())
        // Jika belum ada fix GPS dalam 3.5 detik (mis. di dalam ruangan / background), langsung kirim estimasi jaringan agar peta langsung tampil!
        val fallbackRunnable = Runnable {
            if (!deliveredAny.get()) {
                fetchIpLocationFallback { ipLoc ->
                    if (ipLoc != null && deliveredAny.compareAndSet(false, true)) {
                        onResult(ipLoc)
                    }
                }
            }
        }
        mainHandler.postDelayed(fallbackRunnable, 3_500L)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val chosenProvider = providers.firstOrNull { p -> runCatching { lm.isProviderEnabled(p) }.getOrDefault(false) }
                ?: providers.firstOrNull()
            if (chosenProvider != null) {
                val signal = CancellationSignal()
                mainHandler.postDelayed({ runCatching { signal.cancel() } }, 10_000L)
                runCatching {
                    lm.getCurrentLocation(chosenProvider, signal, context.mainExecutor) { loc ->
                        if (loc != null) {
                            deliveredAny.set(true)
                            mainHandler.removeCallbacks(fallbackRunnable)
                            onResult(
                                LocationUpdatePayload(
                                    lat = loc.latitude,
                                    lng = loc.longitude,
                                    accuracyM = loc.accuracy,
                                    provider = loc.provider ?: chosenProvider,
                                    timestampMs = loc.time,
                                ),
                            )
                        } else if (!deliveredAny.get()) {
                            fetchIpLocationFallback(onResult)
                        }
                    }
                }.onFailure {
                    if (!deliveredAny.get()) fetchIpLocationFallback(onResult)
                }
                return
            }
        }

        if (bestLast == null) {
            fetchIpLocationFallback(onResult)
        }
    }
}
