# Spesifikasi Protokol Moremta (v1)

Dokumen ini adalah sumber kebenaran tunggal (*single source of truth*) untuk seluruh komunikasi antara **Android (Host / Controller)** dan **Windows (Controller)**. Semua implementasi di `android/` dan `windows/` wajib mematuhi kontrak pesan, alur keamanan, dan format biner di dokumen ini.

---

## 1. Ringkasan Transport & Endpoint

Moremta berjalan sepenuhnya di jaringan lokal (Wi-Fi / LAN) tanpa server pihak ketiga atau internet.

- **Protokol Transport**: WebSocket di atas TLS 1.3 (`wss://`).
  - *Catatan Fase 1 (Proof of Concept)*: Fase 1 sementara memakai `ws://` lokal (tanpa TLS) hanya untuk membuktikan pipeline capture -> H.264 -> WebCodecs -> tap. Mulai **Fase 2**, seluruh koneksi wajib menggunakan `wss://` (TLS) dan `ws://` dinonaktifkan permanen.
- **Port TCP Default**: `47800` (dapat diubah pengguna di Pengaturan Jaringan, rentang valid `1024–65535`).
- **Port UDP Discovery Fallback**: `47801` (dapat disesuaikan mengikuti `tcpPort + 1` jika port utama diubah, atau tetap `47801` dengan payload menyertakan port TCP aktif).
- **Pemisahan Koneksi (Zero Head-of-Line Blocking)**:
  - `wss://<host-ip>:<port>/ws/control` — Koneksi utama untuk handshake, autentikasi, kontrol input, clipboard, status, keepalive, dan streaming frame video.
  - `wss://<host-ip>:<port>/ws/file` — Koneksi WebSocket terpisah khusus transfer file (memakai token sesi dari `/ws/control` atau autentikasi mandiri jika transfer file langsung tanpa remote layar). Menggunakan koneksi TCP terpisah memastikan transfer file besar tidak pernah membuat video patah-patah atau sentuhan tertunda.
- **Batas Sesi Aktif**:
  - Host hanya mengizinkan **maksimal 1 controller remote layar aktif** dalam satu waktu.
  - Controller kedua yang mencoba memulai sesi kontrol akan menerima error `ERR_HOST_BUSY` dan koneksi ditutup secara bersih.

---

## 2. Versi Protokol & Kompatibilitas

- Versi saat ini: `PROTOCOL_VERSION = 1`
- Versi minimum kompatibel: `MIN_COMPATIBLE_VERSION = 1`
- **Aturan**:
  1. Setiap pesan JSON wajib menyertakan field `"v": 1`.
  2. Pada pesan pembuka `hello` dan `hello_ack`, kedua sisi saling memeriksa `protocolVersion`.
  3. Jika versi tidak cocok (`remoteVersion < MIN_COMPATIBLE_VERSION` atau `remoteVersion > PROTOCOL_VERSION` tanpa negosiasi mundur), pihak penerima wajib mengirim pesan `error` dengan kode `ERR_PROTOCOL_VERSION_MISMATCH` lalu menutup koneksi.
  4. UI menampilkan pesan: *"Versi aplikasi tidak cocok. Silakan perbarui aplikasi Moremta di kedua perangkat."*

---

## 3. Penemuan Perangkat (Discovery) & ID 9 Digit

### 3.1 ID 9 Digit
- Terdiri dari 9 angka acak yang dihasilkan oleh CSPRNG (`SecureRandom` / `crypto.randomInt`), contoh tampilan: `482 917 305`, nilai protokol tanpa spasi: `"482917305"`.
- Rentang: `100000000` sampai `999999999` (tidak diawali angka `0` agar konsisten 9 digit).
- **ID 9 digit hanyalah alamat perangkat di LAN, BUKAN rahasia/kunci akses.**
- Pengguna dapat menekan tombol **"ID baru"** kapan saja untuk mengganti ID.

