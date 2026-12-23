# Pelacak Progres Proyek Moremta

> Dokumen ini dibaca ulang di awal setiap sesi dan diperbarui setiap selesai satu fase.

## Status Fase

| Fase | Lingkup | Status | Commit |
| :--- | :--- | :--- | :--- |
| **Fase 0** | Cek alat, struktur monorepo, `protocol/PROTOCOL.md`, `docs/RISKS.md`, `PROGRESS.md` | **Selesai** | `340ae96` |
| **Fase 1** | Bukti teknis (PoC): UI seadanya, capture layar Android (H.264), tampilan Windows (WebCodecs), klik Windows -> tap Android via IP manual | **Selesai (menunggu konfirmasi uji manual)** | `fase-1` |
| **Fase 2** | TLS self-signed + TOFU + SAS 6 digit, ID 9 digit, discovery mDNS + UDP fallback, Terima/Tolak, password PBKDF2+HMAC, rate limit | Belum | - |
| **Fase 3** | Semua gesture, keyboard, tombol navigasi, rotasi, preset kualitas, bitrate adaptif, reconnect otomatis | Belum | - |
| **Fase 4** | Transfer file dua arah (koneksi terpisah, progress, batal, resume, SHA-256, SAF, konfirmasi) | Belum | - |
| **Fase 5** | UI lengkap Windows & Android, tema (Terang/Gelap/Sistem), bahasa (ID/EN), halaman Pengaturan 7 menu | Belum | - |
| **Fase 6** | Android sebagai Controller, QR Code + pemindai, mode standby/unattended terbatas + uji `takeScreenshot`, riwayat koneksi | Belum | - |
| **Fase 7** | Fitur tambahan v1 (clipboard tombol manual, screenshot/rekam MP4, metrik latensi/FPS/bitrate, mode Lihat Saja, wizard izin, wizard firewall, shortcut, tray icon, drag-drop, diagnosa, ekspor log aman) | Belum | - |
| **Fase 8** | Build signed `Moremta.apk` + panduan simpan keystore, build `Moremta.exe` (installer + portable), `docs/BUILD.md`, `docs/PANDUAN.md`, uji stabilitas 30 menit & latensi <200ms | Belum | - |

---

## Yang Sudah Selesai

### Fase 0
- Pengecekan seluruh alat pengembangan di mesin lokal (Git, JDK, Android SDK, Node.js/npm, ADB).
- Struktur monorepo (`android/`, `windows/`, `protocol/`, `docs/`), `protocol/PROTOCOL.md`, `docs/RISKS.md`, `PROGRESS.md`.

### Fase 1 (Bukti Teknis / PoC)
- **Android Host (`android/`)**:
  - Proyek Gradle Kotlin DSL (AGP 8.10.1, Kotlin 2.1.20, Compose BOM 2025.05.01, Ktor CIO 3.1.3, Gradle Wrapper 8.13, `minSdk = 29`, `compileSdk/targetSdk = 36`).
  - Protokol pesan JSON `v=1` + codec frame video biner 18-byte Big-Endian (`BinaryFrameCodec`) + pemeta koordinat ternormalisasi `0..1` (`CoordinateMapper`).
  - `ScreenCaptureEncoder`: menangkap layar via `MediaProjection` + `VirtualDisplay` + `MediaCodec` H.264 Annex B dengan SPS/PPS inline sebelum setiap IDR keyframe dan dimensi kelipatan 16.
  - `HostForegroundService`: Foreground Service (`mediaProjection`) sesuai urutan Android 14+, notifikasi aktif dengan tombol **Putuskan**, deteksi `MediaProjection.Callback.onStop()`.
  - `MoremtaAccessibilityService`: injeksi sentuhan tap ternormalisasi melalui `dispatchGesture`.
  - `HostWebSocketServer`: Ktor CIO WebSocket (`/ws/control`, port `47800`), 1 controller aktif, ping/pong, streaming video H.264 biner.
  - UI Compose PoC di `MainActivity` (alamat IP lokal, status Aksesibilitas, tombol Mulai/Hentikan Host, statistik frame & tap terakhir).
  - Build APK debug & seluruh unit test lulus (`gradlew testDebugUnitTest assembleDebug`).
- **Windows Controller (`windows/`)**:
  - Proyek Electron 35 + React 19 + TypeScript 5.8 + Tailwind CSS 4 + Vite 6 + Vitest 3.
  - Decoder protokol biner 18-byte + ekstraktor codec H.264 `avc1.XXXXXX` dari SPS Annex B + `H264WebCodecsPlayer` (WebCodecs `VideoDecoder`, memanggil `frame.close()` segera setelah render, drop P-frame saat antrean menumpuk).
  - UI PoC di `App.tsx`: input IP & port manual, tampilan layar HP proporsional pada `<canvas>`, klik layar -> tap ternormalisasi `(0..1)` ke HP, indikator FPS, resolusi, dan Ping RTT.
  - Unit test (5/5 lulus), typecheck TypeScript, Vite build, dan Electron main/preload build sukses.

## Yang Belum Dikerjakan / Catatan Penting
1. **Uji Manual Fase 1 di Perangkat Nyata** (menunggu konfirmasi pengguna):
   - Pasang `app-debug.apk` ke HP Android, aktifkan Aksesibilitas & Mulai Host, jalankan Electron di Windows, hubungkan via IP lokal, dan verifikasi layar tampil + klik menjadi tap.
2. **Keamanan Fase 1 masih PoC (`ws://` tanpa TLS & tanpa auth)**:
   - Akan diganti penuh ke `wss://` (TLS self-signed + TOFU + kode 6 digit + password PBKDF2/HMAC + rate limit + discovery mDNS/UDP) pada **Fase 2**.
3. **Target SDK 37 (`ACCESS_LOCAL_NETWORK`)**:
   - Saat ini memakai `compileSdk/targetSdk = 36` sesuai SDK yang sudah terpasang di mesin lokal; akan dinaikkan ke API 37 ketika platform `android-37` sudah diinstal.
4. **Konfirmasi Desain Panel Kiri Windows v1 (Opsi A vs Opsi B)** untuk Fase 4–5.

## Bug / Risiko Diketahui
- Pada Android 13+, instalasi APK sideload akan memunculkan proteksi *Restricted Settings* saat mengaktifkan Aksesibilitas (perlu buka Info Aplikasi → titik tiga kanan atas → Izinkan pengaturan terbatas). Panduan dalam aplikasi akan ditambahkan di Fase 7.
- Pada Fase 1, jika layar HP berubah orientasi (portrait ↔ landscape) saat sesi berlangsung, encoder belum otomatis restart menyesuaikan rotasi (masuk lingkup **Fase 3**).
