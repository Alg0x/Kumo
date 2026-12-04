# Kumo

**Kumo** is a minimalist, high-performance, 100% open-source local video player for Android, built with **Kotlin**, **Jetpack Compose (Material 3 AMOLED)**, and **AndroidX Media3 (ExoPlayer)**.

Zero ads, zero trackers, zero subscriptions, and zero proprietary bloat.

---

## Features

- **Local File Explorer (`MediaStore`)**
  - Scans internal storage and mounted SD cards, grouping videos by folder.
  - Displays video thumbnails, duration, resolution (`width×height`), file size, and file name.
  - Modern runtime permission handling: `READ_MEDIA_VIDEO` on Android 13+ (API 33+) and `READ_EXTERNAL_STORAGE` on older versions.

- **AMOLED Dark UI & Edge-to-Edge Playback**
  - True `#000000` AMOLED dark theme by default.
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
- **Media Engine:** AndroidX Media3 (`media3-exoplayer`, `media3-ui`, `media3-common`)
- **Thumbnails:** Coil + `coil-video` (Apache 2.0)

```text
app/src/main/java/com/kumo/player/
├── data/
│   ├── model/        # VideoItem, VideoFolder
│   └── repository/   # MediaStoreVideoRepository
├── player/           # KumoPlayerController, SubtitleResolver, PlaybackModels
├── viewmodel/        # LibraryViewModel, PlayerViewModel
└── ui/
    ├── library/      # PermissionScreen, FolderListScreen, VideoListScreen
    ├── navigation/   # KumoNavHost
    ├── player/       # PlayerScreen, PlayerHudOverlay, GestureOverlay, SystemUiUtils
    └── theme/        # AMOLED Color, Typography, Theme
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