### 3.2 Metode Utama: mDNS / DNS-SD
- **Service Type**: `_moremta._tcp.local.`
- **Instance Name**: `Moremta-<9-digit-id>` (contoh: `Moremta-482917305`)
- **Port**: port TCP WebSocket aktif (default `47800`)
- **TXT Records**:
  | Key | Contoh | Keterangan |
  | :--- | :--- | :--- |
  | `v` | `1` | Versi protokol |
  | `id` | `482917305` | ID 9 digit perangkat |
  | `name` | `Pixel 8 Pro` | Nama perangkat (UTF-8, maks 48 byte) |
  | `role` | `host` | `host`, `controller`, atau `both` |
  | `platform` | `android` | `android` atau `windows` |
  | `fp` | `a1b2c3d4e5f60718` | 16 karakter hex awal dari SHA-256 sertifikat TLS (hint identifikasi, bukan pengganti verifikasi penuh) |
  | `busy` | `0` | `1` jika sedang dikontrol, `0` jika tersedia |
  | `ip_ok` | `1` | `1` jika "Sambung lewat IP" aktif, `0` jika nonaktif |

### 3.3 Metode Fallback: UDP Broadcast
Karena banyak router Wi-Fi rumahan/kantor memblokir atau memfilter multicast mDNS (`224.0.0.251:5353`), Moremta menjalankan fallback UDP broadcast di port `47801`.

- **Request dari Controller** (dikirim ke broadcast subnet aktif + `255.255.255.255`, maksimal 1 kali per 2 detik):
  ```json
  {
    "v": 1,
    "type": "discover_req",
    "targetId": "482917305",
    "senderId": "910283746",
    "nonce": "8byte-hex"
  }
  ```
  *Catatan: `targetId` boleh `null` untuk memindai semua perangkat Moremta yang online di LAN.*

- **Response dari Host** (dikirim unicast langsung ke IP:port pengirim request):
  ```json
  {
    "v": 1,
    "type": "discover_res",
    "nonce": "8byte-hex",
    "id": "482917305",
    "name": "Pixel 8 Pro",
    "platform": "android",
    "role": "host",
    "port": 47800,
    "fp": "a1b2c3d4e5f60718",
    "busy": false,
    "ipConnectEnabled": true
  }
  ```

### 3.4 Koneksi Langsung via IP
- Jika pengguna memasukkan alamat IP manual (mis. `192.168.1.25` atau `192.168.1.25:47800`), controller menyertakan `"connectMethod": "ip"` pada pesan `hello`.
- Jika toggle **"Sambung lewat IP"** di Host bernilai `false`, Host wajib menolak dengan `ERR_IP_CONNECT_DISABLED`.

---

## 4. Model Keamanan & Kriptografi

### 4.1 Sertifikat TLS Self-Signed & TOFU
1. Saat pertama kali dijalankan, Host membangkitkan pasangan kunci **ECDSA P-256** (`secp256r1`) dan sertifikat X.509 self-signed berlaku lokal.
2. Private key disimpan aman di **Android Keystore** (hardware-backed jika didukung perangkat).
3. **Fingerprint sertifikat** adalah hash **SHA-256** dari byte DER sertifikat X.509, direpresentasikan sebagai 64 karakter hex huruf kecil.
4. **Trust On First Use (TOFU)**:
   - Controller memeriksa sertifikat TLS server saat handshake.
   - Jika host **belum pernah dikenal**: lanjut ke proses pairing pertama dengan kode verifikasi 6 digit (SAS). Setelah disetujui, Controller menyimpan `(hostUuid, certFingerprint, hostName, pairedAt)` secara persisten.
   - Jika host **sudah pernah dikenal** dan `certFingerprint` **cocok**: koneksi aman dilanjutkan.
   - Jika host **sudah pernah dikenal** tetapi `certFingerprint` **BERUBAH**: Controller **wajib memutus koneksi segera** dan menampilkan peringatan risiko keamanan (kemungkinan penyadap / perangkat diinstal ulang). Pengguna harus mencabut kepercayaan lama secara manual sebelum pairing ulang.

