package com.moremta.app

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.moremta.app.capture.HostForegroundService
import com.moremta.app.capture.HostRuntimeState
import com.moremta.app.capture.HostRuntimeUiState
import com.moremta.app.capture.HostSessionManager
import com.moremta.app.capture.StandbyForegroundService
import com.moremta.app.controller.AndroidRemoteClient
import com.moremta.app.controller.ControllerConnStatus
import com.moremta.app.controller.ControllerSessionState
import com.moremta.app.data.MoremtaStore
import com.moremta.app.data.PersistedAppState
import com.moremta.app.data.SavedDevice
import com.moremta.app.discovery.DiscoveredDevice
import com.moremta.app.discovery.LanDiscoveryManager
import com.moremta.app.input.MoremtaAccessibilityService
import com.moremta.app.protocol.InputGesturePayload
import com.moremta.app.protocol.InputKeyPayload
import com.moremta.app.protocol.InputTouchPayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.protocol.TouchPointer
import com.moremta.app.security.CryptoUtils
import com.moremta.app.security.QrConnectPayload
import com.moremta.app.security.QrPayloadCodec
import com.moremta.app.security.SecurePasswordStore
import com.moremta.app.security.TlsCertificateManager
import com.moremta.app.transfer.TransferDirection
import com.moremta.app.transfer.TransferStatus
import com.moremta.app.security.MoremtaDeviceAdminReceiver
import com.moremta.app.util.AndroidUpdateInfo
import com.moremta.app.util.DeviceTelemetryHelper
import com.moremta.app.util.GitHubUpdater
import com.moremta.app.util.NetworkUtils
import com.moremta.app.ui.ChangeIdPinDialog
import com.moremta.app.ui.CreateIdPinDialog
import com.moremta.app.ui.DeviceAvatarView
import com.moremta.app.ui.EditDeviceProfileDialog
import com.moremta.app.ui.MandatoryTipsModal
import com.moremta.app.ui.MoremtaOnboardingScreen
import com.moremta.app.ui.MoremtaSplashScreen
import com.moremta.app.ui.UnlockIdPinDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.io.File
import java.io.FileOutputStream

// mobile-ui-design: Fixed Light Monochrome base (#F4F4F6 + #FFFFFF) + Swapped Royal Cobalt Blue (#0B57D0) accent matching Windows app
private val MonochromeLightColors = lightColorScheme(
    primary = Color(0xFF0B57D0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3EEFF),
    onPrimaryContainer = Color(0xFF0B57D0),
    secondary = Color(0xFF0B57D0),
    background = Color(0xFFF4F4F6),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF0F0F3),
    onBackground = Color(0xFF111113),
    onSurface = Color(0xFF111113),
    onSurfaceVariant = Color(0xFF7A7A82),
    outline = Color(0xFFE8E8ED),
    error = Color(0xFFDC2626),
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
)

private val MonochromeDarkColors = darkColorScheme(
    primary = Color(0xFF3B82F6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF162B4D),
    onPrimaryContainer = Color(0xFF93C5FD),
    secondary = Color(0xFF3B82F6),
    background = Color(0xFF0E0E10),
    surface = Color(0xFF18181B),
    surfaceVariant = Color(0xFF242429),
    onBackground = Color(0xFFF4F4F6),
    onSurface = Color(0xFFF4F4F6),
    onSurfaceVariant = Color(0xFF9A9AA3),
    outline = Color(0xFF2C2C33),
    error = Color(0xFFF87171),
    errorContainer = Color(0xFF451A1A),
    onErrorContainer = Color(0xFFFECACA),
)

class MainActivity : ComponentActivity() {
    private lateinit var store: MoremtaStore
    private lateinit var passwordStore: SecurePasswordStore
    private lateinit var remoteClient: AndroidRemoteClient
    private lateinit var discoveryScanner: LanDiscoveryManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = MoremtaStore.getInstance(filesDir)
        passwordStore = SecurePasswordStore(filesDir)
        remoteClient = AndroidRemoteClient(store)
        discoveryScanner = LanDiscoveryManager(this, store.state.value.settings.udpDiscoveryPort)
        StandbyForegroundService.ensureRunning(this, includeMediaTypes = true)
        HostSessionManager.ensureStandbyListening(this)

        setContent {
            val appState by store.state.collectAsState()
            val darkTheme = when (appState.settings.theme) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }

            LaunchedEffect(appState.settings.hideFromRecents) {
                applyExcludeFromRecents(appState.settings.hideFromRecents)
            }

            LaunchedEffect(appState.settings.keepScreenOnStandby) {
                if (appState.settings.keepScreenOnStandby) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            MaterialTheme(colorScheme = if (darkTheme) MonochromeDarkColors else MonochromeLightColors) {
                MoremtaMainApp(
                    store = store,
                    passwordStore = passwordStore,
                    remoteClient = remoteClient,
                    discoveryScanner = discoveryScanner,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        HostRuntimeState.refreshLocalIp()
        applyExcludeFromRecents(store.state.value.settings.hideFromRecents)
        StandbyForegroundService.ensureRunning(this, includeMediaTypes = true)
    }

    override fun onPause() {
        applyExcludeFromRecents(store.state.value.settings.hideFromRecents)
        super.onPause()
    }

    private fun applyExcludeFromRecents(exclude: Boolean) {
        runCatching {
            val am = getSystemService(ActivityManager::class.java)
            am?.appTasks?.forEach { task ->
                task.setExcludeFromRecents(exclude)
            }
        }
    }

    override fun onDestroy() {
        remoteClient.destroy()
        discoveryScanner.destroy()
        super.onDestroy()
    }
}

@Composable
private fun MoremtaMainApp(
    store: MoremtaStore,
    passwordStore: SecurePasswordStore,
    remoteClient: AndroidRemoteClient,
    discoveryScanner: LanDiscoveryManager,
) {
    val context = LocalContext.current
    val appState by store.state.collectAsState()
    val hostState by HostRuntimeState.state.collectAsState()
    val controllerState by remoteClient.state.collectAsState()
    val discoveredDevices by discoveryScanner.devices.collectAsState()
    var cameraGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var micGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }

    val isEn = appState.settings.language == "en"
    val isSystemDark = isSystemInDarkTheme()
    val isDarkTheme = when (appState.settings.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemDark
    }
    val onToggleDayNight: () -> Unit = {
        store.updateSettings { it.copy(theme = if (isDarkTheme) "light" else "dark") }
    }
    var selectedTab by remember { mutableIntStateOf(0) }
    val isRemoteFullscreen = selectedTab == 1 && controllerState.status == ControllerConnStatus.CONNECTED
    var showQrDialog by remember { mutableStateOf(false) }
    var certFingerprint by remember { mutableStateOf("") }
    var showSplash by remember { mutableStateOf(true) }
    var showTipsAfterOnboarding by remember { mutableStateOf(false) }
    var idUnlocked by remember { mutableStateOf(false) }
    var pendingPinAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var onlineMap by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }

    val requireIdPin: (() -> Unit) -> Unit = { action ->
        if (idUnlocked || appState.settings.idPinHash.isBlank()) {
            action()
        } else {
            pendingPinAction = action
        }
    }

