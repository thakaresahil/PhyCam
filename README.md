# PhyCam

An Android camera that coaches you to a better photo: whole-body poses that suit the scene, live
framing and level guidance, colour looks and studio-style lighting after capture. Everything runs on
the phone.

## Requirements

- Android Studio with the Android SDK (compile SDK 37)
- JDK 17 or newer (Android Studio's bundled JDK works)
- A phone or emulator on Android 8.0 (API 26) or newer

## Build

```bash
./gradlew assembleDebug        # APK in app/build/outputs/apk/debug/
./gradlew test                 # unit tests
./gradlew installDebug         # install on a connected phone or emulator
```

## Testing away from the computer

The app keeps a usage log (taps, modes, captures, cues, heat, errors, timings; no photos or places) while
Settings → Testing → Usage log is on. It is capped at two 1 MB files. Pull it when the phone is back on USB:

```bash
adb pull /sdcard/Android/data/dev.phycam/files/logs
```

## Modules

| Module | Purpose |
| --- | --- |
| `app` | Application entry point and dependency graph |
| `core:model` | Shared types: landmarks, pose frames, sensor state, cues |
| `core:camera` | CameraX preview, analysis stream and capture |
| `core:sensors` | Roll, pitch, shake and sun position |
| `core:perception` | On-device models for pose, face, scene and props |
| `core:coach` | Pose matching and guidance rules (pure Kotlin) |
| `core:poselib` | Pose template format and library |
| `core:look` | LUT colour looks, relighting and GPU shaders |
| `core:gallery` | Saving originals and edits |
| `core:ui` | Theme and shared Compose components |
| `feature:viewfinder` | Camera screen and overlays |
| `feature:review` | Post-capture review and editing |
| `testing:fixtures` | Test data and fakes |
| `tools:posebuilder` | Command-line tool that builds pose templates |
