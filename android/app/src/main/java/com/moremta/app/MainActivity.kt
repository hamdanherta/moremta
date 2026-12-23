package com.moremta.app

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.moremta.app.capture.HostForegroundService
import com.moremta.app.capture.HostRuntimeState
import com.moremta.app.capture.HostRuntimeUiState
import com.moremta.app.capture.HostSessionManager
import com.moremta.app.controller.AndroidRemoteClient
import com.moremta.app.controller.ControllerConnStatus
import com.moremta.app.controller.ControllerSessionState
import com.moremta.app.data.MoremtaStore
import com.moremta.app.data.PersistedAppState
import com.moremta.app.discovery.DiscoveredDevice
import com.moremta.app.discovery.LanDiscoveryManager
import com.moremta.app.input.MoremtaAccessibilityService
import com.moremta.app.protocol.InputGesturePayload
import com.moremta.app.protocol.InputKeyPayload
import com.moremta.app.protocol.ProtocolConstants
import com.moremta.app.security.CryptoUtils
import com.moremta.app.security.QrConnectPayload
import com.moremta.app.security.QrPayloadCodec
import com.moremta.app.security.SecurePasswordStore
import com.moremta.app.security.TlsCertificateManager
import com.moremta.app.transfer.TransferDirection
import com.moremta.app.transfer.TransferStatus
import java.io.File
import java.io.FileOutputStream

private val MoremtaLightColors = lightColorScheme(
    primary = Color(0xFF0071E3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F0FF),
    secondary = Color(0xFF16803C),
    background = Color(0xFFF5F5F7),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEBEDF0),
    onSurface = Color(0xFF1D1D1F),
    onSurfaceVariant = Color(0xFF6E6E73),
    outline = Color(0x1F0F172A),
)

private val MoremtaDarkColors = darkColorScheme(
    primary = Color(0xFF2997FF),
    onPrimary = Color(0xFF061B31),
    primaryContainer = Color(0xFF122C47),
    secondary = Color(0xFF30D158),
    background = Color(0xFF0C0D10),
    surface = Color(0xFF16181D),
    surfaceVariant = Color(0xFF22252D),
    onSurface = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFF98989D),
    outline = Color(0x1FFFFFFF),
)

class MainActivity : ComponentActivity() {
    private lateinit var store: MoremtaStore
    private lateinit var passwordStore: SecurePasswordStore
    private lateinit var remoteClient: AndroidRemoteClient
    private lateinit var discoveryScanner: LanDiscoveryManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = MoremtaStore(filesDir)
        passwordStore = SecurePasswordStore(filesDir)
        remoteClient = AndroidRemoteClient(store)
        discoveryScanner = LanDiscoveryManager(this, store.state.value.settings.udpDiscoveryPort)
        // Langsung aktifkan mode Standby WSS + Discovery begitu aplikasi dibuka!
        HostSessionManager.ensureStandbyListening(this)

        setContent {
            val appState by store.state.collectAsState()
            val darkTheme = when (appState.settings.theme) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }

