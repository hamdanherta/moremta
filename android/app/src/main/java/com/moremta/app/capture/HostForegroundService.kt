package com.moremta.app.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.moremta.app.MainActivity
import com.moremta.app.R
import com.moremta.app.data.ConnectionHistoryEntry
import com.moremta.app.data.MoremtaStore
import com.moremta.app.discovery.HostAdvertisementInfo
import com.moremta.app.discovery.LanDiscoveryManager
import com.moremta.app.input.MoremtaAccessibilityService
import com.moremta.app.protocol.BinaryFrameCodec
import com.moremta.app.protocol.HostStatePayload
import com.moremta.app.protocol.InputGesturePayload
import com.moremta.app.protocol.InputKeyPayload
import com.moremta.app.protocol.InputTouchPayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.security.SecurePasswordStore
import com.moremta.app.security.TlsCertificateManager
import com.moremta.app.server.HostServerCallbacks
import com.moremta.app.server.HostWebSocketServer
import com.moremta.app.server.PendingAuthPrompt
import com.moremta.app.server.PendingFileOfferPrompt
import com.moremta.app.transfer.FileTransferManager
import com.moremta.app.transfer.TransferItemState
import com.moremta.app.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class HostRuntimeUiState(
    val isRunning: Boolean = false,
    val localIp: String = "",
    val port: Int = ProtocolConstants.DEFAULT_PORT,
    val certFingerprint: String = "",
    val connectedClientName: String? = null,
    val connectedClientIp: String? = null,
    val videoResolution: String = "-",
    val videoPreset: String = "balanced",
    val captureMode: String = "stopped",
    val framesSent: Long = 0L,
    val lastTapSummary: String = "-",
    val lastClipboardNotice: String? = null,
    val statusMessage: String = "Siap dijalankan",
    val errorMessage: String? = null,
    val pendingAuth: PendingAuthPrompt? = null,
    val pendingFileOffer: PendingFileOfferPrompt? = null,
    val transfers: List<TransferItemState> = emptyList(),
)

object HostRuntimeState {
    private val _state = MutableStateFlow(
        HostRuntimeUiState(localIp = NetworkUtils.getPrimaryLocalIpv4()),
    )
    val state: StateFlow<HostRuntimeUiState> = _state.asStateFlow()

    @Volatile
    internal var activeService: HostForegroundService? = null

    fun refreshLocalIp() {
        _state.update { it.copy(localIp = NetworkUtils.getPrimaryLocalIpv4()) }
    }

    fun respondAuth(accept: Boolean) {
        val pending = _state.value.pendingAuth ?: return
        pending.decision.complete(accept)
        _state.update { it.copy(pendingAuth = null) }
    }

    fun respondFileOffer(accept: Boolean) {
        val pending = _state.value.pendingFileOffer ?: return
        pending.decision.complete(accept)
        _state.update { it.copy(pendingFileOffer = null) }
    }

    fun sendClipboardFromHost(context: Context): Boolean {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() ?: return false
        if (text.isBlank()) return false
        activeService?.sendClipboard(text)
        return true
    }

    fun sendFileFromHost(file: File, mimeType: String = "application/octet-stream") {
        activeService?.sendFile(file, mimeType)
    }

    fun cancelTransfer(transferId: String) {
        activeService?.cancelTransfer(transferId)
    }

    internal fun update(transform: (HostRuntimeUiState) -> HostRuntimeUiState) {
        _state.update(transform)
    }
}

