# Compatibility and limits

## Android versions

`minSdk 29`, `targetSdk 35`, tested build against compile SDK 35. The app declares support for Android 10 through Android 17 (API 29–36). Android 17 preview behavior has not been exercised.

| Area | Android 10–11 | 12–13 | 14–15 | 16–17 |
| --- | --- | --- | --- | --- |
| Foreground service | Started with `startForegroundService`, notification required | Same | `foregroundServiceType` declared (`specialUse` for the agent, `mediaProjection` for capture) | Same; start-from-background restrictions apply |
| Accessibility service | User-enabled in Settings | Same; non-accessibility overlays blocked while service runs | Same | Same |
| Screen capture | MediaProjection consent per session | Same; token must be re-requested after process death | Same; one projection per app | Same |
| Overlay | `TYPE_APPLICATION_OVERLAY` + user grant | Same | Same | Same |
| Clipboard | Background read restricted | Same | Same | Same |
| Keystore | AES-GCM via Android Keystore | Same | Same | Same |

The app is compiled from a single module and uses no reflection on hidden APIs.

## ABIs

- `arm64-v8a` (most devices since 2017)
- `armeabi-v7a` (older 32-bit devices)

No `x86`/`x86_64` native library is packaged. Emulators without ARM translation cannot run the Rust core; the app reports "The Rust core library is not loaded on this device" instead of crashing.

## Hardware and OS features that change behavior

- **Accessibility observation** returns whatever the service can see: text, content descriptions, clickable bounds and editability. Some apps (banking, DRM video, games, password fields) mark content as not important for accessibility, so observation will be empty or partial. D.A.I surfaces those gaps in the observation's `limitations` list rather than guessing.
- **`FLAG_SECURE` windows cannot be captured.** OCR via MediaProjection produces a black frame; the app reports the failure.
- **OEM skins** (MIUI/HyperOS, ColorOS, One UI, EMUI) add their own permissions on top of Android's: autostart, "display pop-up windows while running in background", and battery optimization exemptions may be needed for the foreground agent to keep running.
- **Gesture navigation vs. 3-button navigation** changes the coordinates of system bars; observation reports display bounds, and the planner is told about the difference.
- **Multi-window / foldables** can produce more than one visible window. The accessibility bridge collects the active window; a second split-screen window may be observed only partially.
- **RTL layouts** are supported by the Compose UI; recorded OCR text bounds remain in screen coordinates.

## Deliberate product limits

- No bypassing of CAPTCHAs, payment confirmations, lock screens, or security prompts. High-risk actions require the user's confirmation.
- No background screen capture: MediaProjection is always user-consented per session and a persistent notification is shown.
- No cloud sync: history, memory and workflows stay in the local Room database.
- No bundled model credentials or proxy; a provider key is required for any model call.
- The agent works one task at a time. Starting a new task while one is active is refused until the current task is finished or cancelled.

## Known gaps in this build

- No instrumented/UI tests and no device verification (no emulator or device was available in the build environment). Everything below the Compose preview layer is unverified at runtime: accessibility actions, MediaProjection capture, ML Kit OCR, overlay rendering, Keystore round-trip, and multi-step agent runs.
- Localization: UI strings are English; no translations are included.
- The custom provider type requires an OpenAI-compatible endpoint with a base URL and (optionally) extra headers.
