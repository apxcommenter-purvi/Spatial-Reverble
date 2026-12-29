# Spatial Reverb (Android — Kotlin + Jetpack Compose)

Minimal, **100% offline** **Material You** Android app that automatically matches your wallpaper theme and system dark/light mode.

- **Zero configuration**: Pick any `audio/*` file (up to 200 MB) and it auto-processes with the exact `main.js` Hall Reverb engine (original speed & pitch, RT60 2.8s, wet 58%, pre-delay 22ms, stereo width 1.25×, peak normalize -0.5 dB).
- **Automatic wallpaper colors**: Uses Android 12+ `dynamicDarkColorScheme` / `dynamicLightColorScheme` with `isSystemInDarkTheme()`.
- **Zero INTERNET permission** in `AndroidManifest.xml`.
- **Native file picker & saver**: `OpenDocument("audio/*")` and `CreateDocument("audio/wav")`.

## Build

Open this folder in **Android Studio**, let Gradle sync (JDK 17, SDK 35), and run on any Android 8.0+ (API 26+) device.
