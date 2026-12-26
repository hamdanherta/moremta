package com.moremta.app.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.moremta.app.R
import com.moremta.app.data.SavedDevice
import com.moremta.app.security.CryptoUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

data class AvatarTemplate(
    val id: String,
    val bgHex: Long,
    val icon: ImageVector,
    val label: String,
)

val MOREMTA_AVATAR_TEMPLATES = listOf(
    AvatarTemplate("tpl:blue_phone", 0xFF2563EB, Icons.Default.PhoneAndroid, "HP Biru"),
    AvatarTemplate("tpl:emerald_laptop", 0xFF059669, Icons.Default.DesktopWindows, "Laptop Hijau"),
    AvatarTemplate("tpl:violet_shield", 0xFF7C3AED, Icons.Default.Shield, "Keamanan"),
    AvatarTemplate("tpl:amber_star", 0xFFD97706, Icons.Default.Star, "Favorit"),
    AvatarTemplate("tpl:rose_home", 0xFFE11D48, Icons.Default.Home, "Rumah"),
    AvatarTemplate("tpl:cyan_work", 0xFF0891B2, Icons.Default.Work, "Kerja"),
    AvatarTemplate("tpl:indigo_camera", 0xFF4F46E5, Icons.Default.CameraAlt, "Kamera"),
    AvatarTemplate("tpl:slate_device", 0xFF475569, Icons.Default.Devices, "Perangkat"),
)

