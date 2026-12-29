<p align="center">
  <img src="assets/logo.png" alt="Bakaal Capture Logo" width="96" />
</p>

<h1 align="center">Bakaal Capture</h1>

<p align="center">
  A lightweight Android floating overlay tool for instant <strong>Screenshots</strong>, <strong>Screen Recording</strong> (Mute, Media, Mic, and Media + Mic), and <strong>AI Answers</strong> (Google AI Studio).
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/Platform-Android%20(API%2026%2B)-3DDC84?logo=android&logoColor=white" />
  <img alt="Flutter" src="https://img.shields.io/badge/Flutter-Material%203-02569B?logo=flutter&logoColor=white" />
  <img alt="Kotlin" src="https://img.shields.io/badge/Native-Kotlin%20%2B%20MediaProjection-7F52FF?logo=kotlin&logoColor=white" />
  <img alt="AI" src="https://img.shields.io/badge/AI-Gemini%203.5%20Flash--Lite-8E75B2" />
</p>

---

## Overview

**Bakaal Capture** combines a clean **Flutter Material 3** control interface with a lightweight **Native Android (Kotlin)** foreground service (`OverlayService`). Tap **START** to float a draggable capture bubble over any app on your screen, giving you one-tap access to screenshots, multi-source screen recording, and real-time AI question answering.

> **Note:** System-wide floating overlays and `MediaProjection` screen capture are Android-specific capabilities. Bakaal Capture is designed for **Android 8.0+ (API 26+)**.

---

## Screenshots

### App Interface (Material 3)

| Home & Permissions | Built-in Gallery | Settings (Appearance & AI) | Settings (Recording & Icon) |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/home.jpg" width="200" alt="Home Screen" /> | <img src="docs/screenshots/gallery.jpg" width="200" alt="Gallery Screen" /> | <img src="docs/screenshots/settings_ai.jpg" width="200" alt="Settings AI & Appearance" /> | <img src="docs/screenshots/settings_recording.jpg" width="200" alt="Settings Recording & Icon" /> |

### Floating Overlay & AI Answers in Action

| 1. Analyzing Screen | 2. Instant Answer | 3. Answer Verified | 4. Tap-to-Hide Card |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/answers_analyzing.jpg" width="200" alt="Analyzing Screen" /> | <img src="docs/screenshots/answers_result.jpg" width="200" alt="Answer Result" /> | <img src="docs/screenshots/answers_verified.jpg" width="200" alt="Verified on Quiz" /> | <img src="docs/screenshots/answers_hidden.jpg" width="200" alt="Hidden Answer Card" /> |

---

## Key Features

### 1. Floating Overlay Bubble
- **Draggable Bubble:** Move the floating icon anywhere on screen.
- **Quick Action Menu:** Tap the bubble (or long-press while an Answer Card is active) to access **Screenshot**, **Record / Stop**, **Answers / Stop AI**, and **Close**.
- **Customizable Appearance:** Adjust floating icon size (`28 dp` – `72 dp`) and opacity (`10%` – `100%`) in real time from **Settings**.

### 2. Instant Screenshots
- Temporarily hides the floating overlay (`180ms`) before capturing so the bubble never appears in your screenshot.
- Saves high-resolution PNG images directly to `Pictures/OverlayCapture` via `MediaStore`.

### 3. Screen Recording (H.264 + AAC MP4)
- Powered by a lightweight `MediaCodec` + `MediaMuxer` pipeline (`MediaMuxerRecorder.kt`) with support for **720p** and **1080p** video profiles.
- **Four Audio Sources:**
  - **Mute (`none`)** — Video only.
  - **Media (`media`)** — Internal device audio via `AudioPlaybackCaptureConfiguration` (Android 10+).
  - **Mic (`mic`)** — Microphone audio.
  - **Media + Mic (`media_mic`)** — Real-time PCM16 mixing of internal playback audio and microphone input.