### 4.2 Kode Verifikasi 6 Digit (Pairing Pertama / Anti-MITM)
Untuk mencegah serangan *Man-in-the-Middle* (MITM) saat pairing pertama:
1. Controller mengirim `clientNonce` (32 byte acak hex) pada `hello`.
2. Host membalas dengan `serverNonce` (32 byte acak hex) pada `hello_ack`.
3. Kedua pihak menghitung **Short Authentication String (SAS)** 6 digit secara independen:
   ```text
   mac = HMAC-SHA256(
       key  = rawBytes(tlsServerCertificateSha256),
       data = utf8("moremta-sas-v1|") || rawBytes(clientNonce) || rawBytes(serverNonce)
   )
   codeInt = ((mac[0] & 0x7F) << 24 | (mac[1] & 0xFF) << 16 | (mac[2] & 0xFF) << 8 | (mac[3] & 0xFF)) % 1000000
   sasCode = zeroPad6(codeInt) // contoh: "048 291"
   ```
4. **Mengapa aman dari MITM?** Jika ada penyadap di tengah yang mengganti sertifikat TLS Host dengan sertifikat palsu, maka `tlsServerCertificateSha256` yang dilihat Controller berbeda dengan milik Host. Akibatnya kode 6 digit di kedua layar **tidak akan sama**.
5. Pada pairing pertama, Host dan Controller sama-sama menampilkan kode 6 digit ini. Pengguna memastikan keduanya sama sebelum menekan **Terima** (Host) dan **Lanjutkan/Percayai** (Controller).

### 4.3 Penyimpanan & Autentikasi Password (Tanpa Kirim Password Mentah)
- Panjang password minimal **8 karakter**.
- **Penyimpanan di Host**:
  - Tidak pernah menyimpan teks password mentah.
  - Tidak menggunakan `EncryptedSharedPreferences` (deprecated).
  - Saat pengguna mengatur password:
    1. Generate `salt` acak 16 byte.
    2. Hitung `verifier = PBKDF2-HMAC-SHA256(passwordUtf8, salt, iterations = 210000, keyLen = 32 bytes)`.
    3. Enkripsi `(salt, iterations, verifier)` menggunakan kunci simetris **AES-256-GCM** yang dibuat dan dikunci di **Android Keystore**, lalu simpan ciphertext + IV 12-byte ke penyimpanan lokal privat aplikasi.
- **Challenge-Response Autentikasi**:
  1. Host mengirim `auth_challenge` berisi `serverNonce` (32 byte hex), `salt` (16 byte hex), `iterations` (`210000`), dan `certFingerprint`.
  2. Controller menghitung `verifier` dari password yang diketik pengguna memakai `salt` dan `iterations` tersebut.
  3. Controller menghitung:
     ```text
     proof = HMAC-SHA256(
         key  = verifier,
         data = utf8("moremta-auth-v1|") || rawBytes(serverNonce) || rawBytes(clientNonce) || rawBytes(certFingerprint)
     )
     ```
  4. Controller hanya mengirim `proof` (hex 64 karakter). Password mentah **tidak pernah melintasi jaringan**.
  5. Host menghitung ekspektasi `proof` menggunakan `verifier` yang didekripsi dari Keystore dan membandingkannya dengan fungsi **constant-time** (`MessageDigest.isEqual`).

### 4.4 Rate Limiting (Anti Brute-Force)
- Batas kesalahan password: **5 kali gagal berturut-turut**.
- Hukuman: blokir autentikasi password selama **5 menit (300 detik)**.
- Cakupan ganda:
  1. **Per perangkat**: dilacak berdasarkan `(clientDeviceId)` dan `(remoteIp)`.
  2. **Global**: penghitung gagal lintas semua perangkat di Host agar penyerang yang mengganti IP/ID tetap terblokir setelah 5 percobaan gagal berturut-turut.
- Saat terblokir, Host langsung menolak `auth_request` dengan kode `ERR_RATE_LIMITED` dan field `"retryAfterSeconds": <detik>`.
- Penghitung gagal di-reset menjadi `0` ketika autentikasi berhasil atau setelah jendela blokir berakhir.

---

## 5. Format Pesan JSON (Text Frames)

Semua pesan kontrol dikirim sebagai WebSocket Text Frame dalam UTF-8 JSON dengan amplop seragam:

```json
{
  "v": 1,
  "type": "<nama_pesan>",
  "id": "opt-uuid-v4",
  "ts": 1734930000000,
  "payload": {}
}
```

### 5.1 Handshake (`hello` & `hello_ack`)

