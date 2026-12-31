# Rilah Guard

Aplikasi **Android Native (Kotlin + Jetpack Compose)** dan **FastAPI Security Agent** untuk memantau keamanan VPS Ubuntu secara real-time, memodifikasi API & model AI penjaga keamanan langsung dari HP, menyetujui/menolak tindakan mitigasi (*Human-in-the-Loop*), serta mendukung pembaruan aplikasi langsung (**in-app OTA update** dengan verifikasi SHA-256).

## Fitur Utama

- **Dashboard Keamanan Live:** Skor keamanan deterministik (0–100), CPU/Load, RAM, Swap, Disk, status UFW & Fail2Ban, percobaan SSH gagal 24 jam, serta status layanan systemd, PM2, dan Docker.
- **Modifikasi API & Model AI dari HP:**
  - Mendukung **Token Harbor (via 9Router / Direct OpenAI-compatible)**, **Command Code CLI (VPS)**, dan **Google Gemini REST API**.
  - Mengubah Base URL, Model ID (dilengkapi tombol *List* untuk mengambil daftar model live), API Key, Temperature, System Prompt, Interval Auto-Scan, dan notifikasi Telegram.
- **Guardrails Anti-Prompt-Injection:**
  - AI tidak memiliki akses shell root bebas; hanya dapat memilih dari allowlist terbatas (`ban_ip`, `unban_ip`, `restart_service` khusus service terdaftar, `reload_caddy`).
  - Menolak pemblokiran IP privat, loopback, maupun IP admin saat ini.
  - **3 Mode Otonomi:** `Monitor Only`, `Semi-Auto` (auto-ban IP brute-force SSH terverifikasi + approval untuk aksi lain), dan `Full Approval`.
- **Keamanan Aplikasi Android:** Penyimpanan token terenkripsi (`EncryptedSharedPreferences` / Android Keystore) + kunci **Biometric / PIN**.
- **Self-Hosted In-App OTA Update:** Cek versi terbaru dari server VPS, unduh APK lewat HTTPS ber-autentikasi, verifikasi **SHA-256**, dan langsung memicu installer Android.

## Struktur Proyek

```text
rilah-guard/
├── android/          # Aplikasi Android Native (Kotlin + Jetpack Compose + Material 3)
└── backend/          # Security Agent API (Python FastAPI + Uvicorn + SQLite)
    ├── main.py
    ├── ai_engine.py
    ├── collector.py
    ├── executor.py
    ├── db.py
    └── .env.example
```

## Setup Singkat

### 1. Backend (VPS Ubuntu)
```bash
cd backend
python3 -m venv venv
./venv/bin/pip install -r requirements.txt
cp .env.example .env
# Edit .env (isi RILAH_GUARD_TOKEN, RILAH_GUARD_VPS_LABEL, dll.) lalu chmod 600 .env
./venv/bin/uvicorn main:app --host 127.0.0.1 --port 8095
```
Pasang di belakang reverse proxy HTTPS (seperti Caddy) dengan header keamanan ketat.

### 2. Android App
Buka folder `android/` di Android Studio atau build lewat Gradle:
```bash
cd android
./gradlew assembleDebug
```
APK hasil build berada di `android/app/build/outputs/apk/debug/app-debug.apk`.
