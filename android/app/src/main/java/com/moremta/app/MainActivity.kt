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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.ErrorOutline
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
import androidx.compose.material.icons.filled.NotificationsActive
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
import com.moremta.app.transfer.DirectFileTransferBus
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

            LaunchedEffect(Unit) {
                applyExcludeFromRecents(true)
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
        applyExcludeFromRecents(true)
        StandbyForegroundService.ensureRunning(this, includeMediaTypes = true)
    }

    override fun onPause() {
        applyExcludeFromRecents(true)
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
    var onlineRefreshTick by remember { mutableIntStateOf(0) }
    var isRefreshingOnline by remember { mutableStateOf(false) }
    var mandatoryUpdate by remember { mutableStateOf<AndroidUpdateInfo?>(null) }
    var pendingFileTarget by remember { mutableStateOf<SavedDevice?>(null) }
    var pendingDeleteDevice by remember { mutableStateOf<SavedDevice?>(null) }
    val directFileModal by DirectFileTransferBus.activeModal.collectAsState()
    val directFileList by DirectFileTransferBus.activeBatchList.collectAsState()
    val transferStats by DirectFileTransferBus.transferStats.collectAsState()

    val fileCopyScope = rememberCoroutineScope()

    val directFilePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents(),
    ) { uris: List<Uri> ->
        val target = pendingFileTarget
        pendingFileTarget = null
        if (uris.isNotEmpty() && target != null) {
            // Streaming langsung dari URI (zero-copy ke cache, mendukung file hingga 10 GB!)
            DirectFileTransferBus.sendUrisToDevice(
                context = context,
                store = store,
                targetDeviceId9 = target.deviceId9,
                targetDeviceName = target.name,
                targetLastIp = target.lastIp,
                targetPort = target.port,
                uris = uris,
            )
        }
    }

    LaunchedEffect(Unit) {
        val info = GitHubUpdater.checkLatestRelease(BuildConfig.VERSION_NAME)
        if (info.ok && info.hasUpdate && info.downloadUrl != null) {
            mandatoryUpdate = info
        }
    }

    val requireIdPin: (() -> Unit) -> Unit = { action ->
        if (idUnlocked || appState.settings.idPinHash.isBlank()) {
            action()
        } else {
            pendingPinAction = action
        }
    }

    LaunchedEffect(appState.savedDevices, onlineRefreshTick) {
        val ids = appState.savedDevices.map { it.deviceId9 }
        if (ids.isEmpty()) {
            onlineMap = emptyMap()
            isRefreshingOnline = false
            return@LaunchedEffect
        }
        while (true) {
            isRefreshingOnline = true
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                DeviceTelemetryHelper.fetchOnlineStatus(ids)
            }
            if (res.isNotEmpty()) onlineMap = res
            isRefreshingOnline = false
            delay(15_000L)
        }
    }

    if (showSplash) {
        MoremtaSplashScreen(onFinished = { showSplash = false })
        return
    }

    // MODAL WAJIB UPDATE (BLOCKING — TIDAK BISA DIBUKA SEBELUM UPDATE!)
    mandatoryUpdate?.let { upd ->
        AlertDialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Default.Refresh, contentDescription = null, tint = Color(0xFF059669)) },
            title = { Text("Pembaruan Wajib (v${upd.latestVersion})", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Versi terbaru Moremta (v${upd.latestVersion}) sudah tersedia. Anda wajib memperbarui aplikasi sekarang sebelum dapat melanjutkan.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Versi saat ini: v${BuildConfig.VERSION_NAME}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF059669),
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val url = upd.downloadUrl ?: return@Button
                        val ok = GitHubUpdater.enqueueApkDownload(context, url, upd.assetName ?: "Moremta.apk")
                        Toast.makeText(
                            context,
                            if (ok) "Mengunduh ${upd.assetName ?: "Moremta.apk"} ke folder Download..." else "Membuka link unduhan...",
                            Toast.LENGTH_LONG,
                        ).show()
                        if (!ok) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }
                    },
                ) {
                    Text("Update Sekarang", fontWeight = FontWeight.Bold)
                }
            },
        )
        return
    }

    // MODAL KONFIRMASI HAPUS PERANGKAT TERSIMPAN
    pendingDeleteDevice?.let { dev ->
        AlertDialog(
            onDismissRequest = { pendingDeleteDevice = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(
                    if (isEn) "Delete Saved Device?" else "Hapus Perangkat Tersimpan?",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    if (isEn) {
                        "Are you sure you want to remove \"${dev.name}\" from your saved devices?"
                    } else {
                        "Apakah Anda yakin ingin menghapus \"${dev.name}\" dari daftar perangkat tersimpan? Anda dapat menambahkannya kembali kapan saja lewat ID 9 digit."
                    },
                    fontSize = 13.5.sp,
                )
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White,
                    ),
                    onClick = {
                        store.deleteSavedDevice(dev.deviceId9)
                        pendingDeleteDevice = null
                        Toast.makeText(
                            context,
                            if (isEn) "\"${dev.name}\" removed." else "\"${dev.name}\" dihapus.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                ) {
                    Text(if (isEn) "Delete" else "Hapus", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteDevice = null }) {
                    Text(if (isEn) "Cancel" else "Batal")
                }
            },
        )
    }

    // MODAL PROGRESS & SELESAI TRANSFER FILE LANGSUNG (MULTI-FILE PARALEL)
    directFileModal?.let { modal ->
        // Feedback bersih di perangkat PENERIMA saat pengirim membatalkan transfer
        if (modal.direction == "incoming" && modal.status == "cancelled") {
            AlertDialog(
                onDismissRequest = { DirectFileTransferBus.dismissModal() },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                icon = {
                    Icon(
                        Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                title = {
                    Text("Pengiriman Dibatalkan", fontWeight = FontWeight.Bold)
                },
                text = {
                    Text(
                        "Pengiriman file dari ${modal.peerName} dibatalkan oleh pengirim.",
                        fontSize = 13.5.sp,
                    )
                },
                confirmButton = {
                    Button(
                        shape = RoundedCornerShape(999.dp),
                        onClick = { DirectFileTransferBus.dismissModal() },
                    ) {
                        Text("Oke", fontWeight = FontWeight.Bold)
                    }
                },
            )
            return@let
        }

        val rows = if (directFileList.isNotEmpty()) directFileList else listOf(modal)
        val totalCount = maxOf(rows.size, modal.batchTotal)
        val completedCount = rows.count { it.status == "completed" }
        val isErr = rows.any { it.status == "failed" || it.status == "rejected" }
        val isDone = !isErr && rows.isNotEmpty() && completedCount >= totalCount && rows.all { it.status == "completed" }
        AlertDialog(
            onDismissRequest = { if (isDone || isErr) DirectFileTransferBus.dismissModal() },
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = isDone || isErr,
                dismissOnClickOutside = isDone || isErr,
            ),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    if (isErr) Icons.Default.ErrorOutline else if (isDone) Icons.Default.CheckCircle else Icons.Default.Folder,
                    contentDescription = null,
                    tint = if (isErr) MaterialTheme.colorScheme.error else if (isDone) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                )
            },
            title = {
                Text(
                    text = when {
                        isDone && modal.direction == "incoming" -> "${if (totalCount > 1) "$totalCount " else ""}File Berhasil Diterima!"
                        isDone -> "${if (totalCount > 1) "$totalCount " else ""}File Berhasil Dikirim!"
                        isErr -> "Pengiriman File Gagal"
                        modal.direction == "incoming" -> "Menerima $totalCount File ($completedCount/$totalCount)"
                        else -> "Mengirim $totalCount File ($completedCount/$totalCount)"
                    },
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${if (modal.direction == "incoming") "Dari" else "Ke"}: ${modal.peerName} • Sesi: ${transferStats.first} dikirim, ${transferStats.second} diterima",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rows.forEachIndexed { idx, item ->
                            val rowPct = when {
                                item.status == "completed" -> 100
                                item.sizeBytes > 0L -> ((item.bytesTransferred * 100L) / item.sizeBytes).toInt().coerceIn(0, 100)
                                item.status == "waiting" -> 0
                                else -> 10
                            }
                            val rowDone = item.status == "completed"
                            val rowErr = item.status == "failed" || item.status == "rejected" || item.status == "cancelled"
                            val rowStatusLabel = when (item.status) {
                                "completed" -> "✓ Selesai"
                                "waiting" -> "Menunggu"
                                "connecting" -> "Menghubungkan..."
                                "verifying" -> "Verifikasi..."
                                "cancelled" -> "Dibatalkan"
                                "failed", "rejected" -> "Gagal"
                                else -> "$rowPct%"
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${idx + 1}. ${item.fileName}",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            rowStatusLabel,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when {
                                                rowDone -> Color(0xFF10B981)
                                                rowErr -> MaterialTheme.colorScheme.error
                                                item.status == "waiting" -> MaterialTheme.colorScheme.onSurfaceVariant
                                                else -> MaterialTheme.colorScheme.primary
                                            },
                                        )
                                    }
                                    Text(
                                        "${formatBytes(item.bytesTransferred)} / ${formatBytes(item.sizeBytes)}",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    LinearProgressIndicator(
                                        progress = { rowPct / 100f },
                                        color = when {
                                            rowDone -> Color(0xFF10B981)
                                            rowErr -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
                                    )
                                    if (rowErr && !item.errorMessage.isNullOrBlank()) {
                                        Text(
                                            text = cleanErrorMessage(item.errorMessage),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (isDone) {
                        val folderLabel = if (appState.settings.downloadTreeUri.isNotBlank()) {
                            "Penyimpanan Internal/${appState.settings.downloadSubfolder}"
                        } else {
                            "Download/${appState.settings.downloadSubfolder}"
                        }
                        Text(
                            text = if (modal.direction == "incoming") {
                                "File tersimpan di folder $folderLabel."
                            } else {
                                "Semua $totalCount file berhasil terkirim & terverifikasi."
                            },
                            fontSize = 12.sp,
                            color = Color(0xFF10B981),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            },
            confirmButton = {
                if (!isDone && !isErr && modal.direction == "outgoing") {
                    Button(
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White,
                        ),
                        onClick = {
                            DirectFileTransferBus.cancelActiveTransfer()
                            Toast.makeText(context, "Pengiriman file dibatalkan.", Toast.LENGTH_SHORT).show()
                        },
                    ) { Text("Batalkan") }
                } else if (isDone && modal.direction == "incoming") {
                    Button(
                        shape = RoundedCornerShape(999.dp),
                        onClick = {
                            DirectFileTransferBus.dismissModal()
                            val ok = runCatching {
                                context.startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))
                            }.isSuccess
                            if (!ok) {
                                Toast.makeText(context, "Buka folder Download/${appState.settings.downloadSubfolder} di File Manager", Toast.LENGTH_LONG).show()
                            }
                        },
                    ) { Text("Buka Folder") }
                } else if (isDone || isErr) {
                    Button(shape = RoundedCornerShape(999.dp), onClick = { DirectFileTransferBus.dismissModal() }) {
                        Text("Tutup")
                    }
                }
            },
            dismissButton = {
                if (isDone && modal.direction == "incoming") {
                    TextButton(onClick = { DirectFileTransferBus.dismissModal() }) { Text("Tutup") }
                }
            },
        )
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
        ActivityResultContracts.GetMultipleContents(),
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            fileCopyScope.launch {
                val copiedFiles = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    uris.mapNotNull { uri -> copyUriToTempFile(context, uri) }
                }
                if (copiedFiles.isNotEmpty()) {
                    copiedFiles.forEach { copied ->
                        HostRuntimeState.sendFileFromHost(copied.first, copied.second)
                    }
                    val label = if (copiedFiles.size > 1) {
                        if (isEn) "Offering ${copiedFiles.size} files..." else "Menawarkan ${copiedFiles.size} file..."
                    } else {
                        if (isEn) "Offering ${copiedFiles.first().first.name}..." else "Menawarkan file ${copiedFiles.first().first.name}..."
                    }
                    Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Deteksi otomatis LAN (mDNS/UDP) dinonaktifkan — koneksi murni via ID 9 digit saja.
    LaunchedEffect(Unit) {
        discoveryScanner.stopScanning()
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
                        isRefreshingOnline = isRefreshingOnline,
                        onRefreshOnline = { onlineRefreshTick++ },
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
                            selectedTab = 1
                            remoteClient.connectViaRelay(dev.deviceId9)
                        },
                        onConnectById = { rawInput ->
                            val digits = CryptoUtils.normalizeDeviceId9(rawInput.trim())
                            if (digits.length != 9) {
                                Toast.makeText(
                                    context,
                                    if (isEn) "Enter a valid 9-digit ID." else "Masukkan ID 9 digit yang valid.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else if (digits == appState.deviceId9) {
                                Toast.makeText(
                                    context,
                                    if (isEn) "That is this phone's own ID." else "ID ini milik HP Anda sendiri. Masukkan ID perangkat lain.",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                selectedTab = 1
                                remoteClient.connectViaRelay(digits)
                            }
                        },
                        onUpdateSavedDeviceProfile = { id, newName, newAvatar -> store.updateSavedDeviceProfile(id, newName, newAvatar) },
                        onDeleteSavedDevice = { id ->
                            pendingDeleteDevice = appState.savedDevices.firstOrNull { it.deviceId9 == id }
                        },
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
                        onDeleteSavedDevice = { id ->
                            pendingDeleteDevice = appState.savedDevices.firstOrNull { it.deviceId9 == id }
                        },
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
                        onRingDevice = {
                            remoteClient.ringRemoteDevice()
                            Toast.makeText(context, "Membunyikan perangkat target...", Toast.LENGTH_SHORT).show()
                        },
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
                        onlineMap = onlineMap,
                        isRefreshingOnline = isRefreshingOnline,
                        onRefreshOnline = { onlineRefreshTick++ },
                        isEn = isEn,
                        onPickFileForDevice = { dev ->
                            pendingFileTarget = dev
                            directFilePickerLauncher.launch("*/*")
                        },
                        onOpenDownloadsFolder = {
                            val ok = runCatching {
                                context.startActivity(Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS))
                            }.isSuccess
                            if (!ok) {
                                Toast.makeText(context, "Folder simpan: Download/${appState.settings.downloadSubfolder}", Toast.LENGTH_LONG).show()
                            }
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
                            requireIdPin {
                                val newId = store.regenerateDeviceId9()
                                HostSessionManager.updateAdvertisedId(context, newId)
                                Toast.makeText(context, "ID baru: ${CryptoUtils.formatDeviceId9(newId)}", Toast.LENGTH_SHORT).show()
                            }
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
    isRefreshingOnline: Boolean,
    onRefreshOnline: () -> Unit,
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
            }
        }

        // Sambung murni via ID 9 Digit (tanpa deteksi otomatis LAN / tanpa IP)
        TactileCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isEn) "Connect via 9-Digit ID" else "Sambung via ID 9 Digit",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
                OutlinedTextField(
                    value = dashIdField,
                    onValueChange = { next ->
                        val formatted = formatTypingId9(next.text)
                        dashIdField = TextFieldValue(formatted, selection = TextRange(formatted.length))
                    },
                    label = { Text("Masukkan ID 9 Digit (mis. 542 991 905)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    shape = RoundedCornerShape(999.dp),
                    onClick = {
                        val digits = CryptoUtils.normalizeDeviceId9(dashIdField.text.trim())
                        if (digits.length == 9) {
                            onConnectById(digits)
                        } else {
                            Toast.makeText(
                                ctx,
                                if (isEn) "Enter a valid 9-digit ID." else "Masukkan ID 9 digit (contoh: 542 991 905).",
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

        // Perangkat Tersimpan + Tombol Ikon Refresh Status Online/Offline di pojok kanan
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isEn) "Saved Devices (${appState.savedDevices.size})" else "Perangkat Tersimpan (${appState.savedDevices.size})",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(
                onClick = onRefreshOnline,
                enabled = !isRefreshingOnline,
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Segarkan status online",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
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
                val isOnline = onlineMap[dev.deviceId9] == true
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
    onRingDevice: () -> Unit,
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
                title = {
                    Text(
                        text = "Lokasi • ${controllerState.hostName}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (loc != null) {
                            val latStr = "%.6f".format(java.util.Locale.US, loc.lat)
                            val lngStr = "%.6f".format(java.util.Locale.US, loc.lng)
                            val combined = "$latStr, $lngStr"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Latitude", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(latStr, fontSize = 14.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Longitude", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(lngStr, fontSize = 14.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                }
                            }
                            Text(
                                text = "Akurasi ±${loc.accuracyM.toInt()}m • ${loc.provider}",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f),
                                    onClick = { copyText(ctx, combined, "Koordinat") },
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Salin", fontSize = 12.sp, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        runCatching {
                                            ctx.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$latStr,$lngStr")),
                                            )
                                        }
                                    },
                                ) {
                                    Text("Google Maps", fontSize = 12.sp, maxLines = 1, softWrap = false)
                                }
                            }
                        } else {
                            Text(
                                text = "Mengambil koordinat GPS akurat dari ${controllerState.hostName}...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(shape = RoundedCornerShape(999.dp), onClick = onRequestLocation) {
                        Text("Perbarui GPS", fontSize = 12.5.sp)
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

                    if (isWindowsTarget && controllerState.mediaSource != "camera") {
                        // === MODE LAYAR PC: Kontrol Mouse/Sentuh, Klik, Scroll, Keyboard + Switch ke Kamera PC ===
                        IconButton(onClick = { useTrackpadMode = !useTrackpadMode }) {
                            Icon(
                                if (useTrackpadMode) Icons.Default.Mouse else Icons.Default.TouchApp,
                                contentDescription = if (useTrackpadMode) "Trackpad" else "Touch",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }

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

                        IconButton(onClick = { showKeyboardDialog = true }) {
                            Icon(Icons.Default.Keyboard, contentDescription = "Keyboard & Shortcut")
                        }

                        OutlinedButton(
                            onClick = { onSetMediaSource("camera") },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Kamera PC", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }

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
                        IconButton(onClick = onRingDevice) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = "Bunyikan Perangkat",
                                tint = Color(0xFF10B981),
                            )
                        }
                        IconButton(onClick = onLockDevice) {
                            Icon(
                                Icons.Default.PhonelinkLock,
                                contentDescription = "Kunci Perangkat Jarak Jauh",
                                tint = Color(0xFFF59E0B),
                            )
                        }
                    } else if (isWindowsTarget && controllerState.mediaSource == "camera") {
                        // === MODE KAMERA PC: Navigasi khusus pantau kamera & mic (sama ringkasnya seperti PC kontrol HP) ===
                        OutlinedButton(
                            onClick = { onSetMediaSource("screen") },
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Icon(Icons.Default.DesktopWindows, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Layar PC", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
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
                        IconButton(onClick = onRingDevice) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = "Bunyikan Perangkat",
                                tint = Color(0xFF10B981),
                            )
                        }
                        IconButton(onClick = onLockDevice) {
                            Icon(
                                Icons.Default.PhonelinkLock,
                                contentDescription = "Kunci Perangkat Jarak Jauh",
                                tint = Color(0xFFF59E0B),
                            )
                        }
                    } else {
                        // === HP -> HP: Kontrol Kamera Depan/Belakang + Flash + Mic + Lokasi + Kunci ===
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
                        IconButton(onClick = onRingDevice) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = "Bunyikan Perangkat",
                                tint = Color(0xFF10B981),
                            )
                        }
                        IconButton(onClick = onLockDevice) {
                            Icon(
                                Icons.Default.PhonelinkLock,
                                contentDescription = "Kunci Perangkat Jarak Jauh",
                                tint = Color(0xFFF59E0B),
                            )
                        }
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
                val isOnline = onlineMap[dev.deviceId9] == true
                SavedDeviceCardItem(
                    dev = dev,
                    isOnline = isOnline,
                    isEn = isEn,
                    onConnect = {
                        onConnect("relay", 443, "relay", dev.deviceId9, null)
                    },
                    onRename = { ctrlEditTarget = dev },
                    onDelete = { onDeleteSavedDevice(dev.deviceId9) },
                )
            }
        }

        controllerState.errorMessage?.let { rawErr ->
            TactileCard(containerColor = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = cleanErrorMessage(rawErr),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontSize = 12.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilesAndHistoryMonochromeScreen(
    appState: PersistedAppState,
    hostState: HostRuntimeUiState,
    onlineMap: Map<String, Boolean>,
    isRefreshingOnline: Boolean,
    onRefreshOnline: () -> Unit,
    isEn: Boolean,
    onPickFileForDevice: (SavedDevice) -> Unit,
    onOpenDownloadsFolder: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isEn) "File Transfer" else "Kirim File",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = onRefreshOnline,
                    enabled = !isRefreshingOnline,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Segarkan status online",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                OutlinedButton(
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    onClick = onOpenDownloadsFolder,
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Buka Folder", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
        }

        Text(
            text = "Pilih perangkat tujuan untuk langsung mengirim file tanpa harus membuka mode layar atau kamera.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val stats by DirectFileTransferBus.transferStats.collectAsState()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            ) {
                Text(
                    "Dikirim: ${stats.first} file",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xFF10B981).copy(alpha = 0.14f),
            ) {
                Text(
                    "Diterima: ${stats.second} file",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF10B981),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        if (appState.savedDevices.isEmpty()) {
            TactileCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (isEn) "No saved devices yet. Connect via 9-digit ID on Home first." else "Belum ada perangkat tersimpan. Hubungkan perangkat via ID 9 digit di Beranda terlebih dahulu.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(18.dp),
                )
            }
        } else {
            appState.savedDevices.forEach { dev ->
                val isOnline = onlineMap[dev.deviceId9] == true
                TactileCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            DeviceAvatarView(avatar = dev.avatar, platform = dev.platform, sizeDp = 44)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dev.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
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
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            onClick = { onPickFileForDevice(dev) },
                        ) {
                            Text("Kirim File", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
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
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<AndroidUpdateInfo?>(null) }
    var showChangePinDialog by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val decoded = Uri.decode(treeUri.lastPathSegment.orEmpty())
            val extracted = decoded.substringAfter("primary:", decoded).trim('/').ifBlank { "Moremta" }
            onUpdateSettings { it.copy(downloadSubfolder = extracted, downloadTreeUri = treeUri.toString()) }
            HostSessionManager.updateDownloadFolder(context, extracted)
            Toast.makeText(context, "Folder simpan: Penyimpanan Internal/$extracted", Toast.LENGTH_SHORT).show()
        }
    }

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
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (isEn) "9-Digit Device ID" else "ID 9 Digit Perangkat", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("••• ••• ••• (Terkunci PIN)", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    onClick = onRegenerateId,
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Ganti ID", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isEn) "Change" else "Ganti ID",
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PIN Keamanan ID (8 Angka)", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    Text("Wajib aktif & tidak dapat dihapus. Ubah via PIN lama atau sidik jari.", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    onClick = { showChangePinDialog = true },
                ) {
                    Text("Ubah PIN", fontSize = 12.sp, maxLines = 1, softWrap = false)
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

        // 3. Performa & Folder File (Kualitas video dikunci tertinggi & stabil 60 FPS+)
        SettingsGroupCard(if (isEn) "3. Performance & Files" else "3. Performa & File") {
            Text(
                if (isEn) "Video smoothness is locked to highest stable performance (60 FPS+)." else "Kelancaran video otomatis dikunci pada performa tertinggi & paling stabil (60 FPS+).",
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SettingSwitchRow(
                if (isEn) "Show WSS / FPS / Ping statistics" else "Tampilkan statistik WSS / FPS / Ping",
                s.showPerformanceMetrics,
            ) { v ->
                onUpdateSettings { it.copy(showPerformanceMetrics = v) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isEn) "Received Files Folder" else "Folder Simpan File Masuk",
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.5.sp,
                    )
                    val displayPath = if (s.downloadTreeUri.isNotBlank()) {
                        "Penyimpanan Internal/${s.downloadSubfolder}"
                    } else if (s.downloadSubfolder.contains("/")) {
                        s.downloadSubfolder
                    } else {
                        "Download/${s.downloadSubfolder}"
                    }
                    Text(
                        text = displayPath,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    onClick = { folderPickerLauncher.launch(null) },
                ) {
                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (isEn) "Choose" else "Pilih Folder", fontSize = 12.sp, maxLines = 1, softWrap = false)
                }
            }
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

private fun cleanErrorMessage(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return "Terjadi kesalahan koneksi."
    val stripped = trimmed.replace(Regex("^ERR_[A-Z0-9_]+\\s*[:\\-–]?\\s*", RegexOption.IGNORE_CASE), "").trim()
    if (stripped.isNotBlank()) return stripped
    return when {
        trimmed.contains("ERR_HOST_OFFLINE", ignoreCase = true) -> "Perangkat target sedang offline atau tidak terhubung ke internet."
        trimmed.contains("ERR_AUTH_FAILED", ignoreCase = true) -> "Autentikasi gagal. Periksa kembali ID perangkat."
        trimmed.contains("ERR_HOST_BUSY", ignoreCase = true) -> "Perangkat target sedang digunakan sesi lain."
        else -> "Gagal terhubung ke perangkat target."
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