class HostForegroundService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var encoder: ScreenCaptureEncoder? = null
    private var wsServer: HostWebSocketServer? = null
    private var discoveryManager: LanDiscoveryManager? = null
    private var fileTransferManager: FileTransferManager? = null
    private lateinit var store: MoremtaStore
    private lateinit var passwordStore: SecurePasswordStore

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val frameCounter = AtomicLong(0L)
    private val emergencySeq = AtomicInteger(0)
    private var emergencyJob: Job? = null
    private var currentPreset: String = "balanced"
    private var currentRotation: Int = 0
    private var sessionConnectedAtMs: Long = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Log.w(TAG, "MediaProjection dihentikan oleh sistem atau pengguna")
            runCatching { encoder?.stop() }
            encoder = null
            mediaProjection = null

            val allowEmergency = store.state.value.settings.enableEmergencyScreenshot &&
                MoremtaAccessibilityService.isConnected.value

            if (allowEmergency && wsServer?.isBusy == true) {
                startEmergencyScreenshotLoop()
                wsServer?.notifyHostState(
                    HostStatePayload(
                        screenLocked = true,
                        captureActive = true,
                        captureMode = "emergency_screenshot",
                        accessibilityActive = true,
                        viewOnly = store.state.value.settings.viewOnlyDefault,
                        reason = "MEDIA_PROJECTION_STOPPED_USING_EMERGENCY",
                    ),
                )
                HostRuntimeState.update {
                    it.copy(
                        captureMode = "emergency_screenshot",
                        statusMessage = "MediaProjection berhenti — memakai mode screenshot darurat (~1 FPS).",
                    )
                }
            } else {
                wsServer?.notifyHostState(
                    HostStatePayload(
                        screenLocked = true,
                        captureActive = false,
                        captureMode = "stopped",
                        accessibilityActive = MoremtaAccessibilityService.isConnected.value,
                        viewOnly = store.state.value.settings.viewOnlyDefault,
                        reason = "MEDIA_PROJECTION_STOPPED",
                    ),
                )
                HostRuntimeState.update {
                    it.copy(
                        captureMode = "stopped",
                        statusMessage = "Tangkap layar dihentikan oleh sistem/pengguna.",
                        errorMessage = "Sesi tangkap layar berhenti (layar terkunci atau izin dicabut).",
                    )
                }
                stopHostAndSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = MoremtaStore(filesDir)
        passwordStore = SecurePasswordStore(filesDir)
        HostRuntimeState.activeService = this
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val newRot = getDisplayRotationDegrees()
        if (newRot != currentRotation && mediaProjection != null && encoder != null) {
            currentRotation = newRot
            restartEncoder(currentPreset, null)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopHostAndSelf()
                return START_NOT_STICKY
            }

            ACTION_AUTH_ACCEPT -> {
                HostRuntimeState.respondAuth(true)
                return START_NOT_STICKY
            }

            ACTION_AUTH_REJECT -> {
                HostRuntimeState.respondAuth(false)
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val port = intent.getIntExtra(EXTRA_PORT, store.state.value.settings.tcpPort)

                if (resultCode != Activity.RESULT_OK || resultData == null) {
                    HostRuntimeState.update {
                        it.copy(
                            isRunning = false,
                            errorMessage = "Izin tangkap layar tidak diberikan.",
                        )
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }

                startHostSession(resultCode, resultData, port)
            }
        }
        return START_NOT_STICKY
    }

    fun sendClipboard(text: String) {
        wsServer?.sendClipboardToController(text)
        HostRuntimeState.update { it.copy(lastClipboardNotice = "Clipboard dikirim ke controller (${text.length} karakter)") }
    }

    fun sendFile(file: File, mimeType: String) {
        wsServer?.sendFileToController(file, mimeType)
    }

    fun cancelTransfer(transferId: String) {
        wsServer?.cancelActiveTransfer(transferId)
    }

    private fun startHostSession(resultCode: Int, resultData: Intent, port: Int) {
        stopResourcesOnly()
        createNotificationChannels()
        val notification = buildNotification("Menunggu koneksi controller (WSS) di port $port")

        startForeground(
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )

        val projectionManager = getSystemService(MediaProjectionManager::class.java)
        val projection = projectionManager?.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            HostRuntimeState.update {
                it.copy(
                    isRunning = false,
                    errorMessage = "Gagal memperoleh objek MediaProjection dari sistem.",
                )
            }
            stopHostAndSelf()
            return
        }

        projection.registerCallback(projectionCallback, mainHandler)
        mediaProjection = projection

        val settings = store.state.value.settings
        currentPreset = settings.videoPreset
        currentRotation = getDisplayRotationDegrees()
        frameCounter.set(0L)

        val tlsIdentity = TlsCertificateManager.getOrCreateIdentity(filesDir, settings.deviceName)
        val downloadsBase = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(filesDir, "downloads")
        val downloadDir = File(downloadsBase, settings.downloadSubfolder.ifBlank { "Moremta" })
        val transferMgr = FileTransferManager(downloadDir)
        fileTransferManager = transferMgr

        serviceScope.launch {
            transferMgr.transfers.collect { list ->
                HostRuntimeState.update { it.copy(transfers = list) }
            }
        }

        val server = HostWebSocketServer(
            port = port,
            tlsIdentity = tlsIdentity,
            store = store,
            passwordStore = passwordStore,
            fileTransferManager = transferMgr,
            callbacks = object : HostServerCallbacks {
                override fun getVideoConfig(): EncodedVideoConfig? = encoder?.videoConfig
                override fun getCachedConfigPacket(): ByteArray? = encoder?.getCachedConfigPacket()
                override fun isAccessibilityActive(): Boolean = MoremtaAccessibilityService.isConnected.value
                override fun isCaptureActive(): Boolean = encoder != null || emergencyJob?.isActive == true
                override fun getCaptureMode(): String = when {
                    encoder != null -> "mediaprojection"
                    emergencyJob?.isActive == true -> "emergency_screenshot"
                    else -> "stopped"
                }

                override fun onPendingAuthRequest(prompt: PendingAuthPrompt) {
                    HostRuntimeState.update { it.copy(pendingAuth = prompt) }
                    showAuthRequestNotification(prompt)
                }

                override fun onAuthPromptDismissed() {
                    HostRuntimeState.update { it.copy(pendingAuth = null) }
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.cancel(AUTH_NOTIFICATION_ID)
                }

                override fun onPendingFileOffer(prompt: PendingFileOfferPrompt) {
                    HostRuntimeState.update { it.copy(pendingFileOffer = prompt) }
                }

                override fun onClientConnected(clientName: String, clientIp: String, clientId: String) {
                    sessionConnectedAtMs = System.currentTimeMillis()
                    encoder?.setPaused(false)
                    discoveryManager?.updateAdvertisement(
                        HostAdvertisementInfo(
                            id = store.state.value.deviceId9,
                            name = store.state.value.settings.deviceName,
                            port = port,
                            fpHint = tlsIdentity.fingerprintSha256Hex,
                            busy = true,
                            ipConnectEnabled = store.state.value.settings.allowIpConnect,
                        ),
                    )
                    HostRuntimeState.update {
                        it.copy(
                            connectedClientName = clientName,
                            connectedClientIp = clientIp,
                            statusMessage = "Terhubung aman (WSS) dengan $clientName ($clientIp)",
                            errorMessage = null,
                        )
                    }
                    updateNotification("Terhubung: $clientName ($clientIp)")
                }

                override fun onClientDisconnected(reason: String) {
                    val durSec = if (sessionConnectedAtMs > 0L) (System.currentTimeMillis() - sessionConnectedAtMs) / 1000L else 0L
                    val prevName = HostRuntimeState.state.value.connectedClientName
                    val prevIp = HostRuntimeState.state.value.connectedClientIp
                    if (prevName != null && prevIp != null) {
                        store.addHistory(
                            ConnectionHistoryEntry(
                                remoteName = prevName,
                                remoteId = "",
                                remoteIp = prevIp,
                                port = port,
                                direction = "incoming",
                                durationSeconds = durSec,
                                status = reason,
                            ),
                        )
                    }
                    sessionConnectedAtMs = 0L
                    // Pause encoder saat standby agar hemat baterai (R1)
                    encoder?.setPaused(true)
                    discoveryManager?.updateAdvertisement(
                        HostAdvertisementInfo(
                            id = store.state.value.deviceId9,
                            name = store.state.value.settings.deviceName,
                            port = port,
                            fpHint = tlsIdentity.fingerprintSha256Hex,
                            busy = false,
                            ipConnectEnabled = store.state.value.settings.allowIpConnect,
                        ),
                    )
                    HostRuntimeState.update {
                        it.copy(
                            connectedClientName = null,
                            connectedClientIp = null,
                            statusMessage = "Standby — menunggu koneksi controller...",
                        )
                    }
                    updateNotification("Menunggu koneksi controller di port $port")
                }

                override fun onRequestKeyFrame() {
                    encoder?.requestKeyFrame()
                }

                override fun onVideoPresetChanged(preset: String, targetFps: Int?) {
                    currentPreset = preset
                    restartEncoder(preset, targetFps)
                }

                override fun onVideoPauseChanged(paused: Boolean) {
                    encoder?.setPaused(paused)
                }

                override fun onGestureInput(gesture: InputGesturePayload): Boolean {
                    val service = MoremtaAccessibilityService.instance ?: return false
                    return service.performGesture(gesture) { ok, summary ->
                        HostRuntimeState.update {
                            it.copy(lastTapSummary = if (ok) summary else "Gesture dibatalkan")
                        }
                    }
                }

                override fun onTouchInput(touch: InputTouchPayload): Boolean {
                    val service = MoremtaAccessibilityService.instance ?: return false
                    return service.performTouch(touch) { ok, summary ->
                        HostRuntimeState.update {
                            it.copy(lastTapSummary = if (ok) summary else "Sentuhan dibatalkan")
                        }
                    }
                }

                override fun onKeyInput(key: InputKeyPayload): Boolean {
                    val service = MoremtaAccessibilityService.instance ?: return false
                    return service.performKey(key)
                }

                override fun onClipboardReceived(text: String) {
                    mainHandler.post {
                        val cm = getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("Moremta", text))
                        HostRuntimeState.update {
                            it.copy(lastClipboardNotice = "Clipboard diterima dari controller (${text.length} karakter)")
                        }
                    }
                }
            },
        )

        wsServer = server

        val discovery = LanDiscoveryManager(this, settings.udpDiscoveryPort)
        discoveryManager = discovery

        try {
            server.start()
            startEncoderWithPreset(projection, currentPreset, null)
            // Mulai dalam mode paused hingga controller terhubung
            encoder?.setPaused(true)

            discovery.startAdvertising(
                info = HostAdvertisementInfo(
                    id = store.state.value.deviceId9,
                    name = settings.deviceName,
                    port = port,
                    fpHint = tlsIdentity.fingerprintSha256Hex,
                    busy = false,
                    ipConnectEnabled = settings.allowIpConnect,
                ),
                enableMdns = settings.enableMdns,
                enableUdp = settings.enableUdpFallback,
            )

            val ip = NetworkUtils.getPrimaryLocalIpv4()
            HostRuntimeState.update {
                it.copy(
                    isRunning = true,
                    localIp = ip,
                    port = port,
                    certFingerprint = tlsIdentity.fingerprintSha256Hex,
                    connectedClientName = null,
                    connectedClientIp = null,
                    videoResolution = encoder?.videoConfig?.let { c -> "${c.width}x${c.height}" } ?: "-",
                    videoPreset = currentPreset,
                    captureMode = "mediaprojection",
                    framesSent = 0L,
                    lastTapSummary = "-",
                    statusMessage = "Host WSS aktif — ID ${store.state.value.deviceId9} ($ip:$port)",
                    errorMessage = null,
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gagal menjalankan HostForegroundService", e)
            HostRuntimeState.update {
                it.copy(
                    isRunning = false,
                    errorMessage = "Gagal menjalankan server: ${e.message ?: e.javaClass.simpleName}",
                )
            }
            stopHostAndSelf()
        }
    }

    private fun startEncoderWithPreset(projection: MediaProjection, preset: String, targetFps: Int?) {
        val (screenW, screenH, densityDpi) = getDisplayMetricsInfo()
        val captureEncoder = ScreenCaptureEncoder(
            mediaProjection = projection,
            rawScreenWidth = screenW,
            rawScreenHeight = screenH,
            densityDpi = densityDpi,
            rotation = currentRotation,
            presetName = preset,
            overrideFps = targetFps,
            onEncodedPacket = { packet ->
                val count = frameCounter.incrementAndGet()
                wsServer?.enqueueVideoPacket(packet)
                if (count == 1L || count % 30L == 0L) {
                    HostRuntimeState.update { it.copy(framesSent = count) }
                }
            },
            onEncoderError = { msg ->
                HostRuntimeState.update { it.copy(errorMessage = msg) }
            },
        )
        encoder = captureEncoder
        captureEncoder.start()
    }

    private fun restartEncoder(preset: String, targetFps: Int?) {
        val proj = mediaProjection ?: return
        runCatching { encoder?.stop() }
        encoder = null
        startEncoderWithPreset(proj, preset, targetFps)
        encoder?.videoConfig?.let { cfg ->
            wsServer?.notifyVideoConfig(cfg)
            HostRuntimeState.update {
                it.copy(
                    videoResolution = "${cfg.width}x${cfg.height}",
                    videoPreset = cfg.preset,
                )
            }
        }
    }

    private fun startEmergencyScreenshotLoop() {
        emergencyJob?.cancel()
        emergencyJob = serviceScope.launch {
            while (isActive && wsServer?.isBusy == true) {
                val a11y = MoremtaAccessibilityService.instance
                if (a11y == null) break
                a11y.captureEmergencyScreenshotJpeg { jpeg ->
                    if (jpeg != null) {
                        val pkt = BinaryFrameCodec.encodeVideoFrame(
                            flags = BinaryFrameCodec.FLAG_EMERGENCY_JPEG or BinaryFrameCodec.FLAG_KEYFRAME,
                            seq = emergencySeq.getAndIncrement(),
                            ptsUs = System.nanoTime() / 1000L,
                            payload = jpeg,
                        )
                        wsServer?.enqueueVideoPacket(pkt)
                    }
                }
                delay(1100L) // Rate-limit resmi Android takeScreenshot ~1 frame/detik
            }
        }
    }

    private fun stopResourcesOnly() {
        emergencyJob?.cancel()
        emergencyJob = null

        runCatching { discoveryManager?.destroy() }
        discoveryManager = null

        runCatching { encoder?.stop() }
        encoder = null

        runCatching { wsServer?.stop() }
        wsServer = null

        runCatching { mediaProjection?.unregisterCallback(projectionCallback) }
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun stopHostAndSelf() {
        stopResourcesOnly()
        HostRuntimeState.update {
            it.copy(
                isRunning = false,
                connectedClientName = null,
                connectedClientIp = null,
                captureMode = "stopped",
                pendingAuth = null,
                pendingFileOffer = null,
                statusMessage = "Host dihentikan",
            )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (HostRuntimeState.activeService === this) {
            HostRuntimeState.activeService = null
        }
        stopResourcesOnly()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun getDisplayRotationDegrees(): Int {
        val wm = getSystemService(WindowManager::class.java) ?: return 0
        val rot = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: Surface.ROTATION_0
        } else {
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
        return when (rot) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }

    private fun getDisplayMetricsInfo(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val densityDpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)
        if (wm == null) return Triple(1080, 1920, densityDpi)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            @Suppress("DEPRECATION")
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.getRealMetrics(metrics)
            Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi.coerceAtLeast(160))
        }
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Sesi Remote Moremta",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Menampilkan status sesi berbagi layar Moremta dan tombol putuskan."
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                AUTH_CHANNEL_ID,
                "Permintaan Koneksi Masuk",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Notifikasi prioritas tinggi untuk menyetujui atau menolak koneksi remote."
            },
        )
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, HostForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_moremta)
            .setContentTitle("Moremta Host Aktif (TLS)")
            .setContentText(contentText)
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(0, "Putuskan", stopPendingIntent)
            .build()
    }

    private fun showAuthRequestNotification(prompt: PendingAuthPrompt) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val acceptPi = PendingIntent.getService(
            this,
            10,
            Intent(this, HostForegroundService::class.java).apply { action = ACTION_AUTH_ACCEPT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val rejectPi = PendingIntent.getService(
            this,
            11,
            Intent(this, HostForegroundService::class.java).apply { action = ACTION_AUTH_REJECT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openPi = PendingIntent.getActivity(
            this,
            12,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val sasInfo = if (prompt.requireSas) " | Kode SAS: ${prompt.sasCode}" else ""
        val notif = NotificationCompat.Builder(this, AUTH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_moremta)
            .setContentTitle("Permintaan Koneksi: ${prompt.clientName}")
            .setContentText("IP ${prompt.clientIp}$sasInfo")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPi)
            .addAction(0, "Terima", acceptPi)
            .addAction(0, "Tolak", rejectPi)
            .build()
        nm.notify(AUTH_NOTIFICATION_ID, notif)
    }

    private fun updateNotification(contentText: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    companion object {
        private const val TAG = "MoremtaHostService"
        private const val CHANNEL_ID = "moremta_host_session"
        private const val AUTH_CHANNEL_ID = "moremta_auth_requests"
        private const val NOTIFICATION_ID = 4780
        private const val AUTH_NOTIFICATION_ID = 4781

        const val ACTION_START = "com.moremta.app.action.START_HOST"
        const val ACTION_STOP = "com.moremta.app.action.STOP_HOST"
        const val ACTION_AUTH_ACCEPT = "com.moremta.app.action.AUTH_ACCEPT"
        const val ACTION_AUTH_REJECT = "com.moremta.app.action.AUTH_REJECT"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_PORT = "extra_port"

        fun createStartIntent(
            context: Context,
            resultCode: Int,
            resultData: Intent,
            port: Int = ProtocolConstants.DEFAULT_PORT,
        ): Intent {
            return Intent(context, HostForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, resultData)
                putExtra(EXTRA_PORT, port)
            }
        }

        fun createStopIntent(context: Context): Intent {
            return Intent(context, HostForegroundService::class.java).apply {
                action = ACTION_STOP
            }
        }
    }
}
