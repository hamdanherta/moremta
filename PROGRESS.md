# Pelacak Progres Proyek Moremta

> Dokumen ini dibaca ulang di awal setiap sesi dan diperbarui setiap selesai satu fase.

## Status Fase

| Fase | Lingkup | Status | Commit |
| :--- | :--- | :--- | :--- |
| **Fase 0** | Cek alat, struktur monorepo, `protocol/PROTOCOL.md`, `docs/RISKS.md`, `PROGRESS.md` | **Selesai** | `fase-0` |
| **Fase 1** | Bukti teknis (PoC): UI seadanya, capture layar Android (H.264), tampilan Windows (WebCodecs), klik Windows -> tap Android via IP manual | Belum | - |
| **Fase 2** | TLS self-signed + TOFU + SAS 6 digit, ID 9 digit, discovery mDNS + UDP fallback, Terima/Tolak, password PBKDF2+HMAC, rate limit | Belum | - |
| **Fase 3** | Semua gesture, keyboard, tombol navigasi, rotasi, preset kualitas, bitrate adaptif, reconnect otomatis | Belum | - |
| **Fase 4** | Transfer file dua arah (koneksi terpisah, progress, batal, resume, SHA-256, SAF, konfirmasi) | Belum | - |
| **Fase 5** | UI lengkap Windows & Android, tema (Terang/Gelap/Sistem), bahasa (ID/EN), halaman Pengaturan 7 menu | Belum | - |
| **Fase 6** | Android sebagai Controller, QR Code + pemindai, mode standby/unattended terbatas + uji `takeScreenshot`, riwayat koneksi | Belum | - |
| **Fase 7** | Fitur tambahan v1 (clipboard tombol manual, screenshot/rekam MP4, metrik latensi/FPS/bitrate, mode Lihat Saja, wizard izin, wizard firewall, shortcut, tray icon, drag-drop, diagnosa, ekspor log aman) | Belum | - |
| **Fase 8** | Build signed `Moremta.apk` + panduan simpan keystore, build `Moremta.exe` (installer + portable), `docs/BUILD.md`, `docs/PANDUAN.md`, uji stabilitas 30 menit & latensi <200ms | Belum | - |

---

## Yang Sudah Selesai (Fase 0)
- Pengecekan seluruh alat pengembangan di mesin lokal (Git, JDK, Android SDK, Node.js/npm, ADB).
- Verifikasi versi stabil terbaru stack (Android API 37 / `ACCESS_LOCAL_NETWORK`, AGP 9.x / JDK 17+, Kotlin 2.x, Compose BOM, Ktor 3.x, Electron, React 19, TypeScript 5, Tailwind CSS 4).
- Pembentukan struktur monorepo: `android/`, `windows/`, `protocol/`, `docs/`, `.gitignore`, `README.md`.
- Penulisan kontrak protokol lengkap di `protocol/PROTOCOL.md`.
- Penulisan daftar risiko & batasan OS di `docs/RISKS.md`.

## Yang Belum Dikerjakan / Perlu Tindakan Sebelum Fase 1
1. **Lingkungan Lokal User (aksi satu per satu)**:
   - Ubah `JAVA_HOME` dari JDK 11 ke **JDK 17** yang sudah terinstal di `C:\Program Files\Java\jdk-17`.
   - Perbarui **Node.js** dari `v20.19.5` ke **v22 LTS atau v24 LTS** agar kompatibel penuh dengan Electron & tooling terbaru.
   - Siapkan komponen Android SDK (`android-37` + `build-tools` terbaru jika ingin langsung targetSdk 37, atau sementara `android-36` sambil menginstal `cmdline-tools` / Android 37).
   - Hubungkan 1 HP Android (minimal Android 10 / API 29) dengan USB Debugging aktif untuk uji Fase 1.
2. **Keputusan Desain Panel Kiri Windows (untuk Fase 5)**:
   - Konfirmasi apakah Windows v1 memakai **Opsi A** (punya ID 9 digit & menerima transfer file masuk dari HP) atau **Opsi B** (diganti Info Perangkat Ini tanpa ID).

## Bug Diketahui
- Belum ada (belum ada kode aplikasi yang dijalankan).
