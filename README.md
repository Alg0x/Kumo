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

- **Direct download (`v1.6.1`):** [Kumo-v1.6.1.apk](https://github.com/Alg0x/Kumo/releases/download/v1.6.1/Kumo-v1.6.1.apk)
- **All releases:** [GitHub Releases](https://github.com/Alg0x/Kumo/releases/latest)

---

## Features

- **Google Photos-Inspired Dynamic Pink UI (Light & Dark Mode)**
  - Two clean bottom tabs: **Videos** (unified all-videos timeline across your device + Material 3 Expressive pink **Shuffle Play All** floating action button) and **Biblioteca** (Bento quick cards for Trash & Vault + configurable folder views).
  - **Biblioteca View Modes (1–3 columns):** Switch folders between rows (`1 col`), medium albums (`2 cols`), or compact tiles (`3 cols`) via toolbar button or pinch-to-zoom, while Bento utility cards remain symmetrical.
  - **Clean TopAppBar & `⋮` Overflow Menu:** Quick access to **Favoritos (`N`)**, **Light / Dark theme toggle** (true `#000000` AMOLED dark & soft `#FFF9FB` light with `#FF0066` flamingo branding), and **Refresh library**.
  - Tactile press-scale animations, edge-to-edge rounded thumbnails (`14.dp`), pull-to-refresh (`PullToRefreshBox`), and an adaptive inverted monoline flamingo icon (`#000000` background with `#FF0066` pink silhouette).

- **Interactive Media Library, Favorites & File Manager (`MediaStore` + Scoped Storage)**
  - **Timeline & Date Headers:** Groups all device videos by *Hoy*, *Ayer*, *Esta semana*, and month/year when sorted by Date.
  - **List & Grid (1–4 columns) with Pinch-to-Zoom:** Smooth two-finger pinch-to-zoom gesture with haptic feedback and animated item reordering (`animateItem()`).
  - **Favorites (★):** Star/unstar videos directly from cards (`1–2` cols), the player HUD, or manage them in the dedicated **Favoritos** screen with sequential playback (`FAVORITES_BUCKET_ID`).
  - **Quick Filters, Sorting & Inline Search:** One-tap filter chips (*Todos · Recientes · HD / 4K · +5 min*), sort by *Name*, *Date*, *Duration*, or *Size* (Ascending/Descending), and live inline search.
  - **Multi-Selection & Safe Sharing:** Long-press to select items, *Select All / Clear*, total size counter, and floating contextual dock (**Move · Share · Vault · Trash**) with full `ClipData` multi-URI sharing (`content://` only, disabled in Vault & Trash).
  - **Move to Folders:** Move selected videos to existing folders or create new folders under `Movies/` with progress tracking, favorite ID migration (`oldId -> newId`), and automatic rollback if cancelled.
  - **Temporary Trash:** Soft-delete videos to Trash (`MediaStore` Trash on Android 11+, private `noBackupFilesDir/kumo_trash` with 30-day expiry on Android 7–10) with **Restore** and **Empty Trash**.

- **Private Vault with 4-Digit PIN & Biometric Lock**
  - Hide sensitive videos inside `noBackupFilesDir/kumo_vault` (excluded from backups and hidden from gallery scanners via `.nomedia`).
  - **Hybrid Unlock:** 4-digit numeric PIN keypad (`PBKDF2WithHmacSHA256`, 65,536 iterations, 16-byte random salt, constant-time verification, and persistent 30s lockout after 5 failed attempts) combined with `BiometricPrompt` (`BIOMETRIC_STRONG` / device credential).
  - **Active Privacy:** Centralized `FLAG_SECURE` screenshot protection (both in Vault and private playback), auto-lock on `ON_STOP`, disabled Coil disk/memory thumbnail cache (`CachePolicy.DISABLED`), and optional **Discreet Mode** (long-press the Kumo flamingo logo to open).

- **Instant-Start Edge-to-Edge Playback, Mini-Player, PiP & Gestures**
  - **Resilient Media3 Playback & Error Recovery:** Enables `DefaultRenderersFactory` software decoder fallback and tolerant `DefaultExtractorsFactory` seeking, properly detaches `PlayerView` surfaces on release (preventing black-screen hangs when reusing the shared player), performs 1 automatic recovery retry for transient decoder failures, and displays a Material 3 Expressive error card with **Retry** and **Next** actions.
  - **Persistent Mini-Player & Native Picture-in-Picture (PiP):** Minimizing a public video keeps playback alive in a floating `KumoMiniPlayerBar` (with thumbnail, title, live-scrubbable seekbar, Previous/Play-Pause/Next & close controls) styled for Light/AMOLED Dark modes; leaving the app enters native Android PiP (API 26+, strictly disabled for Private Vault videos).
  - **Live-Scrubbable `KumoSeekBar`:** Custom touch seekbar supporting both instant single-tap jumps and continuous finger-drag scrubbing with throttled live preview, expanding track/thumb animation, floating time pill, and zero snap-back.
  - Full-screen immersive playback (`WindowInsetsControllerCompat`) with auto-hiding HUD (3s), `0.5x`–`2.0x` playback speed, and Material 3 Expressive pink pill controls for **Shuffle**, **3-State Repeat** (*Off / List / One*), and **Manual Orientation** (*Portrait / Landscape*).
  - Manual `.srt`/`.vtt` picker via `ActivityResultContracts.OpenDocument`.
  - **Hold-to-2x Turbo Speed:** Press and hold anywhere on the player screen to temporarily boost playback to `2.0x` (with a pulsing `» 2.0x` pill and haptic tick); release to automatically restore your previous speed.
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
├── player/           # KumoPlayerController, SubtitleResolver, BiometricAuthHelper, VaultPinManager, VideoShareUtils, PlaybackModels
├── viewmodel/        # LibraryViewModel, PlayerViewModel, ThemeViewModel, TrashViewModel, VaultViewModel
└── ui/
    ├── library/      # HomeScreen, VideoListScreen, FavoritesScreen, TrashScreen, VaultScreen, LibraryComponents, PermissionScreen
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