**Controller -> Host (`hello`)**:
```json
{
  "v": 1,
  "type": "hello",
  "id": "req-1",
  "ts": 1734930000000,
  "payload": {
    "clientId": "uuid-stabil-controller",
    "clientName": "Laptop Kerja",
    "platform": "windows",
    "appVersion": "0.1.0",
    "connectMethod": "id",
    "targetId": "482917305",
    "clientNonce": "<64-hex-32-bytes>",
    "purpose": "control"
  }
}
```
*Nilai `purpose`: `"control"` (pada `/ws/control`) atau `"file"` (pada `/ws/file`).*

**Host -> Controller (`hello_ack`)**:
```json
{
  "v": 1,
  "type": "hello_ack",
  "id": "req-1",
  "ts": 1734930000020,
  "payload": {
    "hostUuid": "uuid-stabil-host",
    "hostId": "482917305",
    "hostName": "Pixel 8 Pro",
    "platform": "android",
    "appVersion": "0.1.0",
    "serverNonce": "<64-hex-32-bytes>",
    "certFingerprint": "<64-hex-sha256>",
    "isTrustedClient": false,
    "requireSasVerification": true,
    "viewOnly": false,
    "supportedAuthModes": ["accept_reject", "password"]
  }
}
```

### 5.2 Autentikasi (`auth_challenge`, `auth_request`, `auth_accept`, `auth_reject`)

**Host -> Controller (`auth_challenge`)**:
```json
{
  "v": 1,
  "type": "auth_challenge",
  "ts": 1734930000025,
  "payload": {
    "modes": ["accept_reject", "password"],
    "passwordSalt": "<32-hex-16-bytes-atau-null>",
    "pbkdf2Iterations": 210000,
    "acceptTimeoutSeconds": 30
  }
}
```

**Controller -> Host (`auth_request`)**:
```json
{
  "v": 1,
  "type": "auth_request",
  "id": "req-2",
  "ts": 1734930001000,
  "payload": {
    "mode": "password",
    "passwordProof": "<64-hex-hmac-atau-null-jika-accept_reject>",
    "rememberDevice": true,
    "sasConfirmed": true
  }
}
```
*Jika `mode` adalah `"accept_reject"`, Host memunculkan popup overlay + notifikasi Terima/Tolak dengan countdown 30 detik yang menampilkan `clientName`, IP pengirim, dan kode SAS 6 digit (jika pairing pertama).*

**Host -> Controller (`auth_accept`)**:
```json
{
  "v": 1,
  "type": "auth_accept",
  "id": "req-2",
  "ts": 1734930004000,
  "payload": {
    "sessionId": "uuid-sesi",
    "fileTransferToken": "<64-hex-token-sesi-file>",
    "viewOnly": false,
    "trusted": true,
    "capabilities": {
      "touch": true,
      "keyboard": true,
      "clipboard": true,
      "fileTransfer": true,
      "emergencyScreenshot": true
    }
  }
}
```

**Host -> Controller (`auth_reject`)**:
```json
{
  "v": 1,
  "type": "auth_reject",
  "id": "req-2",
  "ts": 1734930004000,
  "payload": {
    "reason": "USER_REJECTED",
    "retryAfterSeconds": 0
  }
}
```
*Nilai `reason`: `USER_REJECTED`, `TIMEOUT`, `INVALID_PASSWORD`, `RATE_LIMITED`, `HOST_BUSY`.*

### 5.3 Konfigurasi Video & Status Host

**Host -> Controller (`video_config`)**:
Dikirim saat sesi mulai dan setiap kali resolusi, orientasi layar, atau preset kualitas berubah.
```json
{
  "v": 1,
  "type": "video_config",
  "ts": 1734930004100,
  "payload": {
    "codec": "h264",
    "format": "annexb",
    "width": 1080,
    "height": 2400,
    "rotation": 0,
    "fps": 30,
    "bitrateBps": 4000000,
    "preset": "balanced"
  }
}
```
*Preset standar:*
- `"default"` (Bawaan): hingga 1080p sisi pendek / rasio asli, 60 FPS (atau 30 FPS jika perangkat tidak kuat), bitrate adaptif 4–8 Mbps.
- `"balanced"` (Seimbang): maks 720p sisi pendek, 30 FPS, bitrate adaptif 2–4 Mbps.
- `"data_saver"` (Hemat Data): maks 540p sisi pendek, 24–30 FPS, bitrate adaptif 0.8–1.5 Mbps.