- Saves recordings directly to `Movies/OverlayCapture` with a live recording timer (`MM:SS`) on the floating bubble.

### 4. AI Answers (Google AI Studio)
- **Cloud Vision Engine (`AnswerEngine.kt`):** Uses **Gemini 3.5 Flash-Lite** (`gemini-3.5-flash-lite`) via your own Google AI Studio API key (`https://aistudio.google.com/apikey`).
- **On-Demand Analyze:** Tap **Answers** from the floating bubble menu or **Analyze** on the card header to capture and answer Multiple Choice, True/False, and written questions.
- **Non-Blocking Selectable Answer Card:**
  - Draggable overlay card (`FLAG_NOT_TOUCH_MODAL`) so you can still scroll and type in apps underneath.
  - **Selectable text** (long-press any part of an answer to select & copy), plus one-tap **Analyze**, **Copy**, and **Close (✕)** buttons.
  - **Tap-to-Hide / Tap-to-Resume:** Single-tap the floating bubble to hide only the Answer Card while keeping your icon and opacity intact; tap again to bring the card back.

### 5. Material 3 UI & Built-In Gallery
- **Theme System (`AppTheme`):** Full Google Material 3 `ColorScheme.fromSeed` with **System**, **Light**, and **Dark** appearance modes.
- **Three-Tab Navigation:** **Home** (Start/Stop & Permissions), **Gallery** (view, open, and delete captured screenshots & recordings), and **Settings** (Appearance, AI Answers, Recording, and Floating Icon).

---

## Architecture

```text
lib/
├── main.dart                         # App shell, lifecycle & NavigationBar (Home / Gallery / Settings)
├── core/theme/
│   ├── app_spacing.dart              # Material 3 4dp/8dp spacing & radius tokens
│   └── app_theme.dart                # Light & Dark Material 3 ThemeData
├── screens/
│   ├── home_screen.dart              # Start/Stop hero card & runtime permission checklist
│   ├── gallery_screen.dart           # MediaStore screenshots & recordings browser
│   └── settings_screen.dart          # Appearance, AI Answers (Google AI Studio), Recording & Icon controls
└── services/
    └── overlay_bridge.dart           # MethodChannel & EventChannel bridge to Android

android/app/src/main/kotlin/com/example/overlay_screen_recording/
├── MainActivity.kt                   # MethodChannel handlers & MediaStore queries
├── OverlayService.kt                 # Foreground service, WindowManager bubble, menu & Answer Card
├── ScreenCaptureManager.kt           # MediaProjection lifecycle, screenshots & persistent live frames
├── MediaMuxerRecorder.kt             # H.264 + AAC MediaCodec/MediaMuxer with Media/Mic audio mixing
├── AnswerEngine.kt                   # Gemini 3.5 Flash-Lite client for screen Q&A
├── CapturePermissionActivity.kt      # Transparent activity to refresh Android 14+ MediaProjection tokens
└── OverlayStateBus.kt                # Thread-safe shared state & EventChannel emitter
```

---

## Getting Started

### Prerequisites
- **Flutter SDK** (Dart `^3.14.0`)
- **Android Studio / Android SDK** (API 26+ device or emulator; physical Android device recommended for `MediaProjection` and GPU inference)

### Build & Run
```bash
flutter pub get
flutter analyze
flutter build apk --debug
```

To run directly on a connected Android device:
```bash
flutter run
```

---

## Permissions Used
- `SYSTEM_ALERT_WINDOW` — Display the floating bubble and Answer Card over other apps.
- `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MEDIA_PROJECTION` — Keep screen capture and overlay active reliably.
- `POST_NOTIFICATIONS` — Required foreground service notification on Android 13+.
- `RECORD_AUDIO` — Optional, required for **Mic** and **Media + Mic** screen recording.
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — Optional, prevents aggressive OEM battery savers from killing the overlay.
- `INTERNET` — Optional, used only when **Gemini API** cloud mode is selected.
