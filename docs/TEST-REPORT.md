# Test report

Build date: 2026-12-06. Environment: Linux x86_64 CI container, JDK 17.0.21.1+2, Android SDK 35, NDK 27.0.12077973, Rust stable.

## What was executed

| Check | Command | Result |
| --- | --- | --- |
| Rust unit/integration tests | `cargo test --workspace` | **55 passed, 0 failed** |
| Kotlin JVM unit tests | `./gradlew :app:testDebugUnitTest` | **6 passed, 0 failed** |
| Kotlin compile (all modules, Compose UI) | `./gradlew :app:compileDebugKotlin` | **BUILD SUCCESSFUL** |
| Debug APK assembly | `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**, `app-debug.apk` 56 MB |
| Native libraries packaged | `unzip -l app-debug.apk \| grep libdai_core` | `lib/arm64-v8a/libdai_core.so` (741 KiB), `lib/armeabi-v7a/libdai_core.so` (502 KiB) |

The Kotlin tests cover: snake_case wire format for actions, unknown-field tolerance in provider/memory JSON, lossless `TaskState` round-trip including steps, active/terminal status classification, blank filtering in observation text, and omission of null optional fields.

The Rust tests cover, per module: planning prompt construction, decision parsing (including refusal to invent actions), risk classification, capability-aware action validation, command handling (pause/resume/cancel), confirmation requests, memory upsert/search scoring, workflow validation, and provider request/response shaping for each adapter.

## What was not executed

No Android device and no emulator were available in this environment, so **no runtime UI or platform behavior was observed**. Specifically unverified:

- Compose rendering of all 12 screens, navigation, dark/light themes, reduced motion, empty/loading/error states as they look on screen.
- Accessibility service registration, node-tree observation, and every action (tap, long-press, scroll, set text, back/home/recents, open app, open URL, notification).
- MediaProjection consent flow, screen capture, ML Kit OCR accuracy, and the "secure window" failure path.
- Keystore-backed API key storage round-trip and masking of keys in UI/logs.
- Overlay pill rendering, pause/stop buttons, and the confirmation dialog on top of other apps.
- Foreground service lifecycle, notification actions, and survival across app switches.
- Any real network request to OpenAI, Anthropic, Gemini, OpenRouter or a custom endpoint (no keys and no outbound verification was performed). Provider request construction is unit-tested in Rust, not sent.
- A complete agent run: observe → plan → validate → confirm → act → re-observe, including pause/resume/cancel/emergency stop and evidence-based success claims.

Compilation proves type-correct wiring; it does not prove these behaviors work. The features above should be treated as implemented-but-unverified until run on hardware.

## Reproducing

```bash
cargo test --workspace
ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.0.12077973 ./scripts/build-rust.sh
cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

`docs/BUILD.md` lists the exact toolchain versions. `docs/COMPATIBILITY.md` lists OS/OEM limitations.