**Controller -> Host (`video_control`)**:
```json
{
  "v": 1,
  "type": "video_control",
  "ts": 1734930010000,
  "payload": {
    "action": "request_keyframe",
    "preset": "balanced",
    "targetFps": 30
  }
}
```
*Nilai `action`: `"request_keyframe"`, `"set_preset"`, `"pause"`, `"resume"`.*

**Host -> Controller (`host_state`)**:
Memberi status jujur tentang batasan OS (misalnya layar terkunci di Android 15+ atau izin Accessibility belum aktif).
```json
{
  "v": 1,
  "type": "host_state",
  "ts": 1734930020000,
  "payload": {
    "screenLocked": false,
    "captureActive": true,
    "captureMode": "mediaprojection",
    "accessibilityActive": true,
    "viewOnly": false,
    "reason": null
  }
}
```
*Nilai `captureMode`: `"mediaprojection"`, `"emergency_screenshot"`, `"stopped"`.*

### 5.4 Input Sentuh, Gesture, dan Keyboard

Semua koordinat sentuh (`x`, `y`) **wajib ternormalisasi di rentang `0.0` hingga `1.0`** relatif terhadap dimensi layar video yang sedang ditampilkan (sudah mengikuti orientasi/rotasi saat ini). Host mengalikan `x * currentDisplayWidth` dan `y * currentDisplayHeight`.

**Controller -> Host (`input_touch`)**:
```json
{
  "v": 1,
  "type": "input_touch",
  "ts": 1734930012345,
  "payload": {
    "action": "down",
    "pointerIndex": 0,
    "pointers": [
      { "id": 0, "x": 0.5124, "y": 0.7431 }
    ]
  }
}
```
*Nilai `action`: `"down"`, `"move"`, `"up"`, `"cancel"`.*

**Controller -> Host (`input_gesture`)**:
Digunakan untuk aksi terstruktur agar akurat dengan `AccessibilityService.dispatchGesture`:
```json
{
  "v": 1,
  "type": "input_gesture",
  "ts": 1734930012400,
  "payload": {
    "gesture": "swipe",
    "x1": 0.5,
    "y1": 0.8,
    "x2": 0.5,
    "y2": 0.2,
    "durationMs": 220
  }
}
```
*Nilai `gesture`: `"tap"`, `"long_press"`, `"swipe"`, `"scroll"`, `"pinch"` (untuk `"pinch"`, sertakan `centerX`, `centerY`, `startDistance`, `endDistance`, `durationMs`).*

**Controller -> Host (`input_key`)**:
```json
{
  "v": 1,
  "type": "input_key",
  "ts": 1734930013000,
  "payload": {
    "kind": "system",
    "action": "back",
    "text": null
  }
}
```
*Nilai `kind`:*
- `"system"`: `action` = `"back"`, `"home"`, `"recents"`, `"volume_up"`, `"volume_down"`, `"volume_mute"`, `"lock_screen"`, `"rotate"`.
- `"text"`: `text` = string UTF-8 yang akan dimasukkan ke kolom input aktif.
- `"key"`: `action` = `"enter"`, `"backspace"`, `"delete"`, `"tab"`, `"escape"`, `"arrow_up"`, `"arrow_down"`, `"arrow_left"`, `"arrow_right"`.

*Jika Host dalam mode `viewOnly: true`, Host mengabaikan semua pesan `input_*` dan dapat membalas `error` `ERR_VIEW_ONLY`.*

### 5.5 Clipboard

Dikirim **hanya saat pengguna menekan tombol sinkronisasi clipboard** (tidak otomatis memantau clipboard secara diam-diam).

```json
{
  "v": 1,
  "type": "clipboard_sync",
  "ts": 1734930015000,
  "payload": {
    "text": "Teks yang disalin pengguna"
  }
}
```
*Batas ukuran teks: maksimal 262.144 byte (256 KB).*

### 5.6 Transfer File (pada `/ws/file`)

