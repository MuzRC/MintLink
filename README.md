# MintLink

Jambatan wayarles ringan antara telefon **Android** (Kotlin + Jetpack Compose) dan laptop **Linux Mint Xfce** (Python FastAPI + WebSocket) dalam rangkaian Wi-Fi/LAN tempatan — tanpa perlu internet, akaun awan, atau kabel USB.

Direka mengikut sistem reka bentuk **AMOLED Dark Tonal Minimalism** (`#000000` latar utama, kad gelap bertona `#0D1117`/`#161B22`, aksen `#00E5FF` & `#00E676`, *progressive disclosure*, dan dwibahasa **English / Bahasa Melayu**).

---

## Ciri Utama

* **Pair Pantas Kod QR + Token Keselamatan:** Setiap sambungan HTTP dan WebSocket disahkan menggunakan `X-MintLink-Token` rawak yang dijana pada Linux Mint.
* **Pindahan Fail & Teks Dua Hala:** Muat naik fail berstrim daripada telefon terus ke `~/Downloads/MintLink` dengan notifikasi desktop, serta hantar teks atau fail daripada papan pemuka Linux Mint ke telefon.
* **Sync Papan Keratan Masa Nyata (WebSocket):** Salin teks di laptop atau telefon dan terima serta-merta dengan pelindung gelung gema (*echo guard*).
* **Kawalan Jauh & Terminal Linux/ADB:** Butang pantas volum, senyap, main/jeda media, kunci skrin, tidur (*suspend*), serta terminal arahan shell & ADB terus dari skrin telefon.
* **Kemas Kini Manual Dalam Aplikasi:** Semakan `version.json` daripada GitHub Releases, muat turun latar belakang dengan `PARTIAL_WAKE_LOCK` (kekal berjalan walau skrin padam), pengesahan SHA-256, dan auto-pasang selamat melalui `PackageInstaller.Session` tanpa *install freeze*.

---

## Pemasangan di Linux Mint Xfce

1. Pastikan folder repo berada di laptop (contoh `~/Projek/MintLink`) atau ekstrak `MintLink-Linux-vX.X.X.tar.gz` daripada **GitHub Releases**.
2. Jalankan pemasang automatik:
   ```bash
   bash ~/Projek/MintLink/linux-server/install.sh
   ```
3. Buka **MintLink** daripada **Menu Aplikasi Xfce** (papan pemuka tempatan akan terbuka di `http://127.0.0.1:8765/` bersama kod QR).
4. Arahan Terminal sokongan:
   * `~/.local/bin/mintlink cli` — jalankan dalam Terminal dan papar kod QR ASCII
   * `~/.local/bin/mintlink status` — semak status servis
   * `~/.local/bin/mintlink stop` — hentikan servis latar belakang
   * `bash ~/Projek/MintLink/linux-server/uninstall.sh` — buang pemasangan (fail di `~/Downloads/MintLink` dikekalkan)

---

## Pemasangan di Android

1. Muat turun fail `MintLink-vX.X.X-signed.apk` daripada halaman **GitHub Releases**.
2. Pasang APK di telefon Android (Android 8.0 / API 26 ke atas).
3. Pastikan telefon dan laptop Linux Mint berada dalam Wi-Fi atau *hotspot* yang sama.
4. Buka **MintLink** > tekan **Imbas QR** dan halakan kamera pada kod QR di laptop Linux Mint.

---

## Pembinaan Automatik (GitHub Actions)

Workflow `.github/workflows/build-apk.yml` membina APK *release* bertandatangan dan pakej `MintLink-Linux-vX.X.X.tar.gz` secara automatik setiap kali ada *push* ke branch `main`.

Tetapkan *Repository Secrets* berikut pada GitHub (`Settings > Secrets and variables > Actions`):
* `KEYSTORE_BASE64`
* `KEY_ALIAS`
* `STORE_PASSWORD`
* `KEY_PASSWORD`
* `GEMINI_API_KEY` *(pilihan: sandaran penjanaan release notes AI)*
