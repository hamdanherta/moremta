# Pelacak Progres Proyek Moremta

> Dokumen ini dibaca ulang di awal setiap sesi dan diperbarui setiap selesai satu fase.

## Status Fase

| Fase | Lingkup | Status | Commit |
| :--- | :--- | :--- | :--- |
| **Fase 0** | Cek alat, struktur monorepo, `protocol/PROTOCOL.md`, `docs/RISKS.md`, `PROGRESS.md` | **Selesai** | `340ae96` |
| **Fase 1** | Bukti teknis (PoC): capture layar Android (H.264), tampilan Windows (WebCodecs), klik Windows -> tap Android | **Selesai** | `b7727d2` |
| **Fase 2** | TLS self-signed (ECDSA P-256) + TOFU + SAS 6 digit, ID 9 digit, discovery mDNS + UDP fallback, Terima/Tolak, password PBKDF2+HMAC+Keystore, rate limit ganda | **Selesai** | `v1.0.0` |
| **Fase 3** | Semua gesture (tap, long press, swipe, scroll, pinch), keyboard, tombol navigasi, rotasi dinamis, preset kualitas (1080p/720p/540p), bitrate adaptif, reconnect otomatis | **Selesai** | `v1.0.0` |
| **Fase 4** | Transfer file dua arah (`/ws/file` terpisah, chunk 64 KB, progress, batal, resume, verifikasi SHA-256, konfirmasi) | **Selesai** | `v1.0.0` |
| **Fase 5** | UI lengkap Windows & Android, tema (Terang/Gelap/Sistem), bahasa (ID/EN), halaman Pengaturan 7 menu | **Selesai** | `v1.0.0` |
| **Fase 6** | Android sebagai Controller (`AndroidRemoteClient` + MediaCodec), QR Code (`moremta://connect`), mode standby + fallback `takeScreenshot`, riwayat & kepercayaan | **Selesai** | `v1.0.0` |
| **Fase 7** | Clipboard manual, screenshot PNG & rekam WebM, metrik latensi/FPS/bitrate, mode Lihat Saja, wizard izin Android, wizard Windows Firewall, shortcut, tray icon, drag-drop, diagnosa, ekspor log aman | **Selesai** | `v1.0.0` |
| **Fase 8** | Build signed `Moremta.apk` & portable `Moremta.exe` di root folder proyek, `docs/BUILD.md`, `docs/PANDUAN.md`, verifikasi unit test Android & Windows | **Selesai** | `v1.0.0` |

## Hasil Verifikasi Otomatis
- **Android**: Unit test protokol, kriptografi (SAS 6-digit, PBKDF2+HMAC, Rate Limiter, TLS ECDSA P-256, QR Codec, FileTransferManager SHA-256) + build signed release `Moremta.apk` **LULUS**.
- **Windows**: 11/11 Vitest unit test (protokol biner 0x01 & 0x03, SPS codec extractor, SAS 6-digit, PBKDF2+HMAC, TOFU pinning, redaksi log aman, QR URI), TypeScript `tsc --noEmit`, Vite build, Electron main/preload build, dan packaging portable `Moremta.exe` **LULUS**.
- **Output Root Folder**:
  - `Moremta.apk`
  - `Moremta.exe`
