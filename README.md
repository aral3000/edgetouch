# EdgeTouch (Android 11+ / Rust + Thin Kotlin)

Assistive touch super ringan untuk Android 11+ (`arm64-v8a`, cocok untuk Unisoc UMS9230 / T606).

- **Idle**: garis tipis di tepi layar (kiri/kanan), tidak menghalangi konten.
- **Tap**: muncul strip vertikal 1 kolom (Lock Screen, Screenshot, Volume+, Volume-, Power Dialog), otomatis menutup setelah aksi atau tap di luar.
- **Hemat CPU & RAM**: `AccessibilityService` dengan `canRetrieveWindowContent="false"` dan tanpa dependency AndroidX/Compose.

## Cara Build APK

### Opsi A — GitHub Actions (Tanpa install Android SDK/NDK di PC)
1. Push folder ini ke repo GitHub.
2. Buka tab **Actions** -> **Build EdgeTouch APK** -> download artifact `EdgeTouch-arm64-debug`.
3. Install APK ke HP, lalu aktifkan **EdgeTouch** di *Pengaturan -> Aksesibilitas*.

### Opsi B — Build Lokal (Windows PowerShell)
Prasyarat: `rustup target add aarch64-linux-android`, `cargo install cargo-ndk`, Android SDK + NDK + JDK 17.
```powershell
.\build-apk.ps1
```
