# D.A.I — Dika Artificial Intelligence

An Android AI agent that observes the screen you allow it to see, plans with the model you connect, and performs real actions through the accessibility service. The agent core is Rust; the app is Kotlin and Jetpack Compose.

D.A.I is built for Android 10 through 17 (API 29–36) on `armeabi-v7a` and `arm64-v8a`.

## What works

| Area | Status |
| --- | --- |
| Kotlin/Compose app, 12 screens, dark/light themes | Built and compiled |
| Rust planning core with JNI bridge | 55 Rust tests passing; shared libraries packaged in both ABIs |
| Provider adapters (OpenAI, Anthropic, Gemini, OpenRouter, OpenAI-compatible, custom, local) | Compiled; HTTP requests are built in Rust and sent with OkHttp |
| API key storage | Android Keystore-backed `SecretStore`; keys are masked in UI and never logged |
| Agent loop: observe → plan → validate → confirm → act → verify | Implemented; refuses to report success without evidence |
| Accessibility observation and actions | Implemented; requires the user to enable the service |
| MediaProjection + ML Kit OCR fallback | Implemented; requires an explicit capture consent dialog |
| Overlay status pill with pause/stop | Implemented; requires "display over other apps" |
| Room history, memory and workflows | Implemented |
| Unit tests (JVM) | 6 passing |

**Not verified on a device.** No emulator or physical Android device was available in the build environment, so the UI, accessibility service, overlay, screen capture, OCR and an end-to-end agent run have not been observed working. See `docs/TEST-REPORT.md` for exactly what was and was not exercised.

## Build

Prerequisites: JDK 17, Android SDK with platform 35 and NDK 27, Rust with the Android targets, `cargo-ndk` is not required (the build script invokes the NDK linker directly).

```bash
# 1. Cross-compile the Rust core into jniLibs
ANDROID_NDK_HOME=/path/to/ndk/27.0.12077973 ./scripts/build-rust.sh

# 2. Unit tests and debug APK
cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.

More detail: [`docs/BUILD.md`](docs/BUILD.md) · [`docs/TEST-REPORT.md`](docs/TEST-REPORT.md) · [`docs/COMPATIBILITY.md`](docs/COMPATIBILITY.md).

## Connect a model

1. Open **Providers**, add a key for one provider, and keep it enabled.
2. Open **Models** and enable a model (or add the exact model id your provider serves).
3. Pick a default in **Models** or in **Settings**.
4. Grant the accessibility service and, for pixel fallback, screen capture consent.

D.A.I does not bundle or proxy a model. You pay your provider directly.

## Safety model

- The Rust core validates every action against current capabilities and risk before it can run.
- High-impact actions (sending, buying, deleting, changing system settings) pause for an explicit confirmation with a visible timeout.
- The planner must attach evidence to a success claim; unverified steps stay unverified.
- The agent is bounded by a step limit, has pause/resume, and an emergency stop that cancels the run.
- Keys live in the Android Keystore and are passed to the Rust core only for the duration of a request; they are never written to logs, history or memory.

## Layout

```
android/            Kotlin app, Compose UI, Room, services
core/               Rust agent core (planning, validation, memory, workflows, providers)
scripts/build-rust.sh
docs/
```

## License

No license file is included yet; treat the code as all rights reserved until one is chosen.
