package com.moremta.app.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import androidx.core.app.NotificationCompat
import com.moremta.app.MainActivity
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.graphics.PixelFormat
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
import com.moremta.app.protocol.LocationUpdatePayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.security.SecurePasswordStore
import com.moremta.app.security.TlsCertificateManager
import com.moremta.app.server.HostServerCallbacks
import com.moremta.app.server.HostWebSocketServer
import com.moremta.app.server.PendingAuthPrompt
import com.moremta.app.server.PendingFileOfferPrompt
import com.moremta.app.server.RelayHostClient
import com.moremta.app.transfer.FileTransferManager
import com.moremta.app.util.DeviceTelemetryHelper
import com.moremta.app.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Mengelola server WSS + LAN Discovery secara otomatis begitu aplikasi dibuka (mode Standby),
 * sehingga laptop dapat langsung terhubung memakai ID 9 digit tanpa harus menekan "Mulai Bagikan Layar" dulu.
 * MediaProjection ditempelkan secara otomatis tepat saat pengguna menekan "Terima".
 */
object HostSessionManager {
    private const val TAG = "MoremtaSessionMgr"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val frameCounter = AtomicLong(0L)
    private val emergencySeq = AtomicInteger(0)

    @Volatile private var appContext: Context? = null
    @Volatile private var wsServer: HostWebSocketServer? = null
    @Volatile private var relayHostClient: RelayHostClient? = null
    @Volatile private var discoveryManager: LanDiscoveryManager? = null
    @Volatile private var fileTransferManager: FileTransferManager? = null
    @Volatile private var mediaProjection: MediaProjection? = null
    @Volatile private var encoder: ScreenCaptureEncoder? = null
    @Volatile private var cameraMicStreamer: CameraMicStreamer? = null
    @Volatile private var emergencyJob: Job? = null
    @Volatile private var currentPreset: String = "balanced"
    @Volatile private var currentRotation: Int = 0
    @Volatile private var sessionConnectedAtMs: Long = 0L
    @Volatile private var activePort: Int = ProtocolConstants.DEFAULT_PORT
    @Volatile private var certFingerprint: String = ""
    @Volatile private var privacyScreenActive: Boolean = false
    private var privacyOverlayView: View? = null

    fun isStandbyRunning(): Boolean = wsServer != null && wsServer?.isListening == true

    /**
     * Gelapkan / matikan lampu layar fisik HP saat dipantau dari PC lewat izin Overlay (SYSTEM_ALERT_WINDOW),
     * tanpa perlu Layanan Aksesibilitas dan tanpa mematikan kamera/mikrofon!
     */
    private fun setAndroidPrivacyScreen(ctx: Context, enable: Boolean): Boolean {
        if (enable && !Settings.canDrawOverlays(ctx)) {
            privacyScreenActive = false
            return false
        }
        privacyScreenActive = enable
        mainHandler.post {
            val wm = ctx.getSystemService(WindowManager::class.java) ?: return@post
            if (!enable) {
                privacyOverlayView?.let { v -> runCatching { wm.removeViewImmediate(v) } }
                privacyOverlayView = null
                return@post
            }
            if (privacyOverlayView != null) return@post
            runCatching {
                val view = View(ctx)
                val params = WindowManager.LayoutParams(
                    1,
                    1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
                }
                wm.addView(view, params)
                privacyOverlayView = view
            }.onFailure {
                Log.w(TAG, "Gagal pasang overlay gelapkan layar HP: ${it.message}")
                privacyScreenActive = false
            }
        }
        return privacyScreenActive
    }

    private var transferCollectJob: Job? = null

    val isCaptureAttached: Boolean
        get() = mediaProjection != null && encoder != null

