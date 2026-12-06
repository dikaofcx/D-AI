# Building D.A.I

## Toolchain versions used for the recorded build

| Tool | Version |
| --- | --- |
| JDK | 17 (Temurin 17.0.21.1+2) |
| Android Gradle Plugin | 8.7.3 |
| Kotlin | 2.0.21 |
| KSP | 2.0.21-1.0.28 |
| Gradle | 8.9 (wrapper) |
| Compose BOM | 2024.10.01 |
| Room | 2.6.1 |
| Android compile/target SDK | 35 |
| Android min SDK | 29 |
| NDK | 27.0.12077973 |
| Rust | stable with `aarch64-linux-android` and `armv7-linux-androideabi` targets |

## 1. Environment

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.0.12077973"
```

The SDK needs `platforms;android-35` and `build-tools;35.0.0` (or newer).
Rust targets are added automatically by `scripts/build-rust.sh` through `rustup target add`.

## 2. Build the Rust core

```bash
./scripts/build-rust.sh
```

This builds `dai_core` in release mode for both Android ABIs and copies:

- `target/aarch64-linux-android/release/libdai_core.so` → `android/app/src/main/jniLibs/arm64-v8a/`
- `target/armv7-linux-androideabi/release/libdai_core.so` → `android/app/src/main/jniLibs/armeabi-v7a/`

The script fails if `ANDROID_NDK_HOME` is unset. Build the core before Gradle; the Android module packages whatever `.so` files are present in `jniLibs`.

## 3. Tests and APK

```bash
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Outputs:

- JVM test report: `android/app/build/reports/tests/testDebugUnitTest/index.html`
- APK: `android/app/build/outputs/apk/debug/app-debug.apk` (both ABIs, Rust core packaged)

Rust tests:

```bash
cargo test --workspace
```

## 4. Install

```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

Then in the app:

1. **Settings → Accessibility** opens the system accessibility settings; enable "D.A.I Agent".
2. **Screen Vision** asks for MediaProjection consent the first time you start capture.
3. **Settings → Display over other apps** enables the status pill.

The debug APK is signed with the default Android debug key. It is not suitable for distribution; configure a release keystore if you publish a build.

## 5. Signing a release build

Add a `release` signing config in `android/app/build.gradle.kts` (keystore path and passwords from environment variables or `local.properties`, never committed), then:

```bash
cd android
./gradlew :app:assembleRelease
```

`local.properties`, keystores and build outputs are ignored by `.gitignore`.

## Troubleshooting

- **`UnsatisfiedLinkError` / "core unavailable"**: the `.so` for the device ABI is missing. Re-run `scripts/build-rust.sh` and check `android/app/src/main/jniLibs/`.
- **`Room` schema errors after changing entities**: increase the database version and add a migration; destructive fallback is deliberately not enabled.
- **Gradle runs out of memory**: pass `-Dorg.gradle.jvmargs=-Xmx4g` or raise the value in `gradle.properties`.
- **KSP version mismatch**: KSP must match the Kotlin version (`2.0.21-1.0.28` for Kotlin 2.0.21).