fun encodeSquareAvatarFromUri(context: Context, uri: Uri): String? {
    return runCatching {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val src = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val cropped = Bitmap.createBitmap(src, x, y, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, 128, 128, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        if (cropped != src) cropped.recycle()
        if (scaled != cropped) scaled.recycle()
        src.recycle()
        "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}

@Composable
fun DeviceAvatarView(
    avatar: String,
    platform: String,
    sizeDp: Int = 44,
) {
    val shape = RoundedCornerShape((sizeDp * 0.3f).dp)
    if (avatar.startsWith("data:image")) {
        val bmp = remember(avatar) {
            runCatching {
                val b64 = avatar.substringAfter("base64,", "")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Foto Perangkat",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(sizeDp.dp)
                    .clip(shape),
            )
            return
        }
    }

    val tpl = MOREMTA_AVATAR_TEMPLATES.firstOrNull { it.id == avatar }
    if (tpl != null) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(shape)
                .background(Color(tpl.bgHex)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tpl.icon,
                contentDescription = tpl.label,
                tint = Color.White,
                modifier = Modifier.size((sizeDp * 0.52f).dp),
            )
        }
        return
    }

    val isDesktop = platform.equals("windows", ignoreCase = true) || platform.equals("win32", ignoreCase = true)
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isDesktop) Icons.Default.DesktopWindows else Icons.Default.PhoneAndroid,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size((sizeDp * 0.48f).dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditDeviceProfileDialog(
    target: SavedDevice,
    isEn: Boolean,
    onSave: (newName: String, newAvatar: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var nameDraft by remember(target.deviceId9) { mutableStateOf(target.name) }
    var avatarDraft by remember(target.deviceId9) { mutableStateOf(target.avatar) }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val encoded = encodeSquareAvatarFromUri(context, uri)
            if (encoded != null) {
                avatarDraft = encoded
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text(if (isEn) "Edit Device Profile" else "Edit Profil Perangkat", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DeviceAvatarView(avatar = avatarDraft, platform = target.platform, sizeDp = 56)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            shape = RoundedCornerShape(999.dp),
                            onClick = { galleryLauncher.launch("image/*") },
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isEn) "Gallery (1:1)" else "Pilih Galeri (1:1)", fontSize = 12.sp)
                        }
                        if (avatarDraft.isNotBlank()) {
                            Text(
                                text = if (isEn) "Reset icon" else "Reset ikon",
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.clickable { avatarDraft = "" },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text(if (isEn) "Device Name" else "Nama Perangkat") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = if (isEn) "Colored Icon Templates (1:1)" else "Template Ikon Berwarna (1:1)",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MOREMTA_AVATAR_TEMPLATES.forEach { tpl ->
                        val selected = avatarDraft == tpl.id
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(tpl.bgHex))
                                .then(
                                    if (selected) {
                                        Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(12.dp))
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable { avatarDraft = tpl.id },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(tpl.icon, contentDescription = tpl.label, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(999.dp),
                onClick = {
                    val trimmed = nameDraft.trim()
                    if (trimmed.isNotBlank()) onSave(trimmed, avatarDraft)
                    onDismiss()
                },
            ) { Text(if (isEn) "Save" else "Simpan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (isEn) "Cancel" else "Batal") }
        },
    )
}

@Composable
fun MoremtaSplashScreen(onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(2000L)
        onFinished()
    }
    val infinite = rememberInfiniteTransition(label = "splashDots")
    val dot1 by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(480, delayMillis = 0, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dot1",
    )
    val dot2 by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(480, delayMillis = 160, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dot2",
    )
    val dot3 by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(480, delayMillis = 320, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dot3",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_moremta),
                contentDescription = "Moremta Logo",
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(26.dp)),
            )
            Text(
                text = "Moremta",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                listOf(dot1, dot2, dot3).forEach { alphaVal ->
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .scale(0.8f + alphaVal * 0.35f)
                            .alpha(alphaVal)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Dikembangkan oleh Herta Devlabs",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class OnboardingPageData(
    val icon: ImageVector,
    val accentColor: Color,
    val title: String,
    val subtitle: String,
)

@Composable
fun MoremtaOnboardingScreen(onComplete: () -> Unit) {
    val pages = remember {
        listOf(
            OnboardingPageData(
                icon = Icons.Default.Videocam,
                accentColor = Color(0xFF0B57D0),
                title = "Kendali & Pantau Jarak Jauh",
                subtitle = "Akses layar laptop/PC dari HP atau pantau kamera depan-belakang & mikrofon HP dari laptop lewat Wi-Fi lokal maupun jaringan internet 4G/5G.",
            ),
            OnboardingPageData(
                icon = Icons.Default.LocationOn,
                accentColor = Color(0xFF059669),
                title = "Lacak Lokasi GPS & Kunci Seketika",
                subtitle = "Lihat titik lokasi akurat langsung di peta interaktif, pantau persentase baterai, dan kunci perangkat jarak jauh kapan saja dibutuhkan.",
            ),
            OnboardingPageData(
                icon = Icons.Default.Security,
                accentColor = Color(0xFF7C3AED),
                title = "Keamanan PIN ID 8 Angka",
                subtitle = "ID 9 digit perangkat Anda selalu tersembunyi di balik PIN 8 angka dan verifikasi kunci layar/sidik jari agar privasi tetap terjaga penuh.",
            ),
        )
    }
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val pulseTransition = rememberInfiniteTransition(label = "onboardPulse")
    val iconScale by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "iconScale",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onComplete) {
                Text("Lewati", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { pageIdx ->
            val item = pages[pageIdx]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(164.dp)
                        .scale(iconScale)
                        .clip(CircleShape)
                        .background(item.accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .background(item.accentColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.title,
                            tint = Color.White,
                            modifier = Modifier.size(54.dp),
                        )
                    }
                }
                Spacer(Modifier.height(34.dp))
                Text(
                    text = item.title,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = item.subtitle,
                    fontSize = 14.5.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(pages.size) { idx ->
                    val active = pagerState.currentPage == idx
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (active) 26.dp else 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            ),
                    )
                }
            }

            Button(
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                onClick = {
                    if (pagerState.currentPage < pages.lastIndex) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onComplete()
                    }
                },
            ) {
                Text(
                    text = if (pagerState.currentPage < pages.lastIndex) "Lanjut" else "Mulai Sekarang",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun MandatoryTipsModal(onDismiss: () -> Unit) {
    val tips = listOf(
        "Izinkan Semua Akses Penting" to
            "Agar seluruh fitur bekerja maksimal di latar belakang, pastikan Anda memberikan izin Kamera, Mikrofon, Lokasi (Sepanjang Waktu), Overlay, Admin Perangkat, dan Bebas Optimasi Baterai.",
        "Sembunyikan Aplikasi — Jangan Dikunci App Lock" to
            "Sembunyikan ikon Moremta dari menu aplikasi ponsel Anda demi keamanan, tetapi JANGAN memasang Kunci Aplikasi (App Lock) pada Moremta agar layanan tetap berjalan lancar otomatis.",
        "Kunci di Recent Apps / Keamanan RAM & Aktifkan Autostart" to
            "Moremta dirancang tersembunyi dari daftar Recent Apps. Aktifkan fitur Kunci Aplikasi (Lock) di pengelola RAM/Keamanan ponsel serta Mulai Otomatis (Autostart) agar Moremta tidak terhenti saat Anda menekan Hapus Semua Recent Apps.",
        "Matikan Pusat Kontrol di Layar Kunci" to
            "Nonaktifkan akses Quick Settings / Control Center saat layar terkunci di pengaturan HP agar koneksi Wi-Fi atau data seluler tidak mudah dimatikan pihak lain.",
        "Jaga Kerahasiaan ID 9 Digit Anda" to
            "Selama ID 9 digit perangkat Anda tidak diketahui siapapun, tidak ada seorang pun yang dapat terhubung atau mengontrol perangkat ini.",
    )
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        icon = { Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text(
                text = "Panduan Wajib Sebelum Memulai",
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                tips.forEach { (title, desc) ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text(
                                desc,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.fillMaxWidth(),
                onClick = onDismiss,
            ) {
                Text("Saya Mengerti & Lanjutkan", fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
fun CreateIdPinDialog(onPinCreated: (String) -> Unit) {
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Buat PIN ID (8 Angka)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "PIN 8 angka ini wajib dibuat untuk melindungi ID perangkat Anda agar tidak mudah dilihat orang lain.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pin1,
                    onValueChange = {
                        pin1 = it.filter(Char::isDigit).take(8)
                        errorMsg = null
                    },
                    label = { Text("PIN Baru (8 angka)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pin2,
                    onValueChange = {
                        pin2 = it.filter(Char::isDigit).take(8)
                        errorMsg = null
                    },
                    label = { Text("Konfirmasi PIN (8 angka)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(999.dp),
                onClick = {
                    when {
                        pin1.length != 8 -> errorMsg = "PIN harus tepat 8 angka."
                        pin1 != pin2 -> errorMsg = "Konfirmasi PIN tidak cocok."
                        else -> onPinCreated(CryptoUtils.sha256Hex(pin1.toByteArray()))
                    }
                },
            ) {
                Text("Simpan PIN", fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

@Composable
fun UnlockIdPinDialog(
    pinHash: String,
    onUnlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Masukkan PIN ID", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Masukkan PIN 8 angka untuk melihat, menyalin, atau menampilkan QR ID perangkat ini.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it.filter(Char::isDigit).take(8)
                        errorMsg = null
                    },
                    label = { Text("PIN 8 Angka") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                shape = RoundedCornerShape(999.dp),
                onClick = {
                    if (pinInput.length != 8) {
                        errorMsg = "Masukkan tepat 8 angka."
                    } else if (CryptoUtils.sha256Hex(pinInput.toByteArray()) == pinHash) {
                        onUnlocked()
                    } else {
                        errorMsg = "PIN salah. Coba lagi."
                    }
                },
            ) { Text("Buka ID") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    )
}

@Composable
fun ChangeIdPinDialog(
    currentPinHash: String,
    onPinChanged: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var verified by remember { mutableStateOf(false) }
    var oldPin by remember { mutableStateOf("") }
    var newPin1 by remember { mutableStateOf("") }
    var newPin2 by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val deviceCredentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            verified = true
            errorMsg = null
        } else {
            errorMsg = "Verifikasi kunci layar dibatalkan."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Ubah PIN ID (8 Angka)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!verified) {
                    Text(
                        text = "Verifikasi terlebih dahulu menggunakan PIN ID lama atau Kunci Layar / Sidik Jari HP.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = oldPin,
                        onValueChange = {
                            oldPin = it.filter(Char::isDigit).take(8)
                            errorMsg = null
                        },
                        label = { Text("PIN ID Lama (8 angka)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (CryptoUtils.sha256Hex(oldPin.toByteArray()) == currentPinHash) {
                                verified = true
                                errorMsg = null
                            } else {
                                errorMsg = "PIN lama salah."
                            }
                        },
                    ) { Text("Verifikasi PIN Lama") }

                    OutlinedButton(
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val km = context.getSystemService(KeyguardManager::class.java)
                            @Suppress("DEPRECATION")
                            val intent = km?.createConfirmDeviceCredentialIntent(
                                "Verifikasi Pemilik Moremta",
                                "Gunakan sidik jari atau kunci layar HP untuk mengubah PIN ID.",
                            )
                            if (intent != null) {
                                deviceCredentialLauncher.launch(intent)
                            } else {
                                errorMsg = "Kunci layar HP belum diaktifkan di pengaturan sistem."
                            }
                        },
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Pakai Kunci Layar / Sidik Jari")
                    }
                } else {
                    Text(
                        text = "Verifikasi berhasil! Masukkan PIN ID baru (8 angka).",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium,
                    )
                    OutlinedTextField(
                        value = newPin1,
                        onValueChange = {
                            newPin1 = it.filter(Char::isDigit).take(8)
                            errorMsg = null
                        },
                        label = { Text("PIN Baru (8 angka)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newPin2,
                        onValueChange = {
                            newPin2 = it.filter(Char::isDigit).take(8)
                            errorMsg = null
                        },
                        label = { Text("Konfirmasi PIN Baru") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                errorMsg?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            if (verified) {
                Button(
                    shape = RoundedCornerShape(999.dp),
                    onClick = {
                        when {
                            newPin1.length != 8 -> errorMsg = "PIN baru harus tepat 8 angka."
                            newPin1 != newPin2 -> errorMsg = "Konfirmasi PIN baru tidak cocok."
                            else -> {
                                onPinChanged(CryptoUtils.sha256Hex(newPin1.toByteArray()))
                                onDismiss()
                            }
                        }
                    },
                ) { Text("Simpan PIN Baru") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        },
    )
}