    /**
     * Watchdog ringan: memastikan server WSS port 47800 benar-benar masih mendengarkan.
     * Jika sistem / HyperOS sempat menutup socket di latar belakang, langsung bind ulang otomatis!
     */
    fun verifyStandbyServerAlive(context: Context) {
        val ctx = context.applicationContext
        scope.launch {
            val current = wsServer
            if (current == null || !current.isListening) {
                wsServer = null
                ensureStandbyListening(ctx)
                return@launch
            }
            val reachable = runCatching {
                java.net.Socket().use { s ->
                    s.connect(java.net.InetSocketAddress("127.0.0.1", activePort), 350)
                    true
                }
            }.getOrDefault(false)
            if (!reachable) {
                Log.w(TAG, "Watchdog: port $activePort tidak merespons, menyalakan ulang server WSS...")
                runCatching { wsServer?.stop() }
                wsServer = null
                ensureStandbyListening(ctx)
            } else {
                HostRuntimeState.refreshLocalIp()
            }
        }
    }

    @Synchronized
    fun ensureStandbyListening(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (wsServer != null) {
            HostRuntimeState.refreshLocalIp()
            return
        }

        scope.launch {
            try {
                val store = MoremtaStore.getInstance(ctx.filesDir)
                val passwordStore = SecurePasswordStore(ctx.filesDir)
                val settings = store.state.value.settings
                val port = settings.tcpPort
                activePort = port
                currentPreset = mapNetworkProfileToPreset(settings.networkProfile, settings.videoPreset)
                currentRotation = getDisplayRotationDegrees(ctx)

                val tlsIdentity = TlsCertificateManager.getOrCreateIdentity(ctx.filesDir, settings.deviceName)
                certFingerprint = tlsIdentity.fingerprintSha256Hex

                val downloadDir = resolveDownloadDir(ctx, settings.downloadSubfolder)
                val transferMgr = FileTransferManager(downloadDir)
                fileTransferManager = transferMgr

                transferCollectJob?.cancel()
                transferCollectJob = scope.launch {
                    transferMgr.transfers.collect { list ->
                        HostRuntimeState.update { it.copy(transfers = list) }
                    }
                }

                val hostCallbacks = object : HostServerCallbacks {
                        override fun getVideoConfig(): EncodedVideoConfig? = encoder?.videoConfig
                        override fun getCachedConfigPacket(): ByteArray? = encoder?.getCachedConfigPacket()
                        override fun isAccessibilityActive(): Boolean = false
                        override fun isCaptureActive(): Boolean = cameraMicStreamer != null
                        override fun getCaptureMode(): String = "camera_mic"
                        override fun isPrivacyScreenActive(): Boolean = privacyScreenActive
                        override fun onTogglePrivacyScreen(): Boolean {
                            return setAndroidPrivacyScreen(ctx, !privacyScreenActive)
                        }
                        override fun getCameraFacing(): String = cameraMicStreamer?.currentFacing ?: "back"
                        override fun isTorchEnabled(): Boolean = cameraMicStreamer?.torchEnabled ?: false
                        override fun isMicEnabled(): Boolean = cameraMicStreamer?.micEnabled ?: true
                        override fun getBatteryStatus(): Pair<Int, Boolean> = DeviceTelemetryHelper.getBatteryStatus(ctx)
                        override fun onLockDevice(): Boolean = DeviceTelemetryHelper.lockDeviceNow(ctx)
                        override fun onRequestLocation(onResult: (LocationUpdatePayload?) -> Unit) {
                            DeviceTelemetryHelper.fetchAccurateLocation(ctx, onResult)
                        }
                        override fun onSwitchCamera(facing: String) {
                            cameraMicStreamer?.switchCamera(facing)
                        }
                        override fun onSetTorch(enabled: Boolean): Boolean {
                            return cameraMicStreamer?.setTorch(enabled) ?: false
                        }
                        override fun onSetMicEnabled(enabled: Boolean) {
                            cameraMicStreamer?.setMicEnabled(enabled)
                        }

                        override fun onPendingAuthRequest(prompt: PendingAuthPrompt) {
                            HostRuntimeState.update { it.copy(pendingAuth = prompt) }
                            bringAppToFrontForPrompt(ctx, "Permintaan Kontrol Masuk", "${prompt.clientName} ingin mengontrol perangkat ini.")
                        }

                        override fun onAuthPromptDismissed() {
                            HostRuntimeState.update { it.copy(pendingAuth = null) }
                            dismissIncomingNotification(ctx)
                        }

                        override fun onPendingFileOffer(prompt: PendingFileOfferPrompt) {
                            HostRuntimeState.update { it.copy(pendingFileOffer = prompt) }
                        }

                        override fun onClientConnected(clientName: String, clientIp: String, clientId: String) {
                            sessionConnectedAtMs = System.currentTimeMillis()
                            discoveryManager?.updateAdvertisement(
                                HostAdvertisementInfo(
                                    id = store.state.value.deviceId9,
                                    name = store.state.value.settings.deviceName,
                                    port = port,
                                    fpHint = certFingerprint,
                                    busy = true,
                                    ipConnectEnabled = store.state.value.settings.allowIpConnect,
                                ),
                            )
                            // Langsung nyalakan Kamera Belakang + Mikrofon HP TANPA popup MediaProjection & TANPA Aksesibilitas!
                            cameraMicStreamer?.stop()
                            val streamer = CameraMicStreamer(
                                context = ctx,
                                onVideoPacket = { pkt ->
                                    val count = frameCounter.incrementAndGet()
                                    wsServer?.enqueueVideoPacket(pkt)
                                    relayHostClient?.sendVideoPacket(pkt)
                                    if (count == 1L || count % 30L == 0L) {
                                        HostRuntimeState.update { it.copy(framesSent = count) }
                                    }
                                },
                                onAudioPacket = { pkt ->
                                    wsServer?.enqueueAudioPacket(pkt)
                                    relayHostClient?.sendAudioPacket(pkt)
                                },
                                onVideoDimensions = { w, h, fps ->
                                    val cfg = EncodedVideoConfig(
                                        width = w,
                                        height = h,
                                        rotation = 0,
                                        fps = fps,
                                        bitrateBps = 1_500_000,
                                        preset = currentPreset,
                                    )
                                    wsServer?.notifyVideoConfig(cfg)
                                    relayHostClient?.notifyVideoConfig(cfg)
                                    HostRuntimeState.update { it.copy(videoResolution = "${w}x${h}") }
                                },
                                onError = { msg ->
                                    HostRuntimeState.update { it.copy(errorMessage = msg) }
                                },
                            )
                            cameraMicStreamer = streamer
                            streamer.start(facing = "back", micOn = true, preset = currentPreset)

                            HostRuntimeState.update {
                                it.copy(
                                    isRunning = true,
                                    connectedClientName = clientName,
                                    connectedClientIp = clientIp,
                                    needsAutoScreenCapture = false,
                                    statusMessage = "Kamera & Mic dipantau oleh $clientName",
                                    errorMessage = null,
                                )
                            }
                            val (batPct, batChg) = DeviceTelemetryHelper.getBatteryStatus(ctx)
                            val stPayload = HostStatePayload(
                                screenLocked = false,
                                captureActive = true,
                                captureMode = "camera_mic",
                                accessibilityActive = false,
                                viewOnly = true,
                                privacyScreen = false,
                                cameraFacing = streamer.currentFacing,
                                torchEnabled = streamer.torchEnabled,
                                micEnabled = streamer.micEnabled,
                                mediaSource = "camera",
                                batteryPercent = batPct,
                                batteryCharging = batChg,
                            )
                            wsServer?.notifyHostState(stPayload)
                            relayHostClient?.notifyHostState(stPayload)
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
                            // Kembalikan kecerahan layar HP ke normal & matikan Kamera+Mic saat controller memutus koneksi
                            if (privacyScreenActive) {
                                setAndroidPrivacyScreen(ctx, false)
                            }
                            cameraMicStreamer?.stop()
                            cameraMicStreamer = null
                            detachMediaProjectionOnly()
                            runCatching { ctx.startService(HostForegroundService.createStopIntent(ctx)) }
                            discoveryManager?.updateAdvertisement(
                                HostAdvertisementInfo(
                                    id = store.state.value.deviceId9,
                                    name = store.state.value.settings.deviceName,
                                    port = port,
                                    fpHint = certFingerprint,
                                    busy = false,
                                    ipConnectEnabled = store.state.value.settings.allowIpConnect,
                                ),
                            )
                            HostRuntimeState.update {
                                it.copy(
                                    isRunning = false,
                                    connectedClientName = null,
                                    connectedClientIp = null,
                                    statusMessage = "Terputus. Siap menerima koneksi baru via ID.",
                                )
                            }
                        }

                        override fun onRequestKeyFrame() {
                            encoder?.requestKeyFrame()
                        }

                        override fun onVideoPresetChanged(preset: String, targetFps: Int?) {
                            currentPreset = preset
                            cameraMicStreamer?.setPreset(preset)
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
                                val cm = ctx.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("Moremta", text))
                                HostRuntimeState.update {
                                    it.copy(lastClipboardNotice = "Clipboard diterima dari controller (${text.length} karakter)")
                                }
                            }
                        }
                    }

                val server = HostWebSocketServer(
                    port = port,
                    tlsIdentity = tlsIdentity,
                    store = store,
                    passwordStore = passwordStore,
                    fileTransferManager = transferMgr,
                    callbacks = hostCallbacks,
                )

                server.start()
                wsServer = server

                // Mulai juga koneksi outbound ke Cloudflare Relay agar bisa diakses dari internet (4G/5G/Wi-Fi beda)!
                relayHostClient?.stop()
                relayHostClient = RelayHostClient(
                    relayBaseUrl = RelayHostClient.DEFAULT_RELAY_URL,
                    store = store,
                    certFingerprint = certFingerprint,
                    callbacks = hostCallbacks,
                ).also { it.start() }

                val discovery = LanDiscoveryManager(ctx, settings.udpDiscoveryPort)
                discovery.startAdvertising(
                    info = HostAdvertisementInfo(
                        id = store.state.value.deviceId9,
                        name = settings.deviceName,
                        port = port,
                        fpHint = certFingerprint,
                        busy = false,
                        ipConnectEnabled = settings.allowIpConnect,
                    ),
                    enableMdns = settings.enableMdns,
                    enableUdp = settings.enableUdpFallback,
                )
                discoveryManager = discovery

                val ip = NetworkUtils.getPrimaryLocalIpv4()
                HostRuntimeState.update {
                    it.copy(
                        isStandbyOnline = true,
                        localIp = ip,
                        port = port,
                        certFingerprint = certFingerprint,
                        statusMessage = "Siap menerima koneksi — masukkan ID di laptop",
                        errorMessage = null,
                    )
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Gagal memulai Standby WSS", t)
                HostRuntimeState.update {
                    it.copy(
                        isStandbyOnline = false,
                        errorMessage = "Gagal memulai layanan standby: ${t.javaClass.simpleName}: ${t.message}",
                    )
                }
            }
        }
    }

    fun refreshAdvertisement(context: Context) {
        val ctx = context.applicationContext
        val store = MoremtaStore.getInstance(ctx.filesDir)
        val settings = store.state.value.settings
        val info = HostAdvertisementInfo(
            id = store.state.value.deviceId9,
            name = settings.deviceName,
            port = activePort,
            fpHint = certFingerprint,
            busy = wsServer?.isBusy == true,
            ipConnectEnabled = settings.allowIpConnect,
        )
        discoveryManager?.startAdvertising(
            info = info,
            enableMdns = settings.enableMdns,
            enableUdp = settings.enableUdpFallback,
        )
    }

    fun updateAdvertisedId(context: Context, newId: String) {
        refreshAdvertisement(context)
    }

    fun attachMediaProjection(context: Context, projection: MediaProjection, onStoppedByOs: () -> Unit) {
        val ctx = context.applicationContext
        appContext = ctx
        detachMediaProjectionOnly()

        projection.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    Log.w(TAG, "MediaProjection berhenti oleh sistem/pengguna")
                    detachMediaProjectionOnly()
                    val store = MoremtaStore(ctx.filesDir)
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
                        onStoppedByOs()
                    }
                }
            },
            mainHandler,
        )

        mediaProjection = projection
        currentRotation = getDisplayRotationDegrees(ctx)
        frameCounter.set(0L)
        startEncoder(ctx, projection, currentPreset, null)

        // Jika ada auth yang menunggu izin layar, langsung setujui sekarang!
        HostRuntimeState.respondAuth(true)

        encoder?.videoConfig?.let { cfg ->
            wsServer?.notifyVideoConfig(cfg)
            wsServer?.notifyHostState(
                HostStatePayload(
                    screenLocked = false,
                    captureActive = true,
                    captureMode = "mediaprojection",
                    accessibilityActive = MoremtaAccessibilityService.isConnected.value,
                ),
            )
            HostRuntimeState.update {
                it.copy(
                    isRunning = true,
                    needsAutoScreenCapture = false,
                    videoResolution = "${cfg.width}x${cfg.height}",
                    videoPreset = cfg.preset,
                    captureMode = "mediaprojection",
                    errorMessage = null,
                )
            }
        }
    }

    fun onDisplayRotationChanged(context: Context) {
        val newRot = getDisplayRotationDegrees(context)
        if (newRot != currentRotation && mediaProjection != null && encoder != null) {
            currentRotation = newRot
            restartEncoder(currentPreset, null)
        }
    }

    fun detachMediaProjectionOnly() {
        emergencyJob?.cancel()
        emergencyJob = null
        runCatching { encoder?.stop() }
        encoder = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        HostRuntimeState.update {
            it.copy(
                isRunning = false,
                captureMode = "stopped",
                statusMessage = if (it.isStandbyOnline) "Siap menerima koneksi — masukkan ID di laptop" else "Host dihentikan",
            )
        }
    }

    fun sendClipboard(text: String) {
        wsServer?.sendClipboardToController(text)
        HostRuntimeState.update { it.copy(lastClipboardNotice = "Clipboard dikirim (${text.length} karakter)") }
    }

    fun sendFile(file: File, mimeType: String) {
        wsServer?.sendFileToController(file, mimeType)
    }

    fun cancelTransfer(transferId: String) {
        wsServer?.cancelActiveTransfer(transferId)
    }

    private fun startEncoder(ctx: Context, projection: MediaProjection, preset: String, targetFps: Int?) {
        val (screenW, screenH, densityDpi) = getDisplayMetricsInfo(ctx)
        val effectiveFps = targetFps ?: when (preset) {
            "default" -> 60
            "balanced" -> 30
            else -> 15
        }
        val captureEncoder = ScreenCaptureEncoder(
            mediaProjection = projection,
            rawScreenWidth = screenW,
            rawScreenHeight = screenH,
            densityDpi = densityDpi,
            rotation = currentRotation,
            presetName = preset,
            overrideFps = effectiveFps,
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
        val ctx = appContext ?: return
        val proj = mediaProjection ?: return
        runCatching { encoder?.stop() }
        encoder = null
        startEncoder(ctx, proj, preset, targetFps)
        encoder?.videoConfig?.let { cfg ->
            wsServer?.notifyVideoConfig(cfg)
            HostRuntimeState.update {
                it.copy(videoResolution = "${cfg.width}x${cfg.height}", videoPreset = cfg.preset)
            }
        }
    }

    private fun startEmergencyScreenshotLoop() {
        emergencyJob?.cancel()
        emergencyJob = scope.launch {
            var intervalMs = 260L
            while (isActive && wsServer?.isBusy == true) {
                val a11y = MoremtaAccessibilityService.instance ?: break
                a11y.captureEmergencyScreenshotJpeg { jpeg, errCode ->
                    if (jpeg != null) {
                        val pkt = BinaryFrameCodec.encodeVideoFrame(
                            flags = BinaryFrameCodec.FLAG_EMERGENCY_JPEG or BinaryFrameCodec.FLAG_KEYFRAME,
                            seq = emergencySeq.getAndIncrement(),
                            ptsUs = System.nanoTime() / 1000L,
                            payload = jpeg,
                        )
                        wsServer?.enqueueVideoPacket(pkt)
                    } else if (errCode == 3) {
                        // Android OS rate-limit takeScreenshot (~1s pada beberapa perangkat Android 14-16)
                        intervalMs = 1050L
                    }
                }
                delay(intervalMs)
            }
        }
    }

    private const val INCOMING_CHANNEL_ID = "moremta_incoming_req"
    private const val INCOMING_NOTIF_ID = 47811

    private fun bringAppToFrontForPrompt(ctx: Context, title: String, body: String) {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pi = PendingIntent.getActivity(
            ctx,
            47811,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    INCOMING_CHANNEL_ID,
                    "Permintaan Kontrol Masuk",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Menampilkan permintaan kontrol masuk otomatis"
                }
                nm?.createNotificationChannel(ch)
            }
            val notif = NotificationCompat.Builder(ctx, INCOMING_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setFullScreenIntent(pi, true)
                .build()
            nm?.notify(INCOMING_NOTIF_ID, notif)
        }
        mainHandler.post {
            runCatching { ctx.startActivity(intent) }
        }
    }

    private fun dismissIncomingNotification(ctx: Context) {
        runCatching {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm?.cancel(INCOMING_NOTIF_ID)
        }
    }

    fun updateDownloadFolder(context: Context, subfolder: String) {
        fileTransferManager?.updateDownloadDir(resolveDownloadDir(context.applicationContext, subfolder))
    }

    private fun resolveDownloadDir(ctx: Context, subfolder: String): File {
        val clean = subfolder.trim().replace(Regex("[<>:\"|?*]+"), "").ifBlank { "Moremta" }
        val publicDownloads = runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()
        if (publicDownloads != null) {
            val candidate = File(publicDownloads, clean)
            if (candidate.exists() || candidate.mkdirs()) {
                return candidate
            }
        }
        val appDownloads = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(ctx.filesDir, "downloads")
        return File(appDownloads, clean).apply { mkdirs() }
    }

    fun applyNetworkProfile(profile: String, fallbackPreset: String) {
        val mapped = mapNetworkProfileToPreset(profile, fallbackPreset)
        if (mapped != currentPreset) {
            currentPreset = mapped
            if (isCaptureAttached) {
                restartEncoder(mapped, null)
            }
        }
    }

    private fun mapNetworkProfileToPreset(profile: String, fallbackPreset: String): String = when (profile) {
        "lan_smooth" -> "default"
        "cross_network" -> "data_saver"
        "balanced" -> "balanced"
        else -> fallbackPreset
    }

    private fun getDisplayRefreshRateHz(context: Context): Int {
        val dm = context.getSystemService(DisplayManager::class.java)
        val hz = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.toInt() ?: 60
        return hz.coerceIn(60, 240)
    }

    private fun getDisplayRotationDegrees(context: Context): Int {
        val dm = context.getSystemService(DisplayManager::class.java)
        val rot = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        return when (rot) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
    }

    private fun getDisplayMetricsInfo(context: Context): Triple<Int, Int, Int> {
        val densityDpi = context.resources.displayMetrics.densityDpi.coerceAtLeast(160)
        val dm = context.getSystemService(DisplayManager::class.java)
        val defaultDisplay = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        if (defaultDisplay != null) {
            runCatching {
                val displayCtx = context.createDisplayContext(defaultDisplay)
                val wm = displayCtx.getSystemService(WindowManager::class.java)
                if (wm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bounds = wm.maximumWindowMetrics.bounds
                    if (bounds.width() > 0 && bounds.height() > 0) {
                        return Triple(bounds.width(), bounds.height(), densityDpi)
                    }
                }
            }
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            defaultDisplay.getRealMetrics(metrics)
            if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                return Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi.coerceAtLeast(160))
            }
        }
        val fb = context.resources.displayMetrics
        return Triple(fb.widthPixels.coerceAtLeast(720), fb.heightPixels.coerceAtLeast(1280), densityDpi)
    }
}
