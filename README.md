<p align="center">
  <img src="docs/kumo-logo.png" alt="Kumo Logo" width="110" />
</p>

<h1 align="center">Kumo</h1>

<p align="center">
  Minimalist, high-performance, 100% open-source local video player &amp; media file manager for Android.<br />
  Built with <strong>Kotlin</strong>, <strong>Jetpack Compose (Material 3)</strong>, and <strong>AndroidX Media3 (ExoPlayer)</strong>.
</p>

Zero ads, zero trackers, zero subscriptions, and zero proprietary bloat.

---

## Download APK

- **Direct download (`v1.2.0`):** [Kumo-v1.2.0.apk](https://github.com/Alg0x/Kumo/releases/download/v1.2.0/Kumo-v1.2.0.apk)
- **All releases:** [GitHub Releases](https://github.com/Alg0x/Kumo/releases/latest)

---

## Features

- **Google Photos-Inspired Dynamic Pink UI (Light & Dark Mode)**
  - Two clean bottom tabs: **Videos** (unified all-videos timeline across your device) and **Biblioteca** (Bento quick cards for Trash & Vault + 2-column visual album grid with gradient scrims).
  - Instant **Light / Dark mode toggle** persisted across sessions (`SharedPreferences`), featuring true `#000000` AMOLED dark mode and soft `#FFF9FB` light mode with `#FF0066` flamingo branding.
  - Tactile press-scale animations, edge-to-edge rounded thumbnails (`14.dp`), pull-to-refresh (`PullToRefreshBox`), and an adaptive monoline flamingo icon.

- **Interactive Media Library & File Manager (`MediaStore` + Scoped Storage)**
  - **Timeline & Date Headers:** Groups all device videos by *Hoy*, *Ayer*, *Esta semana*, and month/year when sorted by Date.
  - **List & Grid (1–4 columns) with Pinch-to-Zoom:** Smooth two-finger pinch-to-zoom gesture with haptic feedback and animated item reordering (`animateItem()`).
  - **Quick Filters, Sorting & Inline Search:** One-tap filter chips (*Todos · Recientes · HD / 4K · +5 min*), sort by *Name*, *Date*, *Duration*, or *Size* (Ascending/Descending), and live inline search.
  - **Multi-Selection & Batch Operations:** Long-press to select items, *Select All / Clear*, total size counter, and floating contextual dock (**Move · Vault · Trash**).
  - **Move to Folders:** Move selected videos to existing folders or create new folders under `Movies/` with progress tracking and automatic rollback if cancelled.
  - **Temporary Trash:** Soft-delete videos to Trash (`MediaStore` Trash on Android 11+, private `noBackupFilesDir/kumo_trash` with 30-day expiry on Android 7–10) with **Restore** and **Empty Trash**.

- **Private Vault with 4-Digit PIN & Biometric Lock**
  - Hide sensitive videos inside `noBackupFilesDir/kumo_vault` (excluded from backups and hidden from gallery scanners via `.nomedia`).
  - **Hybrid Unlock:** 4-digit numeric PIN keypad (`PBKDF2WithHmacSHA256`, 65,536 iterations, 16-byte random salt, constant-time verification, and persistent 30s lockout after 5 failed attempts) combined with `BiometricPrompt` (`BIOMETRIC_STRONG` / device credential).
  - **Active Privacy:** Centralized `FLAG_SECURE` screenshot protection (both in Vault and private playback), auto-lock on `ON_STOP`, disabled Coil disk/memory thumbnail cache (`CachePolicy.DISABLED`), and optional **Discreet Mode** (long-press the Kumo flamingo logo to open).

- **Edge-to-Edge Playback, Subtitles & Gestures**
  - Full-screen immersive playback (`WindowInsetsControllerCompat`) with auto-hiding HUD (3s), `0.5x`–`2.0x` playback speed, Shuffle, and 3-state Repeat (*Off / Repeat All / Repeat One*).
  - Best-effort `.srt`/`.vtt` detection + manual picker via `ActivityResultContracts.OpenDocument`.
  - Left/right vertical swipes for brightness & volume, double-tap `±10s` seek, Touch Lock, and manual orientation toggle.

---

## Architecture & Tech Stack

- **Language:** Kotlin 2.0
- **Architecture:** MVVM with `StateFlow` and Kotlin Coroutines
- **UI:** Jetpack Compose + Material 3 + Navigation Compose
- **Security:** AndroidX Biometric (`biometric:1.1.0`) + `PBKDF2WithHmacSHA256` PIN + `FLAG_SECURE` + `noBackupFilesDir`
- **Media Engine:** AndroidX Media3 (`media3-exoplayer`, `media3-ui`, `media3-common`)
- **Thumbnails:** Coil + `coil-video` (Apache 2.0)

```text
app/src/main/java/com/kumo/player/
├── data/
│   ├── model/        # VideoItem, VideoFolder, LibraryModels
│   ├── preferences/  # ThemePreferences, LibraryPreferences
│   └── repository/   # MediaStoreVideoRepository, MediaFileOperationsRepository, VaultRepository
├── player/           # KumoPlayerController, SubtitleResolver, BiometricAuthHelper, VaultPinManager, PlaybackModels
├── viewmodel/        # LibraryViewModel, PlayerViewModel, ThemeViewModel, TrashViewModel, VaultViewModel
└── ui/
    ├── library/      # HomeScreen, VideoListScreen, TrashScreen, VaultScreen, LibraryComponents, PermissionScreen
    ├── navigation/   # KumoNavHost
    ├── player/       # PlayerScreen, PlayerHudOverlay, GestureOverlay, SystemUiUtils
    └── theme/        # Pink Light/Dark Color schemes, Typography, Theme
```

---

## Build from Source

### Prerequisites
- JDK 17
- Android SDK (API 35, `build-tools;35.0.0`)

### Compile Debug APK

```bash
git clone https://github.com/Alg0x/Kumo.git
cd Kumo
./gradlew testDebugUnitTest assembleDebug
```

The generated APK will be located at:
```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## License

Released under the [MIT License](LICENSE).