            LaunchedEffect(appState.settings.keepScreenOnStandby) {
                if (appState.settings.keepScreenOnStandby) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            MaterialTheme(colorScheme = if (darkTheme) MoremtaDarkColors else MoremtaLightColors) {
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
    }

    override fun onDestroy() {
        remoteClient.destroy()
        discoveryScanner.destroy()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    val a11yActive by MoremtaAccessibilityService.isConnected.collectAsState()

    val isEn = appState.settings.language == "en"
    var selectedTab by remember { mutableIntStateOf(0) }
    var showQrDialog by remember { mutableStateOf(false) }
    var certFingerprint by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val fp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                TlsCertificateManager.getOrCreateIdentity(context.filesDir, appState.settings.deviceName).fingerprintSha256Hex
            }.getOrDefault("")
        }
        certFingerprint = fp
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val intent = HostForegroundService.createStartIntent(
                context = context,
                resultCode = result.resultCode,
                resultData = result.data!!,
                port = appState.settings.tcpPort,
            )
            ContextCompat.startForegroundService(context, intent)
        } else {
            HostRuntimeState.respondAuth(false)
            Toast.makeText(
                context,
                if (isEn) "Screen capture permission denied." else "Izin tangkap layar ditolak.",
                Toast.LENGTH_SHORT,
            ).show()
        }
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
        if (selectedTab == 1) {
            discoveryScanner.startScanning(
                senderId = appState.deviceId9,
                enableMdns = appState.settings.enableMdns,
                enableUdp = appState.settings.enableUdpFallback,
            )
        } else {
            discoveryScanner.stopScanning()
        }
    }

    // Popup Terima/Tolak Koneksi Masuk (Fase 2)
    hostState.pendingAuth?.let { prompt ->
        AlertDialog(
            onDismissRequest = { HostRuntimeState.respondAuth(false) },
            icon = { Icon(Icons.Default.Security, contentDescription = null) },
            title = {
                Text(if (isEn) "Incoming Connection Request" else "Permintaan Koneksi Masuk")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${prompt.clientName} (${prompt.clientIp})")
                    if (prompt.requireSas) {
                        Text(
                            text = if (isEn) "Verify 6-digit SAS code matches Controller:" else "Pastikan kode SAS 6 digit ini sama dengan di Controller:",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = CryptoUtils.formatSasCode(prompt.sasCode),
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (HostSessionManager.isCaptureAttached) {
                        HostRuntimeState.respondAuth(true)
                    } else {
                        val pm = context.getSystemService(MediaProjectionManager::class.java)
                        if (pm != null) {
                            projectionLauncher.launch(pm.createScreenCaptureIntent())
                        } else {
                            HostRuntimeState.respondAuth(true)
                        }
                    }
                }) {
                    Text(if (isEn) "Accept" else "Terima")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { HostRuntimeState.respondAuth(false) }) {
                    Text(if (isEn) "Reject" else "Tolak")
                }
            },
        )
    }

    // Popup Terima/Tolak Transfer File Masuk (Fase 4)
    hostState.pendingFileOffer?.let { offerPrompt ->
        AlertDialog(
            onDismissRequest = { HostRuntimeState.respondFileOffer(false) },
            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
            title = { Text(if (isEn) "Incoming File Transfer" else "Terima File Masuk?") },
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
                Button(onClick = { HostRuntimeState.respondFileOffer(true) }) {
                    Text(if (isEn) "Save File" else "Terima File")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { HostRuntimeState.respondFileOffer(false) }) {
                    Text(if (isEn) "Decline" else "Tolak")
                }
            },
        )
    }

    // Dialog QR Code Host (Fase 6 — tanpa password)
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
            title = { Text("QR Code Moremta") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        bitmap = qrBmp.asImageBitmap(),
                        contentDescription = "QR Code",
                        modifier = Modifier
                            .size(220.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(8.dp),
                    )
                    Text(
                        text = CryptoUtils.formatDeviceId9(appState.deviceId9),
                        style = MaterialTheme.typography.titleLarge,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (isEn) "QR verifies TLS fingerprint automatically (never contains password)." else "QR memverifikasi sertifikat TLS otomatis (tidak pernah berisi password).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copyText(context, qrUri, "URI QR")
                }) {
                    Text(if (isEn) "Copy QR URI" else "Salin URI QR")
                }
            },
            dismissButton = {
                Button(onClick = { showQrDialog = false }) {
                    Text(if (isEn) "Close" else "Tutup")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Moremta", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (hostState.isRunning) {
                                "Host WSS • ${hostState.localIp}:${hostState.port}"
                            } else {
                                "LAN Remote Control • v${BuildConfig.VERSION_NAME}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showQrDialog = true }) {
                        Icon(Icons.Default.QrCode2, contentDescription = "QR Code")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Cast, contentDescription = null) },
                    label = { Text("Host") },
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.PhoneAndroid, contentDescription = null) },
                    label = { Text(if (isEn) "Control" else "Kontrol") },
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                    label = { Text("File") },
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                    label = { Text(if (isEn) "History" else "Riwayat") },
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text(if (isEn) "Settings" else "Setelan") },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "MoremtaTabCrossfade",
            ) { currentTab ->
                when (currentTab) {
                0 -> HostTab(
                    appState = appState,
                    hostState = hostState,
                    a11yActive = a11yActive,
                    isEn = isEn,
                    onNewId = {
                        val newId = store.regenerateDeviceId9()
                        HostSessionManager.updateAdvertisedId(context, newId)
                    },
                    onCopyId = { copyText(context, appState.deviceId9, "ID Moremta") },
                    onShowQr = { showQrDialog = true },
                    onToggleViewOnly = { enabled ->
                        store.updateSettings { it.copy(viewOnlyDefault = enabled) }
                    },
                    onStartHost = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        val pm = context.getSystemService(MediaProjectionManager::class.java)
                        if (pm != null) {
                            projectionLauncher.launch(pm.createScreenCaptureIntent())
                        }
                    },
                    onStopHost = {
                        context.startService(HostForegroundService.createStopIntent(context))
                    },
                    onOpenA11y = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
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
                )

                1 -> ControllerTab(
                    controllerState = controllerState,
                    discoveredDevices = discoveredDevices,
                    isEn = isEn,
                    onConnect = { ip, port, method, targetId, qrFp ->
                        remoteClient.connect(ip, port, method, targetId, qrFp)
                    },
                    onSubmitAuth = { mode, pwd, remember ->
                        remoteClient.submitAuth(mode, pwd, remember)
                    },
                    onRevokeTofu = { hostUuid ->
                        store.revokeTrustedHost(hostUuid)
                        remoteClient.disconnect()
                    },
                    onAttachSurface = { remoteClient.attachSurface(it) },
                    onGesture = { remoteClient.sendGesture(it) },
                    onKey = { remoteClient.sendKey(it) },
                    onSendClipboard = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (text.isNotBlank()) remoteClient.sendClipboard(text)
                    },
                    onPreset = { remoteClient.requestPreset(it) },
                    onDisconnect = { remoteClient.disconnect() },
                )

                2 -> FileTransferTab(
                    hostState = hostState,
                    isEn = isEn,
                    onPickFile = { filePickerLauncher.launch("*/*") },
                    onCancel = { HostRuntimeState.cancelTransfer(it) },
                )

                3 -> HistoryAndTrustTab(
                    appState = appState,
                    isEn = isEn,
                    onRevokeClient = { store.revokeTrustedClient(it) },
                    onRevokeHost = { store.revokeTrustedHost(it) },
                    onClearHistory = { store.clearHistory() },
                    onQuickConnect = { ip, port ->
                        selectedTab = 1
                        remoteClient.connect(ip, port, "ip", null, null)
                    },
                )

                4 -> SettingsTab(
                    appState = appState,
                    passwordStore = passwordStore,
                    a11yActive = a11yActive,
                    localIp = hostState.localIp,
                    certFp = certFingerprint,
                    isEn = isEn,
                    onUpdateSettings = { store.updateSettings(it) },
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
private fun HostTab(
    appState: PersistedAppState,
    hostState: HostRuntimeUiState,
    a11yActive: Boolean,
    isEn: Boolean,
    onNewId: () -> Unit,
    onCopyId: () -> Unit,
    onShowQr: () -> Unit,
    onToggleViewOnly: (Boolean) -> Unit,
    onStartHost: () -> Unit,
    onStopHost: () -> Unit,
    onOpenA11y: () -> Unit,
    onSendClipboard: () -> Unit,
    onPickFileToSend: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Kartu ID 9 Digit (Apple-style optical typography & tactile buttons)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isEn) "YOUR DEVICE ID (LOCAL LAN)" else "ID PERANGKAT INI (LAN LOKAL)",
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 0.6.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = CryptoUtils.formatDeviceId9(appState.deviceId9),
                    style = MaterialTheme.typography.headlineLarge,
                    letterSpacing = (-0.5).sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "IP LAN: ${hostState.localIp.ifBlank { "-" }}:${appState.settings.tcpPort}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val copyInteraction = remember { MutableInteractionSource() }
                    val copyPressed by copyInteraction.collectIsPressedAsState()
                    val copyScale by animateFloatAsState(
                        if (copyPressed) 0.96f else 1f,
                        spring(dampingRatio = 1.0f, stiffness = 900f),
                        label = "copyScale",
                    )
                    OutlinedButton(
                        onClick = onCopyId,
                        interactionSource = copyInteraction,
                        modifier = Modifier.weight(1f).scale(copyScale),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isEn) "Copy" else "Salin", maxLines = 1, softWrap = false)
                    }

                    val newIdInteraction = remember { MutableInteractionSource() }
                    val newIdPressed by newIdInteraction.collectIsPressedAsState()
                    val newIdScale by animateFloatAsState(
                        if (newIdPressed) 0.96f else 1f,
                        spring(dampingRatio = 1.0f, stiffness = 900f),
                        label = "newIdScale",
                    )
                    OutlinedButton(
                        onClick = onNewId,
                        interactionSource = newIdInteraction,
                        modifier = Modifier.weight(1.1f).scale(newIdScale),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (isEn) "New ID" else "ID Baru", maxLines = 1, softWrap = false)
                    }

                    val qrInteraction = remember { MutableInteractionSource() }
                    val qrPressed by qrInteraction.collectIsPressedAsState()
                    val qrScale by animateFloatAsState(
                        if (qrPressed) 0.96f else 1f,
                        spring(dampingRatio = 1.0f, stiffness = 900f),
                        label = "qrScale",
                    )
                    OutlinedButton(
                        onClick = onShowQr,
                        interactionSource = qrInteraction,
                        modifier = Modifier.weight(0.85f).scale(qrScale),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("QR", maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // Status Aksesibilitas
        if (!a11yActive) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isEn) "Accessibility Service Disabled" else "Layanan Aksesibilitas Belum Aktif",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        text = if (isEn) {
                            "Required for remote touch & navigation. On Android 13+ sideloaded APKs: App Info -> 3-dots -> Allow restricted settings."
                        } else {
                            "Diperlukan untuk sentuhan & navigasi remote. Untuk APK sideload Android 13+: Info Aplikasi -> titik tiga -> Izinkan pengaturan terbatas."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Button(onClick = onOpenA11y) {
                        Text(if (isEn) "Open Accessibility Settings" else "Buka Pengaturan Aksesibilitas")
                    }
                }
            }
        }

        // Kartu Kontrol Host
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (isEn) "View-Only Mode" else "Mode Lihat Saja", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (isEn) "Block all remote touch & keyboard input" else "Blokir semua sentuhan & ketikan remote",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = appState.settings.viewOnlyDefault, onCheckedChange = onToggleViewOnly)
                }

                HorizontalDivider()

                Text(hostState.statusMessage, style = MaterialTheme.typography.bodyMedium)
                hostState.errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                if (hostState.isRunning) {
                    Text(
                        "Video: ${hostState.videoResolution} (${hostState.videoPreset}) • Mode: ${hostState.captureMode} • Frame: ${hostState.framesSent}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        "Input terakhir: ${hostState.lastTapSummary}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    hostState.lastClipboardNotice?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }

                if (hostState.isRunning) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onSendClipboard, modifier = Modifier.weight(1f)) {
                            Text(if (isEn) "Send Clipboard" else "Kirim Clipboard")
                        }
                        OutlinedButton(onClick = onPickFileToSend, modifier = Modifier.weight(1f)) {
                            Text(if (isEn) "Send File" else "Kirim File")
                        }
                    }
                    Button(
                        onClick = onStopHost,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(if (isEn) "Stop Host Session" else "Hentikan Sesi Host")
                    }
                } else {
                    val startInteraction = remember { MutableInteractionSource() }
                    val startPressed by startInteraction.collectIsPressedAsState()
                    val startScale by animateFloatAsState(
                        if (startPressed) 0.97f else 1f,
                        spring(dampingRatio = 1.0f, stiffness = 900f),
                        label = "startScale",
                    )
                    Button(
                        onClick = onStartHost,
                        interactionSource = startInteraction,
                        modifier = Modifier.fillMaxWidth().height(48.dp).scale(startScale),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text(
                            if (isEn) "Start Screen Host (TLS / WSS)" else "Mulai Bagikan Layar (TLS / WSS)",
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControllerTab(
    controllerState: ControllerSessionState,
    discoveredDevices: List<DiscoveredDevice>,
    isEn: Boolean,
    onConnect: (ip: String, port: Int, method: String, targetId: String?, qrFp: String?) -> Unit,
    onSubmitAuth: (mode: String, password: String?, remember: Boolean) -> Unit,
    onRevokeTofu: (hostUuid: String) -> Unit,
    onAttachSurface: (android.view.Surface?) -> Unit,
    onGesture: (InputGesturePayload) -> Unit,
    onKey: (InputKeyPayload) -> Unit,
    onSendClipboard: () -> Unit,
    onPreset: (String) -> Unit,
    onDisconnect: () -> Unit,
) {
    var manualIp by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf(ProtocolConstants.DEFAULT_PORT.toString()) }
    var qrInput by remember { mutableStateOf("") }
    var authPassword by remember { mutableStateOf("") }
    var rememberDevice by remember { mutableStateOf(true) }
    var textInput by remember { mutableStateOf("") }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    if (controllerState.status == ControllerConnStatus.CONNECTED) {
        Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${controllerState.hostName} • ${controllerState.pingMs ?: "-"} ms",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onPreset("balanced") }) { Text("720p") }
                    TextButton(onClick = { onPreset("data_saver") }) { Text("540p") }
                    TextButton(onClick = onDisconnect) {
                        Text(if (isEn) "Disconnect" else "Putus", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Remote Screen Surface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .onSizeChanged { viewSize = it }
                    .pointerInput(viewSize) {
                        detectTapGestures(
                            onTap = { pos ->
                                if (viewSize.width > 0 && viewSize.height > 0) {
                                    onGesture(
                                        InputGesturePayload(
                                            gesture = "tap",
                                            x1 = pos.x / viewSize.width,
                                            y1 = pos.y / viewSize.height,
                                            durationMs = 50L,
                                        ),
                                    )
                                }
                            },
                            onLongPress = { pos ->
                                if (viewSize.width > 0 && viewSize.height > 0) {
                                    onGesture(
                                        InputGesturePayload(
                                            gesture = "long_press",
                                            x1 = pos.x / viewSize.width,
                                            y1 = pos.y / viewSize.height,
                                            durationMs = 650L,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                    .pointerInput(viewSize) {
                        var start = Offset.Zero
                        var end = Offset.Zero
                        detectDragGestures(
                            onDragStart = { start = it; end = it },
                            onDrag = { change, _ -> end = change.position },
                            onDragEnd = {
                                if (viewSize.width > 0 && viewSize.height > 0) {
                                    onGesture(
                                        InputGesturePayload(
                                            gesture = "swipe",
                                            x1 = start.x / viewSize.width,
                                            y1 = start.y / viewSize.height,
                                            x2 = end.x / viewSize.width,
                                            y2 = end.y / viewSize.height,
                                            durationMs = 220L,
                                        ),
                                    )
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                val aspect = if (controllerState.videoWidth > 0 && controllerState.videoHeight > 0) {
                    controllerState.videoWidth.toFloat() / controllerState.videoHeight.toFloat()
                } else {
                    9f / 16f
                }
                if (controllerState.emergencyBitmap != null) {
                    Image(
                        bitmap = controllerState.emergencyBitmap.asImageBitmap(),
                        contentDescription = "Emergency Screen",
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    AndroidView(
                        modifier = Modifier.aspectRatio(aspect),
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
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
            }

            // Input teks + clipboard
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    placeholder = { Text(if (isEn) "Type text to send..." else "Ketik teks ke HP...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    if (textInput.isNotEmpty()) {
                        onKey(InputKeyPayload(kind = "text", text = textInput))
                        textInput = ""
                    }
                }) { Text(if (isEn) "Send" else "Kirim") }
            }

            // Bar navigasi Android
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton(onClick = { onKey(InputKeyPayload(kind = "system", action = "back")) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                IconButton(onClick = { onKey(InputKeyPayload(kind = "system", action = "home")) }) {
                    Icon(Icons.Default.Home, contentDescription = "Home")
                }
                IconButton(onClick = { onKey(InputKeyPayload(kind = "system", action = "volume_down")) }) {
                    Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = "Vol-")
                }
                IconButton(onClick = { onKey(InputKeyPayload(kind = "system", action = "volume_up")) }) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Vol+")
                }
                IconButton(onClick = { onKey(InputKeyPayload(kind = "system", action = "lock_screen")) }) {
                    Icon(Icons.Default.Lock, contentDescription = "Lock")
                }
                TextButton(onClick = onSendClipboard) { Text("Clip") }
            }
        }
        return
    }

    // Halaman Pilih Host & Autentikasi
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (controllerState.tofuMismatch) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PERINGATAN KEAMANAN (TOFU)", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(controllerState.errorMessage ?: "", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { onRevokeTofu(controllerState.hostUuid) }) {
                        Text(if (isEn) "Revoke Old Trust & Retry" else "Cabut Kepercayaan Lama")
                    }
                }
            }
        }

        if (controllerState.status == ControllerConnStatus.AWAITING_SAS_OR_AUTH) {
            Card(
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Verifikasi ${controllerState.hostName}", fontWeight = FontWeight.Bold)
                    if (controllerState.requireSas) {
                        Text(
                            if (isEn) "Match this 6-digit SAS code on the Host:" else "Cocokkan kode SAS 6 digit ini dengan layar Host:",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            controllerState.sasCode,
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (controllerState.supportedModes.contains("password")) {
                        OutlinedTextField(
                            value = authPassword,
                            onValueChange = { authPassword = it },
                            label = { Text("Password Host") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = rememberDevice, onCheckedChange = { rememberDevice = it })
                        Spacer(Modifier.width(8.dp))
                        Text(if (isEn) "Remember this device" else "Ingat perangkat ini")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (controllerState.supportedModes.contains("password")) {
                            Button(onClick = { onSubmitAuth("password", authPassword, rememberDevice) }) {
                                Text(if (isEn) "Login with Password" else "Masuk Password")
                            }
                        }
                        if (controllerState.supportedModes.contains("accept_reject")) {
                            OutlinedButton(onClick = { onSubmitAuth("accept_reject", null, rememberDevice) }) {
                                Text(if (isEn) "Ask Host to Accept" else "Minta Persetujuan")
                            }
                        }
                    }
                }
            }
        }

        // Perangkat ditemukan di LAN (mDNS + UDP)
        Text(
            if (isEn) "Devices on Local Network (${discoveredDevices.size})" else "Perangkat di Jaringan Lokal (${discoveredDevices.size})",
            fontWeight = FontWeight.Bold,
        )
        if (discoveredDevices.isEmpty()) {
            Text(
                if (isEn) "Scanning mDNS & UDP 47801..." else "Memindai perangkat via mDNS & UDP 47801...",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            discoveredDevices.forEach { dev ->
                Card(
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                "ID ${CryptoUtils.formatDeviceId9(dev.id)} • ${dev.ip}:${dev.port} (${dev.source})",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        Button(
                            enabled = !dev.busy,
                            onClick = { onConnect(dev.ip, dev.port, "id", dev.id, null) },
                        ) {
                            Text(if (dev.busy) (if (isEn) "Busy" else "Sibuk") else (if (isEn) "Connect" else "Hubungkan"))
                        }
                    }
                }
            }
        }

        // Koneksi Manual IP / URI QR
        Card(
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp)),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (isEn) "Connect via IP or QR URI" else "Sambung Manual via IP atau URI QR", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = manualIp,
                        onValueChange = { manualIp = it },
                        label = { Text("IP LAN") },
                        singleLine = true,
                        modifier = Modifier.weight(2f),
                    )
                    OutlinedTextField(
                        value = manualPort,
                        onValueChange = { manualPort = it },
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Button(
                    onClick = {
                        val p = manualPort.toIntOrNull() ?: ProtocolConstants.DEFAULT_PORT
                        if (manualIp.isNotBlank()) onConnect(manualIp.trim(), p, "ip", null, null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (isEn) "Connect via IP (WSS)" else "Hubungkan via IP (WSS)")
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = qrInput,
                    onValueChange = { qrInput = it },
                    label = { Text("moremta://connect?...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        val parsed = QrPayloadCodec.decode(qrInput)
                        if (parsed != null) {
                            onConnect(parsed.ip, parsed.port, "qr", parsed.id, parsed.fp)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (isEn) "Connect using QR URI" else "Hubungkan dari URI QR")
                }

                controllerState.errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun FileTransferTab(
    hostState: HostRuntimeUiState,
    isEn: Boolean,
    onPickFile: () -> Unit,
    onCancel: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Button(
            onClick = onPickFile,
            enabled = hostState.connectedClientName != null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (hostState.connectedClientName != null) {
                    if (isEn) "Send File to ${hostState.connectedClientName}" else "Kirim File ke ${hostState.connectedClientName}"
                } else {
                    if (isEn) "Connect a controller to send files" else "Hubungkan controller untuk mengirim file"
                },
            )
        }

        if (hostState.transfers.isEmpty()) {
            Text(
                if (isEn) "No file transfers yet." else "Belum ada riwayat transfer file.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            hostState.transfers.forEach { item ->
                Card(
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${if (item.direction == TransferDirection.INCOMING) "↓" else "↑"} ${item.fileName}",
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(item.status.name, style = MaterialTheme.typography.labelSmall)
                        }
                        LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (item.status == TransferStatus.TRANSFERRING || item.status == TransferStatus.OFFERED) {
                            TextButton(onClick = { onCancel(item.transferId) }) {
                                Text(if (isEn) "Cancel" else "Batal", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryAndTrustTab(
    appState: PersistedAppState,
    isEn: Boolean,
    onRevokeClient: (String) -> Unit,
    onRevokeHost: (String) -> Unit,
    onClearHistory: () -> Unit,
    onQuickConnect: (String, Int) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(if (isEn) "Trusted Controllers (Host)" else "Controller Tepercaya (Host)", fontWeight = FontWeight.Bold)
        if (appState.trustedClients.isEmpty()) {
            Text(if (isEn) "None" else "Belum ada.", style = MaterialTheme.typography.bodySmall)
        } else {
            appState.trustedClients.forEach { c ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(c.clientName, fontWeight = FontWeight.SemiBold)
                            Text(c.platform, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onRevokeClient(c.clientId) }) {
                            Text(if (isEn) "Revoke" else "Cabut", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Text(if (isEn) "Trusted Hosts (TOFU)" else "Host Tepercaya (TOFU)", fontWeight = FontWeight.Bold)
        if (appState.trustedHosts.isEmpty()) {
            Text(if (isEn) "None" else "Belum ada.", style = MaterialTheme.typography.bodySmall)
        } else {
            appState.trustedHosts.forEach { h ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(h.hostName, fontWeight = FontWeight.SemiBold)
                            Text("${h.lastIp}:${h.port} • fp ${h.certFingerprint.take(12)}...", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { onQuickConnect(h.lastIp, h.port) }) { Text(if (isEn) "Connect" else "Sambung") }
                        TextButton(onClick = { onRevokeHost(h.hostUuid) }) {
                            Text(if (isEn) "Revoke" else "Cabut", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        HorizontalDivider()
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (isEn) "Connection History" else "Riwayat Koneksi", fontWeight = FontWeight.Bold)
            if (appState.history.isNotEmpty()) {
                TextButton(onClick = onClearHistory) { Text(if (isEn) "Clear" else "Bersihkan") }
            }
        }
        appState.history.forEach { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("${entry.remoteName} (${entry.direction})", fontWeight = FontWeight.SemiBold)
                    Text("${entry.remoteIp}:${entry.port} • ${entry.durationSeconds}s • ${entry.status}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    appState: PersistedAppState,
    passwordStore: SecurePasswordStore,
    a11yActive: Boolean,
    localIp: String,
    certFp: String,
    isEn: Boolean,
    onUpdateSettings: ((com.moremta.app.data.AppSettings) -> com.moremta.app.data.AppSettings) -> Unit,
    onExportSafeLogs: () -> Unit,
) {
    val context = LocalContext.current
    val s = appState.settings
    var nameDraft by remember(s.deviceName) { mutableStateOf(s.deviceName) }
    var portDraft by remember(s.tcpPort) { mutableStateOf(s.tcpPort.toString()) }
    var newPassword by remember { mutableStateOf("") }
    var hasPwd by remember { mutableStateOf(passwordStore.hasPassword()) }

    val overlayGranted = Settings.canDrawOverlays(context)
    val pm = context.getSystemService(PowerManager::class.java)
    val batteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Umum
        SettingsSection(if (isEn) "1. General" else "1. Umum") {
            OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it },
                label = { Text(if (isEn) "Device Name" else "Nama Perangkat") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { onUpdateSettings { it.copy(deviceName = nameDraft.trim().ifBlank { it.deviceName }) } }) {
                Text(if (isEn) "Save Name" else "Simpan Nama")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("id" to "Indonesia", "en" to "English").forEach { (code, label) ->
                    OutlinedButton(
                        onClick = { onUpdateSettings { it.copy(language = code) } },
                        colors = if (s.language == code) ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else ButtonDefaults.outlinedButtonColors(),
                    ) { Text(label) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to (if (isEn) "System" else "Sistem"), "light" to (if (isEn) "Light" else "Terang"), "dark" to (if (isEn) "Dark" else "Gelap")).forEach { (code, label) ->
                    OutlinedButton(
                        onClick = { onUpdateSettings { it.copy(theme = code) } },
                        colors = if (s.theme == code) ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else ButtonDefaults.outlinedButtonColors(),
                    ) { Text(label) }
                }
            }
            SettingSwitchRow(
                title = if (isEn) "Keep Screen On (Standby)" else "Jaga Layar Tetap Menyala saat Standby",
                checked = s.keepScreenOnStandby,
                onCheckedChange = { v -> onUpdateSettings { it.copy(keepScreenOnStandby = v) } },
            )
        }

        // 2. Keamanan
        SettingsSection(if (isEn) "2. Security" else "2. Keamanan") {
            SettingSwitchRow(
                title = if (isEn) "Require Accept/Reject Popup" else "Wajib Konfirmasi Terima/Tolak",
                checked = s.requireAcceptReject,
                onCheckedChange = { v -> onUpdateSettings { it.copy(requireAcceptReject = v) } },
            )
            SettingSwitchRow(
                title = if (isEn) "Allow Direct IP Connect" else "Izinkan Sambung lewat IP",
                checked = s.allowIpConnect,
                onCheckedChange = { v -> onUpdateSettings { it.copy(allowIpConnect = v) } },
            )
            OutlinedTextField(
                value = newPassword,
                onValueChange = { newPassword = it },
                label = { Text(if (isEn) "Host Password (min 8 chars)" else "Password Host (min 8 karakter)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = newPassword.length >= 8,
                    onClick = {
                        passwordStore.setPassword(newPassword)
                        hasPwd = true
                        newPassword = ""
                        onUpdateSettings { it.copy(passwordEnabled = true) }
                        Toast.makeText(context, "Password tersimpan aman (Keystore AES-GCM)", Toast.LENGTH_SHORT).show()
                    },
                ) { Text(if (isEn) "Set Password" else "Simpan Password") }
                if (hasPwd) {
                    OutlinedButton(onClick = {
                        passwordStore.clearPassword()
                        hasPwd = false
                        onUpdateSettings { it.copy(passwordEnabled = false) }
                    }) { Text(if (isEn) "Remove" else "Hapus") }
                }
            }
        }

        // 3. Tampilan & Video
        SettingsSection(if (isEn) "3. Display & Video" else "3. Tampilan & Video") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("default" to "1080p", "balanced" to "720p", "data_saver" to "540p").forEach { (code, label) ->
                    OutlinedButton(
                        onClick = { onUpdateSettings { it.copy(videoPreset = code) } },
                        colors = if (s.videoPreset == code) ButtonDefaults.outlinedButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else ButtonDefaults.outlinedButtonColors(),
                    ) { Text(label) }
                }
            }
            SettingSwitchRow(
                title = if (isEn) "Adaptive Bitrate" else "Bitrate Adaptif",
                checked = s.adaptiveBitrate,
                onCheckedChange = { v -> onUpdateSettings { it.copy(adaptiveBitrate = v) } },
            )
            SettingSwitchRow(
                title = if (isEn) "Emergency Screenshot Fallback (~1 FPS)" else "Fallback Screenshot Darurat (~1 FPS)",
                checked = s.enableEmergencyScreenshot,
                onCheckedChange = { v -> onUpdateSettings { it.copy(enableEmergencyScreenshot = v) } },
            )
        }

        // 4. Kontrol & Input
        SettingsSection(if (isEn) "4. Control & Input" else "4. Kontrol & Input") {
            SettingSwitchRow(
                title = if (isEn) "Touch Feedback Summary" else "Tampilkan Ringkasan Sentuhan",
                checked = s.showTouchFeedback,
                onCheckedChange = { v -> onUpdateSettings { it.copy(showTouchFeedback = v) } },
            )
            SettingSwitchRow(
                title = if (isEn) "Allow Remote Keyboard Input" else "Izinkan Input Keyboard Remote",
                checked = s.allowKeyboardInput,
                onCheckedChange = { v -> onUpdateSettings { it.copy(allowKeyboardInput = v) } },
            )
        }

        // 5. Jaringan
        SettingsSection(if (isEn) "5. Network" else "5. Jaringan") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = portDraft,
                    onValueChange = { portDraft = it },
                    label = { Text("Port TCP") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = {
                    val p = portDraft.toIntOrNull()
                    if (p != null && p in 1024..65535) {
                        onUpdateSettings { it.copy(tcpPort = p, udpDiscoveryPort = if (p == 47800) 47801 else (p + 1).coerceAtMost(65535)) }
                    }
                }) { Text(if (isEn) "Apply" else "Terapkan") }
            }
            SettingSwitchRow("mDNS Discovery (_moremta._tcp)", s.enableMdns) { v -> onUpdateSettings { it.copy(enableMdns = v) } }
            SettingSwitchRow("UDP Broadcast Fallback (47801)", s.enableUdpFallback) { v -> onUpdateSettings { it.copy(enableUdpFallback = v) } }
        }

        // 6. Transfer File
        SettingsSection(if (isEn) "6. File Transfer" else "6. Transfer File") {
            SettingSwitchRow(
                title = if (isEn) "Auto-accept files from trusted devices" else "Terima otomatis file dari perangkat tepercaya",
                checked = s.autoAcceptTrustedFiles,
                onCheckedChange = { v -> onUpdateSettings { it.copy(autoAcceptTrustedFiles = v) } },
            )
        }

        // 7. Tentang, Wizard Izin & Diagnosa
        SettingsSection(if (isEn) "7. Permissions Wizard & Diagnostics" else "7. Wizard Izin, Diagnosa & Tentang") {
            PermissionRow(
                label = if (isEn) "Accessibility Service" else "Layanan Aksesibilitas",
                granted = a11yActive,
                onOpen = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            )
            PermissionRow(
                label = if (isEn) "Overlay Popup (Accept/Reject)" else "Izin Overlay (Popup Terima/Tolak)",
                granted = overlayGranted,
                onOpen = {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    )
                },
            )
            PermissionRow(
                label = if (isEn) "Ignore Battery Optimization" else "Bebas Optimasi Baterai (OEM)",
                granted = batteryIgnored,
                onOpen = {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                    )
                },
            )
            HorizontalDivider()
            Text("Moremta v${BuildConfig.VERSION_NAME} • Protokol v${ProtocolConstants.PROTOCOL_VERSION}", fontWeight = FontWeight.SemiBold)
            Text("IP LAN: $localIp • Port: ${s.tcpPort}", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            Text("TLS SHA-256: ${certFp.take(32)}...", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            OutlinedButton(onClick = onExportSafeLogs, modifier = Modifier.fillMaxWidth()) {
                Text(if (isEn) "Copy Safe Diagnostic Logs" else "Salin Log Diagnosa Aman")
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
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
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
                tint = if (granted) Color(0xFF16A34A) else Color(0xFF94A3B8),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onOpen) {
            Text(if (granted) "OK" else "Atur")
        }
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
