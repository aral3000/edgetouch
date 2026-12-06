<div align="center">

# EdgeTouch

**An ultra-lightweight, zero-bloat Assistive Touch for Android 11+ built with Rust and pure Android Framework APIs.**

[![Build APK](https://github.com/aral3000/edgetouch/actions/workflows/build-apk.yml/badge.svg)](https://github.com/aral3000/edgetouch/actions/workflows/build-apk.yml)
[![Release](https://img.shields.io/github/v/release/aral3000/edgetouch?label=release)](https://github.com/aral3000/edgetouch/releases/latest)
[![APK Size](https://img.shields.io/badge/release%20APK-383%20KB-2563EB)](#architecture)
[![Android](https://img.shields.io/badge/Android-11%2B%20(API%2030)-3DDC84?logo=android&logoColor=white)](#installation)
[![Rust](https://img.shields.io/badge/core-Rust%20%2B%20JNI-000000?logo=rust)](#architecture)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

[Download APK (v1.0.0)](https://github.com/aral3000/edgetouch/releases/latest) · [Architecture](#architecture) · [Build from Source](#build-from-source)

</div>

---

## Why EdgeTouch?

Most Android Assistive Touch apps bundle ad SDKs, large floating circles that block content, and heavy UI toolkits. **EdgeTouch** takes the opposite approach:

- **Thin Edge Handle**: Docks as a `5dp × 68dp` translucent bar flush against the left or right screen edge (`16dp × 80dp` touch target) so it stays out of the way.
- **Single-Column Strip**: Tapping the handle expands a compact `48dp × 252dp` vertical strip with 5 hardware-replacing actions.
- **Zero-Bloat Stack**: **~383 KB** R8-minified release APK (`arm64-v8a`). No AndroidX, no Jetpack Compose, no `serde`, no internet permission.
- **Zero Background Wakeups**: Registers `accessibilityEventTypes=""` and `canRetrieveWindowContent="false"`, so Android never dispatches UI or text events to the service.

---

## Actions & Controls

| Slot | Action | Android API | Behavior |
| :--- | :--- | :--- | :--- |
| 1 | **Lock Screen** | `GLOBAL_ACTION_LOCK_SCREEN` | Collapses strip and locks screen immediately (biometrics remain intact) |
| 2 | **Screenshot** | `GLOBAL_ACTION_TAKE_SCREENSHOT` | Collapses and hides overlay for `160ms` before capture so the strip never photobombs |
| 3 | **Volume Up** | `AudioManager.ADJUST_RAISE` | Raises active stream volume with system UI |
| 4 | **Volume Down** | `AudioManager.ADJUST_LOWER` | Lowers active stream volume with system UI |
| 5 | **Power Dialog** | `GLOBAL_ACTION_POWER_DIALOG` | Opens native system power/restart menu |

**Auto-collapse**: The strip collapses automatically on action tap, outside touch (`FLAG_WATCH_OUTSIDE_TOUCH`), or after `4s` of idle time.

**Settings** (live preview):
- **Edge Side**: Left or Right
- **Vertical Position (`Y%`)**: `5%` – `95%` (clamped safely within system bar insets)
- **Handle Opacity**: `15%` – `100%`

---

## Architecture

```mermaid
flowchart LR
    subgraph Kotlin["Thin Kotlin Shell (Pure android.* SDK)"]
        A["MainActivity\n(3-Control Settings)"] -->|JNI| B["RustBridge"]
        C["EdgeTouchService\n(AccessibilityService)"] -->|TYPE_ACCESSIBILITY_OVERLAY| D["EdgeOverlayView\n(Custom Canvas)"]
        D -->|Tap / Outside / Action| C
        C -->|JNI| B
    end

    subgraph Rust["Rust Core (libedgetouch.so · opt-level='z', LTO, strip)"]
        B --> E["EngineState\n(Mutex + Bit-packed Config)"]
        E --> F["Geometry & Action Router\n(Y-clamp, 160ms Screenshot Delay)"]
        E --> G["Atomic Config Store\n(temp file + fs::rename)"]
    end
```

### Design Choices

| Layer | Choice | Rationale |
| :--- | :--- | :--- |
| **Core Engine** | Rust (`jni = "0.21"`) | Single external crate, bit-packed state (`i32`), atomic file persistence (`config.cfg`), and `panic = "abort"` |
| **Overlay Window** | `TYPE_ACCESSIBILITY_OVERLAY` | Trusted system overlay on Android 11+ without requesting `SYSTEM_ALERT_WINDOW` |
| **Rendering** | Native `android.view.View` + `Canvas` | Zero XML layout inflation, zero bitmap assets, vector icons drawn directly |
| **Permissions** | `BIND_ACCESSIBILITY_SERVICE` only | No network, storage, or device-admin permissions |

---

## Installation

1. Download **`EdgeTouch-arm64-release.apk`** from [Releases](https://github.com/aral3000/edgetouch/releases/latest).
2. Install the APK on your Android 11+ (`arm64-v8a`) device.
3. Open **EdgeTouch** and tap **Buka Pengaturan Aksesibilitas** (*Open Accessibility Settings*).
4. Enable **EdgeTouch** — the thin handle appears immediately on the screen edge.

---

## Build from Source

### Prerequisites
- Rust toolchain with `aarch64-linux-android` target (`rustup target add aarch64-linux-android`)
- [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk) (`cargo install cargo-ndk`)
- JDK 17, Android SDK (Platform 35), Android NDK, and Gradle 8.11+

### Steps

```powershell
# 1. Run Rust unit tests
cargo test --manifest-path rust-core/Cargo.toml

# 2. Build arm64-v8a .so and APK (Windows PowerShell)
.\build-apk.ps1 -BuildType Release
```

Or on Linux/macOS:

```bash
cd rust-core
cargo ndk -t arm64-v8a -o ../app/src/main/jniLibs build --release
cd ..
gradle assembleRelease
```

---

## License

Licensed under the [Apache License, Version 2.0](LICENSE).
