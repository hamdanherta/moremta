# Panduan Pengguna Moremta

Moremta adalah aplikasi remote control HP Android melalui Wi-Fi / LAN lokal yang sama — tanpa internet, tanpa root, tanpa server cloud, dan tanpa telemetri.

## 1. Pemasangan
- **Android**: Salin `Moremta.apk` ke HP Android lalu instal.
- **Windows**: Jalankan `Moremta.exe` langsung (portable, tidak perlu instalasi rumit).

## 2. Pengaturan Izin Awal di HP Android
1. **Layanan Aksesibilitas** (wajib untuk klik, geser, scroll, keyboard, dan tombol navigasi):
   - Buka **Pengaturan → Aksesibilitas → Aplikasi terinstal → Moremta → Aktifkan**.
   - **Khusus Android 13+ (Restricted Settings untuk APK sideload)**: jika tombol Aksesibilitas terkunci abu-abu, buka **Info Aplikasi Moremta → menu titik tiga kanan atas → Izinkan pengaturan terbatas**, lalu kembali ke Aksesibilitas.
2. **Izin Overlay & Optimasi Baterai**:
   - Buka tab **Setelan → 7. Wizard Izin** di Moremta untuk mengaktifkan popup Terima/Tolak dan membebaskan Moremta dari pembatasan baterai OEM (Xiaomi/Oppo/Vivo/Samsung/Realme).

## 3. Menghubungkan Windows ke Android
1. Pastikan PC Windows dan HP Android berada di **Wi-Fi / LAN yang sama**.
2. Di HP Android, buka tab **Host** → tekan **Mulai Bagikan Layar (TLS / WSS)** → izinkan tangkap layar.
3. Di Windows (`Moremta.exe`), pilih HP yang otomatis muncul di daftar **Perangkat di LAN**, atau masukkan IP lokal, atau tempel **URI QR** dari tombol QR di HP.
4. Pada koneksi pertama, cocokkan **Kode SAS 6 Digit** di layar HP dan layar Windows untuk memastikan tidak ada penyadap (anti-MITM), lalu tekan **Terima** di HP atau masukkan **Password Host**.

## 4. Fitur Utama
- **Gesture & Navigasi**: Klik (Tap), tahan (Long Press), tarik (Swipe), gulir roda mouse (Scroll), `Ctrl + Scroll` (Pinch Zoom), input teks keyboard, tombol **Back / Home / Recents / Vol- / Vol+ / Kunci**.
- **Pintasan Keyboard Windows**: `Alt + Panah Kiri` (Back), `Alt + H` (Home), `Alt + R` (Recents).
- **Transfer File Dua Arah**: Tarik & lepaskan (drag & drop) file ke jendela Windows atau gunakan tombol **Kirim File**. Transfer berjalan di jalur `/ws/file` terpisah dengan verifikasi **SHA-256** dan dukungan lanjutkan (*resume*).
- **Clipboard Manual**: Klik **Kirim Clipboard** saat ingin mengirim teks — Moremta tidak memantau clipboard secara diam-diam.
- **Screenshot & Rekam Layar**: Simpan tangkapan layar PNG atau rekaman WebM langsung ke folder `Downloads\Moremta`.
- **Mode Lihat Saja**: Memblokir seluruh input sentuhan dan keyboard dari controller.
- **Kontrol Android ke Android**: Gunakan tab **Kontrol** di aplikasi Android untuk mengontrol HP Android lain.

## 5. Catatan Batasan Resmi Android
- **Layar Hitam pada Aplikasi Perbankan/DRM**: Aplikasi yang memasang `FLAG_SECURE` otomatis dihitamkan oleh sistem Android demi keamanan dan tidak diakali oleh Moremta.
- **Layar Terkunci (Android 15+)**: Sistem Android menghentikan `MediaProjection` saat layar terkunci. Aktifkan opsi **Jaga Layar Tetap Menyala** saat standby atau gunakan fallback **Screenshot Darurat (~1 FPS)**.
- **Jika Perangkat Tidak Ditemukan**: Gunakan **Setelan → 7. Diagnosa & Wizard Windows Firewall** untuk membuka port TCP `47800` dan UDP `47801` pada profil jaringan Private.
