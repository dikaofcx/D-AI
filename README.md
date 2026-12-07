# D.A.I — Dika Artificial Intelligence

Autonomous Android AI assistant built for Android 10–17 (API 29–36) with Jetpack Compose, Material 3, Room, Android Keystore, AccessibilityService, MediaProjection + ML Kit OCR, isolated WebView browser automation, live screen translation, multi-provider routing, and a typed Kotlin <-> Rust bridge.

## Architecture

- **Android Layer (`app/src/main/java/com/example/`)**: Compose UI (`Home`, `Agent`, `Providers`, `Models`, `Browser`, `ScreenVision`, `Translation`, `Automation`, `Workflows`, `Memory`, `History`, `Settings`), WindowManager Floating Overlay, AccessibilityService, MediaProjection Screen Capture + ML Kit OCR, Keystore AES-GCM secret protection, Room persistence, OkHttp multi-provider adapters.
- **Rust Core (`core/`)**: Cargo workspace implementing `BridgeEnvelope`, `AgentEvent`, `TaskState`, `Planner`, and `ActionValidator` with JNI bindings (`Java_com_example_bridge_NativeRustBridge_nativeDispatchEnvelope`).
- **Runtime Bridge (`bridge/AgentCoreBridge.kt`)**: Typed protocol boundary supporting native `libdai_core.so` when built with Android NDK (`cargo ndk -t armeabi-v7a -t arm64-v8a`) and a protocol-identical Kotlin fallback engine when NDK native binaries are not bundled in the build environment.

## Environment & Build Limitations

- Building the Rust `.so` libraries requires `cargo`, `rustup` targets (`aarch64-linux-android`, `armv7-linux-androideabi`), and Android NDK (`cargo-ndk`). In environments without Rust/NDK installed, the Kotlin bridge engine executes the identical typed protocol and state machine.
- Compatibility across physical Android 10–17 devices must be verified per device/OEM before claiming runtime parity.