Transfer file dua arah mendukung konfirmasi penerima (otomatis diterima hanya jika perangkat tepercaya dan pengaturan mengizinkan), progress real-time, batal, resume jika terputus, dan verifikasi SHA-256.

1. **Pengirim -> Penerima (`file_offer`)**:
   ```json
   {
     "v": 1,
     "type": "file_offer",
     "id": "ft-1",
     "ts": 1734930020000,
     "payload": {
       "transferId": "uuid-transfer",
       "fileName": "laporan.pdf",
       "mimeType": "application/pdf",
       "sizeBytes": 15728640,
       "sha256": "<64-hex-sha256-file-utuh>",
       "chunkSize": 65536
     }
   }
   ```
2. **Penerima -> Pengirim (`file_accept`)** (mendukung resume lewat `resumeOffset`):
   ```json
   {
     "v": 1,
     "type": "file_accept",
     "id": "ft-1",
     "ts": 1734930022000,
     "payload": {
       "transferId": "uuid-transfer",
       "resumeOffset": 0
     }
   }
   ```
   *Jika sebagian file dengan `transferId` & `sha256` yang sama sudah ada di penerima, `resumeOffset` diisi jumlah byte valid yang sudah tersimpan sehingga pengirim melanjutkan dari offset tersebut.*
3. **Penerima -> Pengirim (`file_reject`)**:
   ```json
   {
     "v": 1,
     "type": "file_reject",
     "id": "ft-1",
     "ts": 1734930022000,
     "payload": {
       "transferId": "uuid-transfer",
       "reason": "USER_REJECTED"
     }
   }
   ```
4. **Pengirim -> Penerima (Binary Frame `0x03`)**: Chunk data berurutan (maks 64 KB per frame).
5. **Penerima -> Pengirim (`file_progress`)** (opsional/periodik setiap ~500 ms untuk flow control):
   ```json
   {
     "v": 1,
     "type": "file_progress",
     "ts": 1734930024000,
     "payload": {
       "transferId": "uuid-transfer",
       "bytesReceived": 2097152
     }
   }
   ```
6. **Pengirim -> Penerima (`file_complete`)**: Menandai seluruh byte sudah dikirim.
7. **Penerima -> Pengirim (`file_verify_result`)**:
   ```json
   {
     "v": 1,
     "type": "file_verify_result",
     "ts": 1734930030000,
     "payload": {
       "transferId": "uuid-transfer",
       "ok": true,
       "computedSha256": "<64-hex>"
     }
   }
   ```
8. **Kedua arah (`file_cancel`)**: Membatalkan transfer aktif seketika.

### 5.7 Keepalive, Disconnect, dan Error

**`ping` & `pong`** (setiap 3 detik untuk deteksi putus cepat + hitung latensi RTT):
```json
{ "v": 1, "type": "ping", "ts": 1734930030000, "payload": { "seq": 42, "sentAtMs": 1734930030000 } }
{ "v": 1, "type": "pong", "ts": 1734930030012, "payload": { "seq": 42, "echoSentAtMs": 1734930030000 } }
```

**`disconnect`**:
```json
{ "v": 1, "type": "disconnect", "ts": 1734930040000, "payload": { "reason": "USER_DISCONNECTED" } }
```

**`error`**:
```json
{
  "v": 1,
  "type": "error",
  "id": "req-optional",
  "ts": 1734930040000,
  "payload": {
    "code": "ERR_PROTOCOL_VERSION_MISMATCH",
    "message": "Versi protokol tidak cocok. Perbarui aplikasi.",
    "recoverable": false,
    "details": {}
  }
}
```

