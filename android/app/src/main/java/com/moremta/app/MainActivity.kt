package com.moremta.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.moremta.app.capture.HostForegroundService
import com.moremta.app.capture.HostRuntimeState
import com.moremta.app.capture.HostRuntimeUiState
import com.moremta.app.input.MoremtaAccessibilityService
import com.moremta.app.protocol.ProtocolConstants

private val MoremtaPrimary = Color(0xFF2563EB)
private val MoremtaCanvas = Color(0xFFF4F7FB)
private val MoremtaSurface = Color(0xFFFFFFFF)
private val MoremtaBorder = Color(0xFFE2E8F0)
private val MoremtaTextPrimary = Color(0xFF0F172A)
private val MoremtaTextSecondary = Color(0xFF64748B)
private val MoremtaGreen = Color(0xFF22C55E)
private val MoremtaRed = Color(0xFFEF4444)

class MainActivity : ComponentActivity() {

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val intent = HostForegroundService.createStartIntent(
                context = this,
                resultCode = result.resultCode,
                resultData = data,
                port = ProtocolConstants.DEFAULT_PORT,
            )
            ContextCompat.startForegroundService(this, intent)
        } else {
            HostRuntimeState.update {
                it.copy(errorMessage = "Izin tangkap layar dibatalkan.")
            }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        requestMediaProjection()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HostRuntimeState.refreshLocalIp()

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = MoremtaPrimary,
                    background = MoremtaCanvas,
                    surface = MoremtaSurface,
                    onBackground = MoremtaTextPrimary,
                    onSurface = MoremtaTextPrimary,
                ),
            ) {
                val hostState by HostRuntimeState.state.collectAsState()
                val accessibilityEnabled by MoremtaAccessibilityService.isConnected.collectAsState()

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MoremtaCanvas,
                ) {
                    Phase1PocScreen(
                        hostState = hostState,
                        accessibilityEnabled = accessibilityEnabled,
                        onRefreshIp = { HostRuntimeState.refreshLocalIp() },
                        onOpenAccessibility = { openAccessibilitySettings() },
                        onStartHost = { startHostFlow() },
                        onStopHost = { stopHostFlow() },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        HostRuntimeState.refreshLocalIp()
    }

    private fun startHostFlow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        requestMediaProjection()
    }

    private fun requestMediaProjection() {
        val manager = getSystemService(MediaProjectionManager::class.java) ?: return
        screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun stopHostFlow() {
        startService(HostForegroundService.createStopIntent(this))
    }

    private fun openAccessibilitySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }
}

@Composable
private fun Phase1PocScreen(
    hostState: HostRuntimeUiState,
    accessibilityEnabled: Boolean,
    onRefreshIp: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onStartHost: () -> Unit,
    onStopHost: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Moremta",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MoremtaTextPrimary,
            letterSpacing = (-0.5).sp,
        )
        Text(
            text = "Fase 1 — Bukti Teknis (Host Android via IP Manual)",
            fontSize = 14.sp,
            color = MoremtaTextSecondary,
        )

        // Kartu Alamat IP
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MoremtaSurface),
            border = BorderStroke(1.dp, MoremtaBorder),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "ALAMAT HOST DI WI-FI LOKAL",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MoremtaTextSecondary,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = "${hostState.localIp}:${hostState.port}",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = MoremtaPrimary,
                )
                Text(
                    text = "Masukkan alamat ini di aplikasi Windows Moremta pada jaringan Wi-Fi yang sama.",
                    fontSize = 13.sp,
                    color = MoremtaTextSecondary,
                )
                OutlinedButton(
                    onClick = onRefreshIp,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MoremtaBorder),
                ) {
                    Text("Segarkan IP", color = MoremtaTextPrimary)
                }
            }
        }

        // Kartu Status Izin Aksesibilitas
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MoremtaSurface),
            border = BorderStroke(1.dp, MoremtaBorder),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (accessibilityEnabled) MoremtaGreen else MoremtaRed),
                    )
                    Text(
                        text = if (accessibilityEnabled) {
                            "Aksesibilitas (Tap Remote): Aktif"
                        } else {
                            "Aksesibilitas (Tap Remote): Belum Aktif"
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = MoremtaTextPrimary,
                    )
                }
                Text(
                    text = if (accessibilityEnabled) {
                        "HP siap menerima klik dari Windows menjadi sentuhan tap."
                    } else {
                        "Aktifkan layanan 'Moremta Kontrol Sentuh' di Pengaturan Aksesibilitas agar klik dari Windows bisa menyentuh layar HP."
                    },
                    fontSize = 13.sp,
                    color = MoremtaTextSecondary,
                )
                if (!accessibilityEnabled) {
                    OutlinedButton(
                        onClick = onOpenAccessibility,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MoremtaPrimary),
                    ) {
                        Text("Buka Pengaturan Aksesibilitas", color = MoremtaPrimary)
                    }
                }
            }
        }

        // Kartu Kontrol Host
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MoremtaSurface),
            border = BorderStroke(1.dp, MoremtaBorder),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (hostState.isRunning) MoremtaGreen else MoremtaTextSecondary),
                    )
                    Text(
                        text = if (hostState.isRunning) "Host Sedang Berjalan" else "Host Tidak Aktif",
                        fontWeight = FontWeight.SemiBold,
                        color = MoremtaTextPrimary,
                    )
                }
                Text(
                    text = hostState.statusMessage,
                    fontSize = 13.sp,
                    color = MoremtaTextSecondary,
                )

                if (hostState.isRunning) {
                    Text(
                        text = "Resolusi video: ${hostState.videoResolution}  •  Frame terkirim: ${hostState.framesSent}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MoremtaTextSecondary,
                    )
                    Text(
                        text = "Tap terakhir: ${hostState.lastTapSummary}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MoremtaTextSecondary,
                    )
                }

                hostState.errorMessage?.let { err ->
                    Text(
                        text = err,
                        fontSize = 13.sp,
                        color = MoremtaRed,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                if (!hostState.isRunning) {
                    Button(
                        onClick = onStartHost,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoremtaPrimary),
                    ) {
                        Text("Mulai Berbagi Layar (Host)", fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Button(
                        onClick = onStopHost,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MoremtaRed),
                    ) {
                        Text("Putuskan & Hentikan Host", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
