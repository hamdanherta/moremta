# Moremta

**Moremta** adalah aplikasi remote control HP Android melalui jaringan Wi-Fi/LAN lokal yang sama — tanpa internet, tanpa root, tanpa server cloud, dan tanpa telemetri.

## Struktur Monorepo

- `android/` — Aplikasi Android (Kotlin + Jetpack Compose Material 3), berperan sebagai **Host** (dikontrol) dan **Controller** (mengontrol HP lain).
- `windows/` — Aplikasi desktop Windows (Electron + React + TypeScript + Tailwind CSS + WebCodecs), berperan sebagai **Controller** untuk HP Android dan transfer file.
- `protocol/` — Spesifikasi protokol komunikasi (`PROTOCOL.md`) dan skema/vektor uji bersama antara Android dan Windows.
- `docs/` — Dokumentasi risiko teknis (`RISKS.md`), panduan build (`BUILD.md`), dan panduan pengguna (`PANDUAN.md`).

## Dokumen Utama

- [Spesifikasi Protokol](protocol/PROTOCOL.md)
- [Daftar Risiko & Batasan Teknis](docs/RISKS.md)
- [Pelacak Progres Proyek](PROGRESS.md)
