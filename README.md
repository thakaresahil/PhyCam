# PhyCam

An Android camera that coaches you to a better photo: whole-body poses that suit the scene, live
framing and level guidance, colour looks and studio-style lighting after capture. Everything runs on
the phone.

## Features

- **Pose coaching:** suggests a pose that fits what is in the scene (walls, steps, railings, benches),
  shows it as a ghost skeleton and coaches the subject into it one short cue at a time.
- **Camera placement:** guidance on height, tilt, distance, lens and which way to step for a plainer
  background.
- **Framing and light:** level guide, edge-cut warnings, face and light tips, and the sun's position
  for outdoor shots.
- **Prompt mode:** small actions (look over your shoulder, shift your weight) that get natural movement
  instead of a stiff pose.
- **Fusion capture:** a short burst aligned and merged on the GPU for a cleaner photo.
- **Looks and relighting:** LUT colour looks with skin protection, and post-capture studio lighting.
- **Heat aware:** coaching pauses when the phone runs hot.
- **Languages:** English and Hindi cues.

## Requirements

- Android Studio with the Android SDK (compile SDK 37)
- JDK 17 or newer (Android Studio's bundled JDK works; CI uses 21)
- A phone or emulator on Android 8.0 (API 26) or newer

## Build

```bash
./gradlew assembleDebug        # APKs in app/build/outputs/apk/debug/, one per CPU type
./gradlew test                 # unit tests
./gradlew installDebug         # install on a connected phone or emulator
```

Every push to `main` and every pull request is built, tested and linted by
[`.github/workflows/build.yml`](.github/workflows/build.yml).

## Permissions

| Permission | Why |
| --- | --- |
| Camera | The viewfinder and capture |
| Coarse location | Where the sun is, for outdoor light tips; asked the first time a photo is outdoors |
| Storage (Android 9 and older only) | Saving to the shared gallery |

## Testing away from the computer

The app keeps a usage log (taps, modes, captures, cues, heat, errors, timings; no photos or places) while
Settings → Testing → Usage log is on. It is capped at two 1 MB files. Pull it when the phone is back on USB:

```bash
adb pull /sdcard/Android/data/dev.phycam/files/logs
```

To check the phone stays cool during a long coaching session, run the heat test with the phone on USB
and PhyCam coaching a person in frame:

```bash
scripts/heat-run.sh 30         # minutes; passes if thermal status never goes above 2 (moderate)
```

## Pose library

Pose templates live in `core/poselib/src/main/resources/poses/`. The `posebuilder` tool writes new
ones, either from the built-in stick-figure drafts or from a frame of a recorded session:

```bash
./gradlew :tools:posebuilder:run --args="drafts core/poselib/src/main/resources/poses"
./gradlew :tools:posebuilder:run   # prints full usage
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
| `feature:gallery` | In-app photo grid |
| `feature:onboarding` | First-run pages |
| `testing:fixtures` | Test data and fakes |
| `tools:posebuilder` | Command-line tool that builds pose templates |

Shared Gradle setup lives in the convention plugins under `build-logic/`.

## Models

The on-device models in `core/perception/src/main/assets/` come from Google's
[MediaPipe](https://ai.google.dev/edge/mediapipe/solutions/guide) (pose landmarker, face landmarker,
selfie multi-class segmenter) and a DeepLabV3 MobileNetV2 scene segmenter trained on ADE20K, run with
[LiteRT](https://ai.google.dev/edge/litert).
