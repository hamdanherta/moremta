# Panduan Build Moremta (Android & Windows)

## Prasyarat
- **JDK 17** (`C:\Program Files\Java\jdk-17`) untuk Gradle 9.7.1 & Android Gradle Plugin 8.10.1.
- **Android SDK** (`compileSdk 36`, `minSdk 29`).
- **Node.js 20+** & **npm 10+**.

## 1. Build Android (`Moremta.apk`)

### Membuat & Menyimpan Keystore Release
Keystore `android/moremta-release.jks` **tidak pernah di-commit ke Git** (`.gitignore` sudah memblokir `*.jks` dan `*.keystore`).
Simpan salinan cadangan `moremta-release.jks` di lokasi aman (password manager / drive terenkripsi) agar pembaruan versi berikutnya tetap kompatibel tanpa uninstall.

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
cd android
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
Copy-Item app\build\outputs\apk\release\app-release.apk ..\Moremta.apk -Force
```

## 2. Build Windows (`Moremta.exe`)

```powershell
cd windows
npm install
npm test
npm run dist:portable
Copy-Item release\Moremta.exe ..\Moremta.exe -Force
```

Untuk membuat installer NSIS selain versi portable:
```powershell
npm run dist:all
```

## 3. Lokasi Output
- `Moremta.apk` — diletakkan langsung di root folder proyek (`moremta/Moremta.apk`).
- `Moremta.exe` — diletakkan langsung di root folder proyek (`moremta/Moremta.exe`).