#### Daftar Kode Error Resmi
| Kode | Arti |
| :--- | :--- |
| `ERR_PROTOCOL_VERSION_MISMATCH` | Versi protokol tidak cocok (tampilkan "perbarui aplikasi") |
| `ERR_AUTH_FAILED` | Password salah |
| `ERR_AUTH_REJECTED` | Permintaan ditolak oleh pemilik perangkat |
| `ERR_AUTH_TIMEOUT` | Permintaan habis waktu (30 detik) |
| `ERR_RATE_LIMITED` | Terlalu banyak percobaan password salah (blokir 5 menit) |
| `ERR_HOST_BUSY` | Host sedang dipakai controller lain |
| `ERR_IP_CONNECT_DISABLED` | Sambung lewat IP dinonaktifkan di Host |
| `ERR_VIEW_ONLY` | Host dalam mode Lihat Saja (input ditolak) |
| `ERR_SCREEN_CAPTURE_UNAVAILABLE` | Izin tangkap layar belum diberikan atau dihentikan |
| `ERR_SCREEN_LOCKED` | Layar HP terkunci sehingga proyeksi terhenti |
| `ERR_ACCESSIBILITY_DISABLED` | Layanan Aksesibilitas belum aktif (tidak bisa injeksi sentuhan) |
| `ERR_FILE_CHECKSUM_MISMATCH` | Checksum SHA-256 file tidak cocok (korup) |
| `ERR_FILE_IO` | Gagal membaca/menulis file di penyimpanan |
| `ERR_INTERNAL` | Kesalahan internal tak terduga |

---

## 6. Format Frame Biner (Binary Frames)

Semua bilangan multibyte menggunakan **Big-Endian (Network Byte Order)**.

### 6.1 Frame Video (`type = 0x01`, pada `/ws/control`)

Header tetap **18 byte** diikuti payload data frame:

| Offset | Ukuran | Tipe | Keterangan |
| :--- | :--- | :--- | :--- |
| `0` | 1 byte | `uint8` | `0x01` (Tipe: Video Frame) |
| `1` | 1 byte | `uint8` | Bitmask Flags: `bit 0 (0x01)` = Keyframe (IDR), `bit 1 (0x02)` = Codec Config (SPS/PPS), `bit 2 (0x04)` = Emergency JPEG (dari `takeScreenshot`) |
| `2` | 4 byte | `uint32` | Sequence number berurutan (mulai 0) |
| `6` | 8 byte | `uint64` | Presentation timestamp dalam mikrodetik (`ptsUs`) |
| `14` | 4 byte | `uint32` | Panjang payload dalam byte (`payloadLen`) |
| `18` | `payloadLen` | `bytes` | H.264 Annex B NAL unit (`0x00 0x00 0x00 0x01 ...`) atau JPEG jika flag `0x04` aktif |

*Aturan SPS/PPS*: Host wajib menyertakan SPS + PPS (Annex B) tepat sebelum setiap IDR keyframe (atau mengirim paket `flag 0x02` sebelum IDR pertama dan saat reconnect) agar WebCodecs (`avc: { format: "annexb" }`) dan Android `MediaCodec` dapat langsung mulai decode tanpa menunggu konfigurasi terpisah.

### 6.2 Frame Audio (`type = 0x02`, dicadangkan Versi 2)
Tidak digunakan pada Versi 1. Penerima Versi 1 harus mengabaikan frame `0x02` dengan aman tanpa crash.

### 6.3 Frame Chunk File (`type = 0x03`, pada `/ws/file`)

Header tetap **29 byte** diikuti payload byte file:

| Offset | Ukuran | Tipe | Keterangan |
| :--- | :--- | :--- | :--- |
| `0` | 1 byte | `uint8` | `0x03` (Tipe: File Chunk) |
| `1` | 16 byte | `bytes` | `transferId` (16 byte raw UUID) |
| `17` | 8 byte | `uint64` | `offset` byte dalam file |
| `25` | 4 byte | `uint32` | `chunkLen` (maks 65536 byte) |
| `29` | `chunkLen` | `bytes` | Isi biner potongan file |

---

## 7. Format QR Code

QR Code hanya berisi informasi alamat dan verifikasi identitas (TIDAK PERNAH berisi password):

```text
moremta://connect?v=1&id=482917305&ip=192.168.1.12&port=47800&fp=<64-hex-sha256>&name=Pixel%208%20Pro
```

Saat dipindai oleh Controller:
- Controller langsung mengetahui `id`, `ip`, `port`, dan `fp` (sertifikat terverifikasi langsung lewat saluran visual QR sehingga tidak rentan MITM saat pairing pertama).
- Jika Host memakai mode Password, Controller tetap meminta pengguna mengetik password secara manual.
