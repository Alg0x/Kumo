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

- **Direct download (`v1.1.0`):** [Kumo-v1.1.0.apk](https://github.com/Alg0x/Kumo/releases/download/v1.1.0/Kumo-v1.1.0.apk)
- **All releases:** [GitHub Releases](https://github.com/Alg0x/Kumo/releases/latest)

---

## Features

- **Minimalist Pink UI with Light & Dark Mode**
  - Clean Material 3 interface with signature `#FF0066` flamingo branding and pink accent palette.
  - Instant **Light / Dark mode toggle** persisted across sessions (`SharedPreferences`), featuring true `#000000` AMOLED dark mode and soft `#FFF9FB` light mode.
  - Adaptive launcher icon with minimalist monoline flamingo artwork.

- **Interactive Library & Media File Manager (`MediaStore` + Scoped Storage)**
  - Scans internal storage and mounted SD cards, grouping videos by folder.
  - **List & Grid (1–4 columns) with Pinch-to-Zoom:** Smooth two-finger pinch-to-zoom gesture (plus quick toolbar toggle) with haptic feedback and animated item reordering (`animateItem()`).
  - **Sorting & Inline Search:** Sort by *Name*, *Date*, *Duration*, or *Size* (Ascending/Descending) and filter folders or videos in real time.
  - **Multi-Selection & Batch Operations:** Long-press to select items, *Select All / Clear*, total size counter, and floating contextual dock (**Move · Vault · Trash**).
  - **Move to Folders:** Move selected videos to existing folders or create new folders under `Movies/` with progress tracking and automatic rollback if cancelled.
  - **Temporary Trash:** Soft-delete videos to Trash (`MediaStore` Trash on Android 11+, private `noBackupFilesDir/kumo_trash` with 30-day expiry on Android 7–10) with **Restore** and **Empty Trash**.
  - **Private Vault with Biometric Lock:** Hide sensitive videos inside `noBackupFilesDir/kumo_vault` (excluded from backups and hidden from gallery scanners via `.nomedia`), protected by `BiometricPrompt` (`BIOMETRIC_STRONG` / device credential), `FLAG_SECURE` screenshot protection, auto-lock on `ON_STOP`, and an optional **Discreet Mode** (long-press the Kumo flamingo logo to open).

- **Edge-to-Edge Playback**
  - Full-screen immersive playback hiding system bars via `WindowInsetsControllerCompat`.
  - Auto-hiding HUD after 3 seconds of inactivity.

- **Playback Controls & Speed**
  - Center transport controls: Previous, Play/Pause, Next.
  - Interactive SeekBar with elapsed and total duration.
  - Playback speed selector: `0.5x`, `1.0x`, `1.25x`, `1.5x`, `2.0x`.

- **Subtitles Support (`.srt` & `.vtt`)**
  - Best-effort automatic detection of matching `.srt`/`.vtt` files in the same folder.
  - **CC** control to toggle subtitles on/off and manually load external `.srt` or `.vtt` files via Android's Storage Access Framework (`ActivityResultContracts.OpenDocument`).

- **Playback Modes**
  - **Shuffle:** Toggle random playback within the active folder.
  - **3-State Repeat Selector:**
    1. *Off* — Stops at the end of the current video (`pauseAtEndOfMediaItems = true`).
    2. *Repeat All* — Loops continuously through all videos in the folder.
    3. *Repeat One* — Loops the current video infinitely.

- **Touch Gestures & Screen Utilities**
  - **Left vertical swipe:** Adjusts window brightness.
  - **Right vertical swipe:** Adjusts media volume (`STREAM_MUSIC`).
  - **Double-tap left / right:** Seek `-10s` / `+10s` with visual feedback.
  - **Single tap:** Show/hide HUD.
  - **Touch Lock:** Disables all playback gestures and shows only a temporary floating unlock button on tap.
  - **Manual Orientation Toggle:** Switches between landscape (`SCREEN_ORIENTATION_SENSOR_LANDSCAPE`) and portrait (`SCREEN_ORIENTATION_PORTRAIT`) regardless of system auto-rotate.

---

## Architecture & Tech Stack

- **Language:** Kotlin 2.0
- **Architecture:** MVVM with `StateFlow` and Kotlin Coroutines
- **UI:** Jetpack Compose + Material 3 + Navigation Compose
- **Security:** AndroidX Biometric (`biometric:1.1.0`) + `FLAG_SECURE` + `noBackupFilesDir`
- **Media Engine:** AndroidX Media3 (`media3-exoplayer`, `media3-ui`, `media3-common`)
- **Thumbnails:** Coil + `coil-video` (Apache 2.0)

```text
app/src/main/java/com/kumo/player/
├── data/
│   ├── model/        # VideoItem, VideoFolder, LibraryModels
│   ├── preferences/  # ThemePreferences, LibraryPreferences
│   └── repository/   # MediaStoreVideoRepository, MediaFileOperationsRepository, VaultRepository
├── player/           # KumoPlayerController, SubtitleResolver, BiometricAuthHelper, PlaybackModels
├── viewmodel/        # LibraryViewModel, PlayerViewModel, ThemeViewModel, TrashViewModel, VaultViewModel
└── ui/
    ├── library/      # PermissionScreen, FolderListScreen, VideoListScreen, TrashScreen, VaultScreen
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