    LaunchedEffect(appState.savedDevices) {
        val ids = appState.savedDevices.map { it.deviceId9 }
        if (ids.isEmpty()) {
            onlineMap = emptyMap()
            return@LaunchedEffect
        }
        while (true) {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                DeviceTelemetryHelper.fetchOnlineStatus(ids)
            }
            if (res.isNotEmpty()) onlineMap = res
            delay(15_000L)
        }
    }

    if (showSplash) {
        MoremtaSplashScreen(onFinished = { showSplash = false })
        return
    }

    if (!appState.settings.onboardingCompleted) {
        MoremtaOnboardingScreen(
            onComplete = {
                store.updateSettings { it.copy(onboardingCompleted = true) }
                showTipsAfterOnboarding = true
            },
        )
        return
    }

    if (showTipsAfterOnboarding) {
        MandatoryTipsModal(onDismiss = { showTipsAfterOnboarding = false })
    } else if (appState.settings.idPinHash.isBlank()) {
        CreateIdPinDialog(
            onPinCreated = { hash ->
                store.updateSettings { it.copy(idPinHash = hash) }
                Toast.makeText(context, "PIN ID 8 angka berhasil disimpan", Toast.LENGTH_SHORT).show()
            },
        )
    }

    pendingPinAction?.let { pending ->
        UnlockIdPinDialog(
            pinHash = appState.settings.idPinHash,
            onUnlocked = {
                idUnlocked = true
                pendingPinAction = null
                pending()
            },
            onDismiss = { pendingPinAction = null },
        )
    }

    LaunchedEffect(Unit) {
        val fp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                TlsCertificateManager.getOrCreateIdentity(context.filesDir, appState.settings.deviceName).fingerprintSha256Hex
            }.getOrDefault("")
        }
        certFingerprint = fp
    }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        cameraGranted = results[Manifest.permission.CAMERA]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        micGranted = results[Manifest.permission.RECORD_AUDIO]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        if (cameraGranted || micGranted) {
            StandbyForegroundService.ensureRunning(context, includeMediaTypes = true)
        }
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (!cameraGranted) add(Manifest.permission.CAMERA)
            if (!micGranted) add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            mediaPermLauncher.launch(needed.toTypedArray())
        }
    }

    val requestCameraMicPerms: () -> Unit = {
        val perms = buildList {
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        mediaPermLauncher.launch(perms.toTypedArray())
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri != null) {
            val copied = copyUriToTempFile(context, uri)
            if (copied != null) {
                HostRuntimeState.sendFileFromHost(copied.first, copied.second)
                Toast.makeText(
                    context,
                    if (isEn) "Offering ${copied.first.name}..." else "Menawarkan file ${copied.first.name}...",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 0 || selectedTab == 1) {
            discoveryScanner.startScanning(
                senderId = appState.deviceId9,
                enableMdns = appState.settings.enableMdns,
                enableUdp = appState.settings.enableUdpFallback,
            )
        } else {
            discoveryScanner.stopScanning()
        }
    }

    // Popup Terima/Tolak File Masuk
    hostState.pendingFileOffer?.let { offerPrompt ->
        AlertDialog(
            onDismissRequest = { HostRuntimeState.respondFileOffer(false) },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
            title = { Text(if (isEn) "Incoming File" else "Terima File Masuk?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${offerPrompt.senderName} -> ${offerPrompt.offer.fileName}")
                    Text(
                        "${formatBytes(offerPrompt.offer.sizeBytes)} • SHA-256: ${offerPrompt.offer.sha256.take(16)}...",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            },
            confirmButton = {
                Button(shape = RoundedCornerShape(999.dp), onClick = { HostRuntimeState.respondFileOffer(true) }) {
                    Text(if (isEn) "Save" else "Terima")
                }
            },
            dismissButton = {
                OutlinedButton(shape = RoundedCornerShape(999.dp), onClick = { HostRuntimeState.respondFileOffer(false) }) {
                    Text(if (isEn) "Decline" else "Tolak")
                }
            },
        )
    }

    // Dialog QR Code
    if (showQrDialog) {
        val qrUri = remember(appState.deviceId9, hostState.localIp, appState.settings.tcpPort, certFingerprint) {
            QrPayloadCodec.encode(
                QrConnectPayload(
                    version = ProtocolConstants.PROTOCOL_VERSION,
                    id = appState.deviceId9,
                    ip = hostState.localIp.ifBlank { "127.0.0.1" },
                    port = appState.settings.tcpPort,
                    fp = certFingerprint.ifBlank { "0".repeat(64) },
                    name = appState.settings.deviceName,
                ),
            )
        }
        val qrBmp = remember(qrUri) { QrPayloadCodec.generateQrBitmap(qrUri, 512) }
        AlertDialog(
            onDismissRequest = { showQrDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = { Text("QR Code Moremta", fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(
                        bitmap = qrBmp.asImageBitmap(),
                        contentDescription = "QR Code",
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(10.dp),
                    )
                    Text(
                        text = CryptoUtils.formatDeviceId9(appState.deviceId9),
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isEn) "Verifies TLS certificate automatically (no password)." else "Memverifikasi sertifikat TLS otomatis (tanpa password).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(shape = RoundedCornerShape(999.dp), onClick = { showQrDialog = false }) {
                    Text(if (isEn) "Done" else "Tutup")
                }
            },
            dismissButton = {
                TextButton(onClick = { copyText(context, qrUri, "URI QR") }) {
                    Text(if (isEn) "Copy URI" else "Salin URI")
                }
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!isRemoteFullscreen) {
            // mobile-ui-design: Pure white anchored dock, 4 minimalist icons, NO text labels, 4dp active dot
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(66.dp)
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dockIcons = listOf(
                        Icons.Default.Cast to "Host",
                        Icons.Default.PhoneAndroid to "Control",
                        Icons.Default.Folder to "Files & History",
                        Icons.Default.Settings to "Settings",
                    )
                    dockIcons.forEachIndexed { index, (icon, desc) ->
                        val active = selectedTab == index
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .clickable { selectedTab = index },
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = desc,
                                tint = if (active) MaterialTheme.colorScheme.primary else Color(0xFFA0A0A8),
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(Modifier.height(5.dp))
                            Box(
                                modifier = Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent),
                            )
                        }
                    }
                }
            }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (isRemoteFullscreen) Modifier else Modifier.padding(innerPadding).statusBarsPadding()),
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(130)) },
                label = "MobileMonochromeTabs",
            ) { currentTab ->
                when (currentTab) {
                    0 -> HostMonochromeScreen(
                        appState = appState,
                        hostState = hostState,
                        discoveredDevices = discoveredDevices,
                        onlineMap = onlineMap,
                        idUnlocked = idUnlocked,
                        cameraGranted = cameraGranted,
                        micGranted = micGranted,
                        isEn = isEn,
                        isDarkTheme = isDarkTheme,
                        onToggleDayNight = onToggleDayNight,
                        onToggleIdVisibility = {
                            if (idUnlocked) {
                                idUnlocked = false
                            } else {
                                requireIdPin { idUnlocked = true }
                            }
                        },
                        onCopyId = { requireIdPin { copyText(context, appState.deviceId9, "ID Moremta") } },
                        onShowQr = { requireIdPin { showQrDialog = true } },
                        onRequestCameraMic = requestCameraMicPerms,
                        onStopHost = {
                            HostSessionManager.detachMediaProjectionOnly()
                        },
                        onSendClipboard = {
                            val ok = HostRuntimeState.sendClipboardFromHost(context)
                            Toast.makeText(
                                context,
                                if (ok) (if (isEn) "Clipboard sent" else "Clipboard terkirim") else (if (isEn) "Clipboard empty" else "Clipboard kosong"),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        onPickFileToSend = { filePickerLauncher.launch("*/*") },
                        onQuickConnectDevice = { dev ->
                            val live = discoveredDevices.firstOrNull { it.id == dev.deviceId9 }
                            selectedTab = 1
                            if (live != null) {
                                remoteClient.connect(live.ip, live.port, "id", dev.deviceId9, null)
                            } else if (dev.lastIp.startsWith("100.")) {
                                remoteClient.connect(dev.lastIp, dev.port, "ip", dev.deviceId9, null)
                            } else {
                                remoteClient.connectViaRelay(dev.deviceId9)
                            }
                        },
                        onConnectById = { rawInput ->
                            val trimmed = rawInput.trim()
                            val ipMatch = Regex("^(\\d{1,3}(?:\\.\\d{1,3}){3})(?::(\\d{1,5}))?$").matchEntire(trimmed)
                            if (ipMatch != null) {
                                val targetIp = ipMatch.groupValues[1]
                                val targetPort = ipMatch.groupValues[2].toIntOrNull() ?: ProtocolConstants.DEFAULT_PORT
                                selectedTab = 1
                                remoteClient.connect(targetIp, targetPort, "ip", null, null)
                            } else {
                                val digits = CryptoUtils.normalizeDeviceId9(trimmed)
                                if (digits == appState.deviceId9) {
                                    Toast.makeText(
                                        context,
                                        if (isEn) "That is this phone's own ID." else "ID ini milik HP Anda sendiri. Masukkan ID perangkat lain.",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    val live = discoveredDevices.firstOrNull { it.id == digits }
                                    selectedTab = 1
                                    if (live != null) {
                                        remoteClient.connect(live.ip, live.port, "id", live.id, null)
                                    } else {
                                        // Otomatis sambung lewat Cloudflare Internet Relay jika beda Wi-Fi / 4G / 5G!
                                        remoteClient.connectViaRelay(digits)
                                    }
                                }
                            }
                        },
                        onUpdateSavedDeviceProfile = { id, newName, newAvatar -> store.updateSavedDeviceProfile(id, newName, newAvatar) },
                        onDeleteSavedDevice = { id -> store.deleteSavedDevice(id) },
                    )

                    1 -> ControllerMonochromeScreen(
                        myDeviceId9 = appState.deviceId9,
                        savedDevices = appState.savedDevices,
                        onlineMap = onlineMap,
                        showStatsOverlaySetting = appState.settings.showPerformanceMetrics,
                        controllerState = controllerState,
                        discoveredDevices = discoveredDevices,
                        isEn = isEn,
                        isDarkTheme = isDarkTheme,
                        onToggleDayNight = onToggleDayNight,
                        onUpdateSavedDeviceProfile = { id, newName, newAvatar -> store.updateSavedDeviceProfile(id, newName, newAvatar) },
                        onDeleteSavedDevice = { id -> store.deleteSavedDevice(id) },
                        onConnect = { ip, port, method, targetId, qrFp ->
                            if (method == "relay" && !targetId.isNullOrBlank()) {
                                remoteClient.connectViaRelay(targetId)
                            } else {
                                remoteClient.connect(ip, port, method, targetId, qrFp)
                            }
                        },
                        onSubmitAuth = { mode, pwd, remember -> remoteClient.submitAuth(mode, pwd, remember) },
                        onRevokeTofu = { hostUuid ->
                            store.revokeTrustedHost(hostUuid)
                            remoteClient.disconnect()
                        },
                        onAttachSurface = { remoteClient.attachSurface(it) },
                        onGesture = { remoteClient.sendGesture(it) },
                        onTouch = { remoteClient.sendTouch(it) },
                        onKey = { remoteClient.sendKey(it) },
                        onSendClipboard = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            if (text.isNotBlank()) remoteClient.sendClipboard(text)
                        },
                        onPreset = { remoteClient.requestPreset(it) },
                        onSwitchMonitor = { remoteClient.switchMonitor(it) },
                        onTogglePrivacy = { remoteClient.togglePrivacyScreen() },
                        onToggleLockInput = { remoteClient.toggleLockInput() },
                        onSetMediaSource = { remoteClient.setMediaSource(it) },
                        onSetMicEnabled = { remoteClient.setMicEnabled(it) },
                        onSwitchCamera = { remoteClient.switchCamera(it) },
                        onToggleTorch = { remoteClient.toggleTorch() },
                        onLockDevice = {
                            remoteClient.lockRemoteDevice()
                            Toast.makeText(context, "Perintah kunci perangkat dikirim.", Toast.LENGTH_SHORT).show()
                        },
                        onRequestLocation = { remoteClient.requestRemoteLocation() },
                        onSendChat = { remoteClient.sendChat(it) },
                        onDisconnect = { remoteClient.disconnect() },
                    )

                    2 -> FilesAndHistoryMonochromeScreen(
                        appState = appState,
                        hostState = hostState,
                        isEn = isEn,
                        onPickFile = { filePickerLauncher.launch("*/*") },
                        onCancelTransfer = { HostRuntimeState.cancelTransfer(it) },
                        onRevokeClient = { store.revokeTrustedClient(it) },
                        onRevokeHost = { store.revokeTrustedHost(it) },
                        onClearHistory = { store.clearHistory() },
                        onQuickConnect = { ip, port ->
                            selectedTab = 1
                            remoteClient.connect(ip, port, "ip", null, null)
                        },
                    )

                    3 -> SettingsMonochromeScreen(
                        appState = appState,
                        passwordStore = passwordStore,
                        cameraGranted = cameraGranted,
                        micGranted = micGranted,
                        onRequestCameraMic = requestCameraMicPerms,
                        localIp = hostState.localIp,
                        certFp = certFingerprint,
                        isEn = isEn,
                        onRegenerateId = {
                            val newId = store.regenerateDeviceId9()
                            HostSessionManager.updateAdvertisedId(context, newId)
                            Toast.makeText(context, "ID baru: ${CryptoUtils.formatDeviceId9(newId)}", Toast.LENGTH_SHORT).show()
                        },
                        onUpdateSettings = { transform ->
                            store.updateSettings(transform)
                            val st = store.state.value.settings
                            HostSessionManager.applyNetworkProfile(st.networkProfile, st.videoPreset)
                            HostSessionManager.refreshAdvertisement(context)
                        },
                        onExportSafeLogs = {
                            copyText(context, store.exportSafeLogs().ifBlank { "(Belum ada log)" }, "Log Aman Moremta")
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TactileCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    cornerRadius: Int = 22,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 1.0f, stiffness = 900f),
        label = "cardScale",
    )
    Surface(
        modifier = modifier
            .scale(scale)
            .shadow(
                elevation = 6.dp,
                shape = RoundedCornerShape(cornerRadius.dp),
                ambientColor = Color(0x14111113),
                spotColor = Color(0x14111113),
            )
            .clip(RoundedCornerShape(cornerRadius.dp))
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        color = containerColor,
        shape = RoundedCornerShape(cornerRadius.dp),
    ) {
        content()
    }
}

@Composable
private fun HostMonochromeScreen(
    appState: PersistedAppState,
    hostState: HostRuntimeUiState,
    discoveredDevices: List<DiscoveredDevice>,
    onlineMap: Map<String, Boolean>,
    idUnlocked: Boolean,
    cameraGranted: Boolean,
    micGranted: Boolean,
    isEn: Boolean,
    isDarkTheme: Boolean,
    onToggleDayNight: () -> Unit,
    onToggleIdVisibility: () -> Unit,
    onCopyId: () -> Unit,
    onShowQr: () -> Unit,
    onRequestCameraMic: () -> Unit,
    onStopHost: () -> Unit,
    onSendClipboard: () -> Unit,
    onPickFileToSend: () -> Unit,
    onQuickConnectDevice: (SavedDevice) -> Unit,
    onConnectById: (String) -> Unit,
    onUpdateSavedDeviceProfile: (String, String, String) -> Unit,
    onDeleteSavedDevice: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var dashIdField by remember { mutableStateOf(TextFieldValue("")) }
    var editProfileTarget by remember { mutableStateOf<SavedDevice?>(null) }

    editProfileTarget?.let { target ->
        EditDeviceProfileDialog(
            target = target,
            isEn = isEn,
            onSave = { newName, newAvatar -> onUpdateSavedDeviceProfile(target.deviceId9, newName, newAvatar) },
            onDismiss = { editProfileTarget = null },
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Dual-Tone Greeting Header + Quick Day/Night & QR Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isEn) "Moremta Host," else "Moremta Host,",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onBackground,
                    lineHeight = 26.sp,
                )
                Text(
                    text = appState.settings.deviceName,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    lineHeight = 28.sp,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleDayNight),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = if (isDarkTheme) "Mode Siang" else "Mode Malam",
                            tint = if (isDarkTheme) Color(0xFFFBBF24) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onShowQr),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.QrCode2,
                            contentDescription = "QR Code",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // Full-Width Hero ID LAN Card (Dilindungi PIN ID 8 Angka)
        TactileCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.primary,
            onClick = { if (idUnlocked) onCopyId() else onToggleIdVisibility() },
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isEn) "THIS DEVICE 9-DIGIT ID" else "ID 9 DIGIT PERANGKAT INI",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onToggleIdVisibility, modifier = Modifier.size(30.dp)) {
                            Icon(
                                if (idUnlocked) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (idUnlocked) "Sembunyikan ID" else "Lihat ID",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(onClick = onCopyId, modifier = Modifier.size(30.dp)) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = "Salin ID",
                                tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (idUnlocked) CryptoUtils.formatDeviceId9(appState.deviceId9) else "••• ••• •••",
                        fontSize = 26.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        maxLines = 1,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = if (idUnlocked) (if (isEn) "Tap to copy" else "Ketuk salin") else (if (isEn) "PIN Locked" else "Terkunci PIN"),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
                val tailscaleIp = remember(hostState.localIp) { NetworkUtils.getTailscaleIpv4() }
                if (tailscaleIp != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { copyText(ctx, tailscaleIp, "IP Tailscale") },
                    ) {
                        Text(
                            text = "Tailscale (Internet): $tailscaleIp • Salin",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        // 2-Column Status Cards: Kamera & Mikrofon HP (tanpa MediaProjection & tanpa Aksesibilitas!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TactileCard(modifier = Modifier.weight(1f), onClick = onRequestCameraMic) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SquircleIcon(Icons.Default.Videocam)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (cameraGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = if (cameraGranted) "On" else "Off",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (cameraGranted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = if (isEn) "Camera" else "Kamera HP",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (cameraGranted) (if (isEn) "Front & Back ready" else "Depan & Belakang siap") else (if (isEn) "Tap to allow" else "Ketuk izinkan"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            TactileCard(modifier = Modifier.weight(1f), onClick = onRequestCameraMic) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SquircleIcon(Icons.Default.Mic)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (micGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = if (micGranted) "On" else "Off",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (micGranted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = if (isEn) "Microphone" else "Mikrofon HP",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (micGranted) (if (isEn) "Ready" else "Siap dipantau") else (if (isEn) "Tap to allow" else "Ketuk izinkan"),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Sambung via ID 9 Digit (LAN) atau IP Tailscale (Internet 4G/5G/beda Wi-Fi)
        TactileCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isEn) "Connect via ID or Tailscale IP" else "Sambung via ID atau IP Tailscale",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                OutlinedTextField(
                    value = dashIdField,
                    onValueChange = { next ->
                        val formatted = if (next.text.contains(".") || next.text.contains(":")) {
                            next.text.filter { it.isDigit() || it == '.' || it == ':' }
                        } else {
                            formatTypingId9(next.text)
                        }
                        dashIdField = TextFieldValue(formatted, selection = TextRange(formatted.length))
                    },
                    label = { Text("ID 9 Digit / IP Tailscale (100.x.x.x)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    shape = RoundedCornerShape(999.dp),
                    onClick = {
                        val raw = dashIdField.text.trim()
                        val digits = CryptoUtils.normalizeDeviceId9(raw)
                        if (raw.contains(".") || digits.length == 9) {
                            onConnectById(raw)
                        } else {
                            Toast.makeText(
                                ctx,
                                if (isEn) "Enter 9-digit ID or Tailscale IP." else "Masukkan ID 9 digit atau IP Tailscale (misal 100.x.x.x).",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text(if (isEn) "Connect" else "Hubungkan", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Perangkat Tersimpan (layout 2-baris rapi, tidak sempit/terpotong!)
        Text(
            text = if (isEn) "Saved Devices (${appState.savedDevices.size})" else "Perangkat Tersimpan (${appState.savedDevices.size})",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (appState.savedDevices.isEmpty()) {
            TactileCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = if (isEn) "No saved devices yet. Connect via 9-digit ID above." else "Belum ada perangkat tersimpan. Hubungkan via ID 9 digit di atas.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            appState.savedDevices.forEach { dev ->
                val isOnline = onlineMap[dev.deviceId9] == true || discoveredDevices.any { it.id == dev.deviceId9 }
                SavedDeviceCardItem(
                    dev = dev,
                    isOnline = isOnline,
                    isEn = isEn,
                    onConnect = { onQuickConnectDevice(dev) },
                    onRename = { editProfileTarget = dev },
                    onDelete = { onDeleteSavedDevice(dev.deviceId9) },
                )
            }
        }
    }
}

@Composable
private fun SquircleIcon(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControllerMonochromeScreen(
    myDeviceId9: String,
    savedDevices: List<SavedDevice>,
    onlineMap: Map<String, Boolean>,
    showStatsOverlaySetting: Boolean,
    controllerState: ControllerSessionState,
    discoveredDevices: List<DiscoveredDevice>,
    isEn: Boolean,
    isDarkTheme: Boolean,
    onToggleDayNight: () -> Unit,
    onUpdateSavedDeviceProfile: (String, String, String) -> Unit,
    onDeleteSavedDevice: (String) -> Unit,
    onConnect: (ip: String, port: Int, method: String, targetId: String?, qrFp: String?) -> Unit,
    onSubmitAuth: (mode: String, password: String?, remember: Boolean) -> Unit,
    onRevokeTofu: (hostUuid: String) -> Unit,
    onAttachSurface: (android.view.Surface?) -> Unit,
    onGesture: (InputGesturePayload) -> Unit,
    onTouch: (InputTouchPayload) -> Unit,
    onKey: (InputKeyPayload) -> Unit,
    onSendClipboard: () -> Unit,
    onPreset: (String) -> Unit,
    onSwitchMonitor: (Int) -> Unit,
    onTogglePrivacy: () -> Unit,
    onToggleLockInput: () -> Unit,
    onSetMediaSource: (String) -> Unit,
    onSetMicEnabled: (Boolean) -> Unit,
    onSwitchCamera: (String) -> Unit,
    onToggleTorch: () -> Unit,
    onLockDevice: () -> Unit,
    onRequestLocation: () -> Unit,
    onSendChat: (String) -> Unit,
    onDisconnect: () -> Unit,
) {
    var targetIdDraft by remember { mutableStateOf(TextFieldValue("")) }
    var textInput by remember { mutableStateOf("") }
    var showKeyboardDialog by remember { mutableStateOf(false) }
    var showChatDialog by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var chatDraft by remember { mutableStateOf("") }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    val ctx = LocalContext.current
    val currentView = LocalView.current

    if (controllerState.status == ControllerConnStatus.CONNECTED) {
        val isWindowsTarget = controllerState.hostPlatform.equals("win32", ignoreCase = true) ||
            controllerState.hostPlatform.equals("windows", ignoreCase = true)
        var useTrackpadMode by remember(isWindowsTarget) { mutableStateOf(isWindowsTarget) }
        var zoomScale by remember { mutableFloatStateOf(1f) }
        var showBottomBar by remember { mutableStateOf(true) }
        val showStatsOverlay = showStatsOverlaySetting
        // Posisi kursor virtual 0..1 agar SELALU terlihat di layar HP dan 100% sinkron dengan kursor Windows
        var cursorNormX by remember { mutableFloatStateOf(0.5f) }
        var cursorNormY by remember { mutableFloatStateOf(0.5f) }

        // Otomatis masuk mode Landscape penuh + sembunyikan Status Bar / Sinyal Bar HP agar layar PC tidak tertimpa!
        DisposableEffect(Unit) {
            val activity = ctx as? Activity
            val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            val insetsController = activity?.window?.let { WindowCompat.getInsetsController(it, currentView) }
            insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController?.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                insetsController?.show(WindowInsetsCompat.Type.systemBars())
                activity?.requestedOrientation = prevOrientation
            }
        }

        if (showChatDialog) {
            AlertDialog(
                onDismissRequest = { showChatDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                title = { Text("Chat • ${controllerState.hostName}", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (controllerState.chatMessages.isEmpty()) {
                                Text(
                                    text = if (isEn) "No messages yet." else "Belum ada pesan.",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                controllerState.chatMessages.forEach { msg ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = if (msg.fromMe) Arrangement.End else Arrangement.Start,
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (msg.fromMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                        ) {
                                            Text(
                                                text = msg.text,
                                                color = if (msg.fromMe) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                fontSize = 12.5.sp,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = chatDraft,
                                onValueChange = { chatDraft = it },
                                placeholder = { Text(if (isEn) "Write message..." else "Tulis pesan...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                shape = RoundedCornerShape(999.dp),
                                onClick = {
                                    if (chatDraft.isNotBlank()) {
                                        onSendChat(chatDraft)
                                        chatDraft = ""
                                    }
                                },
                            ) { Text(if (isEn) "Send" else "Kirim") }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showChatDialog = false }) {
                        Text(if (isEn) "Close" else "Tutup")
                    }
                },
            )
        }

        if (showKeyboardDialog) {
            val shortcuts = listOf(
                "Alt+Tab" to "alt+tab",
                "Win" to "win",
                "Win+D" to "win+d",
                "Esc" to "esc",
                "Tab" to "tab",
                "Enter" to "enter",
                "Bksp" to "backspace",
                "Del" to "delete",
                "Ctrl+C" to "ctrl+c",
                "Ctrl+V" to "ctrl+v",
                "Ctrl+Z" to "ctrl+z",
                "Ctrl+A" to "ctrl+a",
                "Task Mgr" to "ctrl+shift+esc",
                "Alt+F4" to "alt+f4",
                "↑" to "up",
                "↓" to "down",
                "←" to "left",
                "→" to "right",
            )
            AlertDialog(
                onDismissRequest = { showKeyboardDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                title = { Text(if (isEn) "Keyboard & Shortcuts" else "Keyboard & Pintasan PC", fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = textInput,
                                onValueChange = { textInput = it },
                                placeholder = { Text(if (isEn) "Type text..." else "Ketik teks...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                shape = RoundedCornerShape(999.dp),
                                onClick = {
                                    if (textInput.isNotEmpty()) {
                                        onKey(InputKeyPayload(kind = "text", text = textInput))
                                        textInput = ""
                                    }
                                },
                            ) { Text(if (isEn) "Send" else "Kirim") }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            shortcuts.forEach { (label, action) ->
                                OutlinedButton(
                                    onClick = { onKey(InputKeyPayload(kind = "combo", action = action)) },
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(label, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showKeyboardDialog = false }) {
                        Text(if (isEn) "Close" else "Tutup")
                    }
                },
            )
        }

        val fallbackAspect = if (controllerState.videoWidth > 0 && controllerState.videoHeight > 0) {
            controllerState.videoWidth.toFloat() / controllerState.videoHeight.toFloat()
        } else {
            16f / 9f
        }
        val targetAspect = if (controllerState.emergencyBitmap != null && controllerState.emergencyBitmap.height > 0) {
            controllerState.emergencyBitmap.width.toFloat() / controllerState.emergencyBitmap.height.toFloat()
        } else {
            fallbackAspect
        }

        if (showLocationDialog) {
            val loc = controllerState.remoteLocation
            AlertDialog(
                onDismissRequest = { showLocationDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                title = { Text("Lokasi • ${controllerState.hostName}", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (loc != null) {
                            val osmEmbedUrl = "https://www.openstreetmap.org/export/embed.html?bbox=${loc.lng - 0.004}%2C${loc.lat - 0.003}%2C${loc.lng + 0.004}%2C${loc.lat + 0.003}&layer=mapnik&marker=${loc.lat}%2C${loc.lng}"
                            val osmHtml = "<!doctype html><html><body style='margin:0;padding:0;overflow:hidden;'><iframe width='100%' height='100%' frameborder='0' style='border:0;width:100vw;height:100vh;' src='$osmEmbedUrl'></iframe></body></html>"
                            Text(
                                text = "${"%.6f".format(loc.lat)}, ${"%.6f".format(loc.lng)} (±${loc.accuracyM.toInt()}m • ${loc.provider})",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            AndroidView(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                                factory = { webCtx ->
                                    WebView(webCtx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        webViewClient = WebViewClient()
                                        tag = osmEmbedUrl
                                        loadDataWithBaseURL("https://www.openstreetmap.org", osmHtml, "text/html", "UTF-8", null)
                                    }
                                },
                                update = { wv ->
                                    if (wv.tag != osmEmbedUrl) {
                                        wv.tag = osmEmbedUrl
                                        wv.loadDataWithBaseURL("https://www.openstreetmap.org", osmHtml, "text/html", "UTF-8", null)
                                    }
                                },
                            )
                            OutlinedButton(
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    runCatching {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=${loc.lat},${loc.lng}")),
                                        )
                                    }
                                },
                            ) { Text("Buka di Google Maps") }
                        } else {
                            Text(
                                text = "Mengambil koordinat lokasi dari ${controllerState.hostName}...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(shape = RoundedCornerShape(999.dp), onClick = onRequestLocation) {
                        Text("Perbarui")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLocationDialog = false }) { Text("Tutup") }
                },
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .navigationBarsPadding()
                .displayCutoutPadding(),
        ) {
            // Area Layar Penuh Landscape di bagian atas/utama
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                // Box tepat seukuran rasio layar remote agar koordinat sentuh & kursor PC akurat 1:1
                Box(
                    modifier = Modifier
                        .aspectRatio(targetAspect)
                        .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)
                        .onSizeChanged { viewSize = it }
                        .pointerInput(viewSize, isWindowsTarget, useTrackpadMode) {
                            detectTapGestures(
                                onTap = { pos ->
                                    if (useTrackpadMode && isWindowsTarget) {
                                        onGesture(InputGesturePayload("tap", cursorNormX, cursorNormY, durationMs = 40L))
                                    } else if (viewSize.width > 0 && viewSize.height > 0) {
                                        val nx = (pos.x / viewSize.width).coerceIn(0f, 1f)
                                        val ny = (pos.y / viewSize.height).coerceIn(0f, 1f)
                                        cursorNormX = nx
                                        cursorNormY = ny
                                        if (isWindowsTarget) {
                                            onTouch(InputTouchPayload("move", 0, listOf(TouchPointer(0, nx, ny))))
                                        }
                                        onGesture(InputGesturePayload("tap", nx, ny, durationMs = 50L))
                                    }
                                },
                                onDoubleTap = { pos ->
                                    if (useTrackpadMode && isWindowsTarget) {
                                        onTouch(InputTouchPayload("move", 0, listOf(TouchPointer(0, cursorNormX, cursorNormY))))
                                        onTouch(InputTouchPayload("dblclick_left"))
                                    } else if (viewSize.width > 0 && viewSize.height > 0) {
                                        val nx = (pos.x / viewSize.width).coerceIn(0f, 1f)
                                        val ny = (pos.y / viewSize.height).coerceIn(0f, 1f)
                                        cursorNormX = nx
                                        cursorNormY = ny
                                        onGesture(InputGesturePayload("tap", nx, ny, durationMs = 40L))
                                        onGesture(InputGesturePayload("tap", nx, ny, durationMs = 40L))
                                    }
                                },
                                onLongPress = { pos ->
                                    if (useTrackpadMode && isWindowsTarget) {
                                        onGesture(InputGesturePayload("long_press", cursorNormX, cursorNormY, durationMs = 650L))
                                    } else if (viewSize.width > 0 && viewSize.height > 0) {
                                        val nx = (pos.x / viewSize.width).coerceIn(0f, 1f)
                                        val ny = (pos.y / viewSize.height).coerceIn(0f, 1f)
                                        cursorNormX = nx
                                        cursorNormY = ny
                                        onGesture(InputGesturePayload("long_press", nx, ny, durationMs = 650L))
                                    }
                                },
                            )
                        }
                        .pointerInput(viewSize, isWindowsTarget, useTrackpadMode) {
                            var start = Offset.Zero
                            var end = Offset.Zero
                            var lastMoveMs = 0L
                            detectDragGestures(
                                onDragStart = { pos ->
                                    start = pos
                                    end = pos
                                    lastMoveMs = System.currentTimeMillis()
                                    if (!useTrackpadMode && viewSize.width > 0 && viewSize.height > 0) {
                                        val nx = (pos.x / viewSize.width).coerceIn(0f, 1f)
                                        val ny = (pos.y / viewSize.height).coerceIn(0f, 1f)
                                        cursorNormX = nx
                                        cursorNormY = ny
                                        onTouch(InputTouchPayload("move", 0, listOf(TouchPointer(0, nx, ny))))
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    end = change.position
                                    val now = System.currentTimeMillis()
                                    if (useTrackpadMode && isWindowsTarget && viewSize.width > 0 && viewSize.height > 0) {
                                        // Gerakkan kursor virtual secara mulus relatif + sinkron 1:1 ke kursor Windows
                                        cursorNormX = (cursorNormX + (dragAmount.x * 1.45f) / viewSize.width).coerceIn(0f, 1f)
                                        cursorNormY = (cursorNormY + (dragAmount.y * 1.45f) / viewSize.height).coerceIn(0f, 1f)
                                        if (now - lastMoveMs >= 20L) {
                                            lastMoveMs = now
                                            onTouch(InputTouchPayload("move", 0, listOf(TouchPointer(0, cursorNormX, cursorNormY))))
                                        }
                                    } else if (viewSize.width > 0 && viewSize.height > 0) {
                                        val nx = (end.x / viewSize.width).coerceIn(0f, 1f)
                                        val ny = (end.y / viewSize.height).coerceIn(0f, 1f)
                                        cursorNormX = nx
                                        cursorNormY = ny
                                        if (now - lastMoveMs >= 24L) {
                                            lastMoveMs = now
                                            onTouch(InputTouchPayload("move", 0, listOf(TouchPointer(0, nx, ny))))
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (useTrackpadMode && isWindowsTarget) {
                                        onTouch(InputTouchPayload("move", 0, listOf(TouchPointer(0, cursorNormX, cursorNormY))))
                                    } else if (!isWindowsTarget && viewSize.width > 0 && viewSize.height > 0) {
                                        onGesture(
                                            InputGesturePayload(
                                                "swipe",
                                                (start.x / viewSize.width).coerceIn(0f, 1f),
                                                (start.y / viewSize.height).coerceIn(0f, 1f),
                                                (end.x / viewSize.width).coerceIn(0f, 1f),
                                                (end.y / viewSize.height).coerceIn(0f, 1f),
                                                220L,
                                            ),
                                        )
                                    }
                                },
                            )
                        },
                ) {
                    if (controllerState.emergencyBitmap != null) {
                        Image(
                            bitmap = controllerState.emergencyBitmap.asImageBitmap(),
                            contentDescription = "Remote Screen",
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { viewCtx ->
                                SurfaceView(viewCtx).apply {
                                    holder.addCallback(
                                        object : SurfaceHolder.Callback {
                                            override fun surfaceCreated(h: SurfaceHolder) = onAttachSurface(h.surface)
                                            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {}
                                            override fun surfaceDestroyed(h: SurfaceHolder) = onAttachSurface(null)
                                        },
                                    )
                                }
                            },
                        )
                    }

                    // Kursor Mouse Virtual yang selalu terlihat tajam di layar HP saat mengontrol PC Windows
                    if (isWindowsTarget) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = cursorNormX * size.width
                            val cy = cursorNormY * size.height
                            val arrow = Path().apply {
                                moveTo(cx, cy)
                                lineTo(cx, cy + 28f)
                                lineTo(cx + 8f, cy + 21f)
                                lineTo(cx + 14f, cy + 31f)
                                lineTo(cx + 18f, cy + 29f)
                                lineTo(cx + 12f, cy + 19f)
                                lineTo(cx + 21f, cy + 19f)
                                close()
                            }
                            drawPath(
                                path = arrow,
                                color = Color.White,
                                style = Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                            )
                            drawPath(path = arrow, color = Color(0xFF0B57D0))
                        }
                    }
                }

                // Live Stats Overlay & Multi-Monitor / Zoom Pill di kiri atas layar landscape
                if (showStatsOverlay) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val batText = if (controllerState.batteryPercent >= 0) {
                                " • ${if (controllerState.batteryCharging) "⚡" else "🔋"}${controllerState.batteryPercent}%"
                            } else {
                                ""
                            }
                            Text(
                                text = "${controllerState.hostName}$batText • ${controllerState.rxFps} FPS • ${controllerState.pingMs ?: "-"} ms",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (useTrackpadMode) "Trackpad" else "Touch",
                                color = Color(0xFF34D399),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { useTrackpadMode = !useTrackpadMode },
                            )
                            if (controllerState.monitors.size > 1) {
                                Text(
                                    text = "M${controllerState.activeMonitorIndex + 1}/${controllerState.monitors.size}",
                                    color = Color(0xFFFBBF24),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        val nextIdx = (controllerState.activeMonitorIndex + 1) % controllerState.monitors.size
                                        onSwitchMonitor(nextIdx)
                                    },
                                )
                            }
                            Text(
                                text = "Zoom ${"%.1f".format(zoomScale)}x",
                                color = Color(0xFF93C5FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    zoomScale = if (zoomScale >= 2.2f) 1f else zoomScale + 0.5f
                                },
                            )
                            Text(
                                text = "720p",
                                color = Color(0xFF93C5FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onPreset("balanced") },
                            )
                        }
                    }
                }
                // Pill mini untuk menampilkan kembali bilah bawah saat disembunyikan
                if (!showBottomBar) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.65f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 8.dp)
                            .clickable { showBottomBar = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowUp,
                                contentDescription = "Tampilkan Menu",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text("Menu", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Bilah Navigasi Horizontal di BAWAH (bisa di-hide agar layar 100% penuh!)
            if (showBottomBar) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Tombol Hide Bottom Bar
                    IconButton(onClick = { showBottomBar = false }) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Sembunyikan Bar")
                    }
                    // Tombol Putus Merah Jelas di sisi kiri (0ms instant disconnect!)
                    Button(
                        onClick = onDisconnect,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Putus", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isEn) "Stop" else "Putus", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    IconButton(onClick = { useTrackpadMode = !useTrackpadMode }) {
                        Icon(
                            if (useTrackpadMode) Icons.Default.Mouse else Icons.Default.TouchApp,
                            contentDescription = if (useTrackpadMode) "Trackpad" else "Touch",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    if (isWindowsTarget) {
                        OutlinedButton(
                            onClick = { onGesture(InputGesturePayload("tap", cursorNormX, cursorNormY, durationMs = 40L)) },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                        ) { Text("L-Klik", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }

                        OutlinedButton(
                            onClick = { onGesture(InputGesturePayload("long_press", cursorNormX, cursorNormY, durationMs = 650L)) },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                        ) { Text("R-Klik", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) }

                        OutlinedButton(
                            onClick = { onTouch(InputTouchPayload("scroll_cur", 0, listOf(TouchPointer(0, 0f, 1f)))) },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                        ) { Text("▲", fontSize = 11.5.sp) }

                        OutlinedButton(
                            onClick = { onTouch(InputTouchPayload("scroll_cur", 0, listOf(TouchPointer(0, 0f, -1f)))) },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                        ) { Text("▼", fontSize = 11.5.sp) }
                    }

                    IconButton(onClick = { showKeyboardDialog = true }) {
                        Icon(Icons.Default.Keyboard, contentDescription = "Keyboard & Shortcut")
                    }
                    IconButton(onClick = {
                        showLocationDialog = true
                        onRequestLocation()
                    }) {
                        Icon(
                            Icons.Default.LocationOn,
                            contentDescription = "Lokasi Perangkat",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = onLockDevice) {
                        Icon(
                            Icons.Default.PhonelinkLock,
                            contentDescription = "Kunci Perangkat Jarak Jauh",
                            tint = Color(0xFFF59E0B),
                        )
                    }
                    IconButton(onClick = { showChatDialog = true }) {
                        Icon(
                            Icons.Default.Forum,
                            contentDescription = "Chat",
                            tint = if (controllerState.chatMessages.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (isWindowsTarget) {
                        // Tombol switch Layar PC <-> Kamera Webcam PC
                        OutlinedButton(
                            onClick = {
                                val next = if (controllerState.mediaSource == "camera") "screen" else "camera"
                                onSetMediaSource(next)
                            },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Icon(
                                if (controllerState.mediaSource == "camera") Icons.Default.DesktopWindows else Icons.Default.Videocam,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (controllerState.mediaSource == "camera") "Layar PC" else "Kamera PC",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        // Tombol dengar Mic Laptop
                        IconButton(onClick = { onSetMicEnabled(!controllerState.micEnabled) }) {
                            Icon(
                                if (controllerState.micEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = "Mikrofon PC",
                                tint = if (controllerState.micEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = onTogglePrivacy) {
                            Icon(
                                if (controllerState.privacyScreen) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = "Gelapkan Layar PC",
                                tint = if (controllerState.privacyScreen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = onToggleLockInput) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = "Kunci Input PC",
                                tint = if (controllerState.inputLocked) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    } else {
                        // HP -> HP: Kontrol Kamera Depan/Belakang + Flash + Mic
                        IconButton(onClick = {
                            onSwitchCamera(if (controllerState.cameraFacing == "back") "front" else "back")
                        }) {
                            Icon(
                                Icons.Default.Cameraswitch,
                                contentDescription = "Ganti Kamera",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = onToggleTorch) {
                            Icon(
                                if (controllerState.torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                contentDescription = "Senter",
                                tint = if (controllerState.torchEnabled) Color(0xFFFBBF24) else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        IconButton(onClick = { onSetMicEnabled(!controllerState.micEnabled) }) {
                            Icon(
                                if (controllerState.micEnabled) Icons.Default.Mic else Icons.Default.MicOff,
                                contentDescription = "Mikrofon HP",
                                tint = if (controllerState.micEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    IconButton(onClick = { onKey(InputKeyPayload("system", "back")) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    IconButton(onClick = { onKey(InputKeyPayload("system", "home")) }) {
                        Icon(Icons.Default.Home, contentDescription = "Home")
                    }
                    IconButton(onClick = { onKey(InputKeyPayload("system", "volume_down")) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = "Vol-")
                    }
                    IconButton(onClick = { onKey(InputKeyPayload("system", "volume_up")) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Vol+")
                    }
                    IconButton(onClick = onSendClipboard) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Clipboard")
                    }
                    IconButton(onClick = onToggleDayNight) {
                        Icon(
                            if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = if (isDarkTheme) "Siang" else "Malam",
                            tint = if (isDarkTheme) Color(0xFFFBBF24) else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (isEn) "Remote Control" else "Kontrol Perangkat", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 4.dp,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleDayNight),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                        contentDescription = if (isDarkTheme) "Mode Siang" else "Mode Malam",
                        tint = if (isDarkTheme) Color(0xFFFBBF24) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        if (controllerState.tofuMismatch) {
            TactileCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PERINGATAN KEAMANAN (TOFU)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(controllerState.errorMessage ?: "", fontSize = 13.sp)
                    Button(shape = RoundedCornerShape(999.dp), onClick = { onRevokeTofu(controllerState.hostUuid) }) {
                        Text(if (isEn) "Revoke Old Trust" else "Cabut Kepercayaan Lama")
                    }
                }
            }
        }

        // Perangkat Tersimpan (bisa ganti nama, foto profil 1:1 & hapus!)
        var ctrlEditTarget by remember { mutableStateOf<SavedDevice?>(null) }

        ctrlEditTarget?.let { target ->
            EditDeviceProfileDialog(
                target = target,
                isEn = isEn,
                onSave = { newName, newAvatar -> onUpdateSavedDeviceProfile(target.deviceId9, newName, newAvatar) },
                onDismiss = { ctrlEditTarget = null },
            )
        }

        Text(
            if (isEn) "Saved Devices (${savedDevices.size})" else "Perangkat Tersimpan (${savedDevices.size})",
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (savedDevices.isEmpty()) {
            TactileCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (isEn) "No saved devices yet. Connect via 9-digit ID below." else "Belum ada perangkat tersimpan. Hubungkan via ID 9 digit di bawah.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            savedDevices.forEach { dev ->
                val live = discoveredDevices.firstOrNull { it.id == dev.deviceId9 }
                val isOnline = onlineMap[dev.deviceId9] == true || live != null
                SavedDeviceCardItem(
                    dev = dev,
                    isOnline = isOnline,
                    isEn = isEn,
                    onConnect = {
                        if (live != null) {
                            onConnect(live.ip, live.port, "id", dev.deviceId9, null)
                        } else if (dev.lastIp.startsWith("100.")) {
                            onConnect(dev.lastIp, dev.port, "ip", dev.deviceId9, null)
                        } else {
                            onConnect("relay", 443, "relay", dev.deviceId9, null)
                        }
                    },
                    onRename = { ctrlEditTarget = dev },
                    onDelete = { onDeleteSavedDevice(dev.deviceId9) },
                )
            }
        }

        controllerState.errorMessage?.let {
            TactileCard(containerColor = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text(it, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 12.5.sp, modifier = Modifier.padding(14.dp))
            }
        }
    }
}

@Composable
private fun FilesAndHistoryMonochromeScreen(
    appState: PersistedAppState,
    hostState: HostRuntimeUiState,
    isEn: Boolean,
    onPickFile: () -> Unit,
    onCancelTransfer: (String) -> Unit,
    onRevokeClient: (String) -> Unit,
    onRevokeHost: (String) -> Unit,
    onClearHistory: () -> Unit,
    onQuickConnect: (String, Int) -> Unit,
) {
    // Full-Width Segmented Control Pill (mobile-ui-design §4)
    var segment by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = if (isEn) "Files & Activity" else "File & Riwayat",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        )

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 3.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(modifier = Modifier.padding(4.dp)) {
                listOf(
                    0 to (if (isEn) "File Transfer" else "Transfer File"),
                    1 to (if (isEn) "History & Trust" else "Riwayat & Trust"),
                ).forEach { (idx, label) ->
                    val active = segment == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable { segment = idx }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (segment == 0) {
            Button(
                onClick = onPickFile,
                enabled = hostState.connectedClientName != null,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(
                    if (hostState.connectedClientName != null) {
                        if (isEn) "Send File to ${hostState.connectedClientName}" else "Kirim File ke ${hostState.connectedClientName}"
                    } else {
                        if (isEn) "Connect a controller to send files" else "Hubungkan laptop untuk mengirim file"
                    },
                )
            }

            if (hostState.transfers.isEmpty()) {
                TactileCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        if (isEn) "No file transfers yet." else "Belum ada transfer file.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            } else {
                hostState.transfers.forEach { item ->
                    TactileCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${if (item.direction == TransferDirection.INCOMING) "↓" else "↑"} ${item.fileName}", fontWeight = FontWeight.SemiBold)
                                Text(item.status.name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            LinearProgressIndicator(
                                progress = { item.progress },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                if (item.status == TransferStatus.TRANSFERRING || item.status == TransferStatus.OFFERED) {
                                    Text(
                                        if (isEn) "Cancel" else "Batal",
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.clickable { onCancelTransfer(item.transferId) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            TactileCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isEn) "Session History" else "Riwayat Sesi", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        if (appState.history.isNotEmpty()) {
                            TextButton(onClick = onClearHistory) { Text(if (isEn) "Clear" else "Hapus") }
                        }
                    }
                    if (appState.history.isEmpty()) {
                        Text(if (isEn) "No sessions yet." else "Belum ada riwayat sesi.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        appState.history.forEach { entry ->
                            Column {
                                Text("${entry.remoteName} (${entry.direction})", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Text("${entry.remoteIp}:${entry.port} • ${entry.durationSeconds}s", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsMonochromeScreen(
    appState: PersistedAppState,
    passwordStore: SecurePasswordStore,
    cameraGranted: Boolean,
    micGranted: Boolean,
    onRequestCameraMic: () -> Unit,
    localIp: String,
    certFp: String,
    isEn: Boolean,
    onRegenerateId: () -> Unit,
    onUpdateSettings: ((com.moremta.app.data.AppSettings) -> com.moremta.app.data.AppSettings) -> Unit,
    onExportSafeLogs: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = appState.settings
    var nameDraft by remember(s.deviceName) { mutableStateOf(s.deviceName) }
    var folderDraft by remember(s.downloadSubfolder) { mutableStateOf(s.downloadSubfolder) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<AndroidUpdateInfo?>(null) }
    var showChangePinDialog by remember { mutableStateOf(false) }

    if (showChangePinDialog && s.idPinHash.isNotBlank()) {
        ChangeIdPinDialog(
            currentPinHash = s.idPinHash,
            onPinChanged = { newHash ->
                onUpdateSettings { it.copy(idPinHash = newHash) }
                Toast.makeText(context, "PIN ID 8 angka berhasil diperbarui", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showChangePinDialog = false },
        )
    }

    val overlayGranted = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(PowerManager::class.java)
    val batteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (isEn) "Settings" else "Pengaturan", fontSize = 22.sp, fontWeight = FontWeight.Bold)

        // 1. Umum
        SettingsGroupCard(if (isEn) "1. General" else "1. Umum") {
            OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it },
                label = { Text(if (isEn) "Device Name" else "Nama Perangkat") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                shape = RoundedCornerShape(999.dp),
                onClick = { onUpdateSettings { it.copy(deviceName = nameDraft.trim().ifBlank { it.deviceName }) } },
            ) { Text(if (isEn) "Save Name" else "Simpan Nama") }
            SettingSwitchRow(if (isEn) "Keep Screen On" else "Jaga Layar Menyala", s.keepScreenOnStandby) { v ->
                onUpdateSettings { it.copy(keepScreenOnStandby = v) }
            }
            SettingSwitchRow(
                if (isEn) "Hide from Recent Apps (Anti-Close)" else "Sembunyikan dari Recent Apps (Anti-Close)",
                s.hideFromRecents,
            ) { v ->
                onUpdateSettings { it.copy(hideFromRecents = v) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(if (isEn) "9-Digit Device ID" else "ID 9 Digit Perangkat", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("••• ••• ••• (Terkunci PIN)", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(shape = RoundedCornerShape(999.dp), onClick = onRegenerateId) {
                    Text(if (isEn) "Change ID" else "Ganti ID")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PIN Keamanan ID (8 Angka)", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("Wajib aktif & tidak dapat dihapus. Ubah via PIN lama atau sidik jari.", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(shape = RoundedCornerShape(999.dp), onClick = { showChangePinDialog = true }) {
                    Text("Ubah PIN")
                }
            }
        }

        // 2. Bahasa & Mode Tampilan (judul terpisah, tidak bertumpuk di Umum)
        SettingsGroupCard(if (isEn) "2. Language & Appearance" else "2. Bahasa & Mode Tampilan") {
            Text(
                text = if (isEn) "App Language" else "Bahasa Aplikasi",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("id" to "Indonesia", "en" to "English").forEach { (code, label) ->
                    PillChoice(label = label, selected = s.language == code, modifier = Modifier.weight(1f)) {
                        onUpdateSettings { it.copy(language = code) }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Text(
                text = if (isEn) "Day / Night Mode" else "Mode Siang & Malam",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "light" to (if (isEn) "Day" else "Siang"),
                    "dark" to (if (isEn) "Night" else "Malam"),
                    "system" to (if (isEn) "System" else "Sistem"),
                ).forEach { (code, label) ->
                    PillChoice(label = label, selected = s.theme == code, modifier = Modifier.weight(1f)) {
                        onUpdateSettings { it.copy(theme = code) }
                    }
                }
            }
        }

        // 3. Kualitas, Kelancaran & Folder File (1 pengaturan tunggal, rapi tanpa tombol teknis yang tidak perlu)
        SettingsGroupCard(if (isEn) "3. Quality, Smoothness & Files" else "3. Kualitas, Kelancaran & File") {
            Text(
                if (isEn) "Single setting for image quality, speed & smoothness" else "Satu pengaturan untuk kualitas gambar, kecepatan & kelancaran",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "lan_smooth" to (if (isEn) "Smooth" else "Lancar"),
                    "balanced" to (if (isEn) "Balanced" else "Seimbang"),
                    "cross_network" to (if (isEn) "Saver" else "Hemat"),
                ).forEach { (code, label) ->
                    PillChoice(
                        label = label,
                        selected = s.networkProfile == code,
                        modifier = Modifier.weight(1f),
                    ) {
                        val mappedPreset = when (code) {
                            "lan_smooth" -> "default"
                            "cross_network" -> "data_saver"
                            else -> "balanced"
                        }
                        onUpdateSettings { it.copy(networkProfile = code, videoPreset = mappedPreset) }
                    }
                }
            }
            SettingSwitchRow(
                if (isEn) "Show WSS / FPS / Ping statistics" else "Tampilkan statistik WSS / FPS / Ping",
                s.showPerformanceMetrics,
            ) { v ->
                onUpdateSettings { it.copy(showPerformanceMetrics = v) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            OutlinedTextField(
                value = folderDraft,
                onValueChange = { folderDraft = it },
                label = { Text(if (isEn) "Received Files Folder (Download/...)" else "Folder File Masuk (Download/...)") },
                placeholder = { Text("Moremta") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                shape = RoundedCornerShape(999.dp),
                onClick = {
                    val clean = folderDraft.trim().ifBlank { "Moremta" }
                    folderDraft = clean
                    onUpdateSettings { it.copy(downloadSubfolder = clean) }
                    HostSessionManager.updateDownloadFolder(context, clean)
                    Toast.makeText(context, "Folder simpan: Download/$clean", Toast.LENGTH_SHORT).show()
                },
            ) { Text(if (isEn) "Save Folder" else "Simpan Folder") }
            SettingSwitchRow(if (isEn) "Auto-accept trusted files" else "Terima otomatis file masuk", s.autoAcceptTrustedFiles) { v ->
                onUpdateSettings { it.copy(autoAcceptTrustedFiles = v) }
            }
        }

        // 4. Pembaruan Aplikasi (GitHub Release) — Tombol khusus warna Hijau
        SettingsGroupCard(if (isEn) "4. App Updates (GitHub)" else "4. Pembaruan Aplikasi (GitHub)") {
            Text("Versi saat ini: v${BuildConfig.VERSION_NAME}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(
                enabled = !checkingUpdate,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF059669),
                    contentColor = Color.White,
                ),
                onClick = {
                    checkingUpdate = true
                    scope.launch {
                        updateInfo = GitHubUpdater.checkLatestRelease(BuildConfig.VERSION_NAME)
                        checkingUpdate = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (checkingUpdate) (if (isEn) "Checking GitHub..." else "Memeriksa GitHub...") else (if (isEn) "Check for Updates" else "Cek Pembaruan"))
            }
            updateInfo?.let { info ->
                if (!info.ok) {
                    Text(info.errorMessage ?: "Gagal cek update", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                } else if (info.hasUpdate && info.downloadUrl != null) {
                    Text(
                        if (isEn) "New version available: v${info.latestVersion}" else "Tersedia versi baru: v${info.latestVersion}",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.5.sp,
                    )
                    OutlinedButton(
                        shape = RoundedCornerShape(999.dp),
                        onClick = {
                            val ok = GitHubUpdater.enqueueApkDownload(context, info.downloadUrl, info.assetName ?: "Moremta.apk")
                            Toast.makeText(
                                context,
                                if (ok) "Mengunduh ${info.assetName} ke folder Download..." else "Gagal memulai unduhan",
                                Toast.LENGTH_LONG,
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (isEn) "Download Update (.apk)" else "Unduh Pembaruan (.apk)")
                    }
                } else {
                    Text(
                        if (isEn) "You are on the latest version (v${info.latestVersion})." else "Aplikasi sudah versi terbaru (v${info.latestVersion}).",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // 5. Wizard Izin & Diagnosa
        val locationGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val bgLocationGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        } else {
            locationGranted
        }
        val deviceAdminActive = DeviceTelemetryHelper.isDeviceAdminActive(context)
        SettingsGroupCard(if (isEn) "5. Permissions & Diagnostics" else "5. Wizard Izin & Diagnosa") {
            PermissionRow(if (isEn) "Camera Permission" else "Izin Kamera (Depan & Belakang)", cameraGranted, onRequestCameraMic)
            PermissionRow(if (isEn) "Microphone Permission" else "Izin Mikrofon", micGranted, onRequestCameraMic)
            PermissionRow(if (isEn) "GPS Location Permission" else "Izin Lokasi GPS Akurat", locationGranted, onRequestCameraMic)
            PermissionRow("Lokasi Latar Belakang (Sepanjang Waktu)", bgLocationGranted) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                    )
                }
            }
            PermissionRow(if (isEn) "Remote Lock (Device Admin)" else "Admin Perangkat (Kunci Jarak Jauh)", deviceAdminActive) {
                val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                    putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, MoremtaDeviceAdminReceiver.componentName(context))
                    putExtra(
                        DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Diperlukan agar Anda dapat mengunci layar HP ini dari jarak jauh lewat Moremta.",
                    )
                }
                runCatching { context.startActivity(intent) }
            }
            PermissionRow(if (isEn) "Overlay Popup" else "Izin Overlay Popup", overlayGranted) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }
            PermissionRow(if (isEn) "Ignore Battery Optimization" else "Bebas Optimasi Baterai", batteryIgnored) {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            }
            PermissionRow(if (isEn) "AutoStart / Background Keep-Alive" else "Mulai Otomatis (Autostart Xiaomi/HP)", false) {
                val miuiIntent = Intent().apply {
                    setClassName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity",
                    )
                }
                val ok = runCatching { context.startActivity(miuiIntent) }.isSuccess
                if (!ok) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Text("Info Aplikasi", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("Moremta v${BuildConfig.VERSION_NAME}", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Text("Dikembangkan oleh Herta Devlabs", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Pengembang: Hamdani", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("IP Lokal: $localIp:${s.tcpPort}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("TLS SHA-256: ${certFp.take(28)}...", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(shape = RoundedCornerShape(999.dp), onClick = onExportSafeLogs, modifier = Modifier.fillMaxWidth()) {
                Text(if (isEn) "Copy Safe Diagnostic Logs" else "Salin Log Diagnosa Aman")
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(title: String, content: @Composable () -> Unit) {
    TactileCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            content()
        }
    }
}

@Composable
private fun PillChoice(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.clip(RoundedCornerShape(999.dp)).clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        )
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onOpen: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                Icons.Default.CheckCircle,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else Color(0xFFB0B0B8),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(label, fontSize = 13.5.sp)
        }
        TextButton(onClick = onOpen) {
            Text(if (granted) "OK" else "Atur")
        }
    }
}

@Composable
private fun SavedDeviceCardItem(
    dev: SavedDevice,
    isOnline: Boolean,
    isEn: Boolean,
    onConnect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    TactileCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DeviceAvatarView(avatar = dev.avatar, platform = dev.platform, sizeDp = 44)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = dev.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isOnline) Color(0xFF059669).copy(alpha = 0.16f) else Color(0xFFDC2626).copy(alpha = 0.16f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isOnline) Color(0xFF10B981) else Color(0xFFEF4444)),
                                )
                                Text(
                                    text = if (isOnline) "Online" else "Offline",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isOnline) Color(0xFF10B981) else Color(0xFFEF4444),
                                )
                            }
                        }
                    }
                    Text(
                        text = "ID ${CryptoUtils.formatDeviceId9(dev.deviceId9)}",
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    shape = RoundedCornerShape(999.dp),
                    onClick = onConnect,
                    modifier = Modifier.weight(1f).height(40.dp),
                ) {
                    Text(if (isEn) "Connect" else "Sambung", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    onClick = onRename,
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Ganti Nama", modifier = Modifier.size(16.dp))
                }
                OutlinedButton(
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    onClick = onDelete,
                    modifier = Modifier.height(40.dp),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun formatTypingId9(raw: String): String {
    val digits = raw.filter { it.isDigit() }.take(9)
    return when {
        digits.length <= 3 -> digits
        digits.length <= 6 -> "${digits.substring(0, 3)} ${digits.substring(3)}"
        else -> "${digits.substring(0, 3)} ${digits.substring(3, 6)} ${digits.substring(6)}"
    }
}

private fun copyText(context: Context, text: String, label: String) {
    val cm = context.getSystemService(ClipboardManager::class.java)
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label disalin", Toast.LENGTH_SHORT).show()
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.2f MB", mb)
}

private fun copyUriToTempFile(context: Context, uri: Uri): Pair<File, String>? {
    return runCatching {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        var name = "file_${System.currentTimeMillis()}"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) name = c.getString(idx) ?: name
            }
        }
        val outDir = File(context.cacheDir, "outgoing_files").apply { mkdirs() }
        val outFile = File(outDir, name)
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(outFile).use { output -> input.copyTo(output) }
        }
        outFile to mime
    }.getOrNull()
}
