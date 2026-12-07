# AGENTS.md — D.A.I (Dika Artificial Intelligence)

Master engineering guide, architecture reference, release/versioning policy, and full metadata specification for AI coding agents and maintainers working in this repository.

---

## 1. Project Identity & Complete Metadata

| Field | Exact Value | Notes / Constraints |
|---|---|---|
| **App Name (Launcher)** | `D.A.I` | Synced between `app/src/main/res/values/strings.xml` (`app_name`) and `metadata.json` (`name`). |
| **Full Product Name** | `D.A.I — Dika Artificial Intelligence` | `strings.xml` (`app_full_name`). |
| **Android `applicationId`** | `com.aistudio.daiassistant.dkmxpq` | **DO NOT CHANGE** after initial setup; changing it breaks upgrades and signing continuity. |
| **Android `namespace`** | `com.example` | **DO NOT CHANGE** or rename `app/src/main/java/com/example/` directories. |
| **Root Gradle Project Name** | `DAI` | Defined in `settings.gradle.kts`. |
| **Current Version Policy** | Defined in `/version.properties` (`1.1.0`, base `VERSION_CODE=110`) | **MANDATORY:** Bump `VERSION_PATCH`/`VERSION_MINOR`, `VERSION_CODE`, and `RELEASE_SUMMARY` on every fix or feature release. |
| **Default GitHub Repo** | `dikacodefx/D-AI` | Overridden automatically in CI by `GITHUB_REPOSITORY` -> `BuildConfig.DEFAULT_GITHUB_REPO`. |
| **Deep Link URI** | `dai://update/install?tag=<tag>&autoDownload=<bool>` | Handled by `.MainActivity` (`singleTop`). |
| **Min SDK** | `29` (Android 10) | Required for `PackageInstaller` modern flows, scoped app dirs, `AccessibilityService` gestures. |
| **Compile SDK** | `36` (`release(36) { minorApiLevel = 1 }`) | Android 16 / 16+ preview SDK alignment. |
| **Target SDK** | `36` | Must comply with Android 14–16 foreground service types, `PendingIntent` mutability, and 16KB ELF alignment. |
| **JVM Compile Target** | Java `11` (`compileOptions` in `app/build.gradle.kts`) | CI runner & Robolectric SDK 36 require **JDK 21** (`Temurin 21`). |
| **Gradle / AGP / Kotlin** | Gradle `9.3.1` • AGP `9.1.1` • Kotlin `2.4.21` • KSP `2.3.14` | Defined in `gradle/libs.versions.toml` and `gradle/wrapper/`. |
| **UI Toolkit** | Jetpack Compose BOM `2024.09.00` + Material 3 | 100% Compose in app screens; WindowManager native Views in `FloatingOverlayService`. |
| **Rust Core Crate** | `dai_core` v`1.0.0` (`core/Cargo.toml`) | Compiles to `libdai_core.so` via `cargo-ndk` (`armeabi-v7a`, `arm64-v8a`, `x86_64`) with 16KB page alignment. |
| **Test Runner** | `androidx.test.runner.AndroidJUnitRunner` + JUnit4 + Robolectric `4.16.1` | Do NOT write Espresso/instrumented emulator tests (`androidTest/`); use JVM + Robolectric tests in `app/src/test/`. |
| **AI Studio `metadata.json`** | Preserve `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` | Never remove `majorCapabilities`; never store API keys or Android config here. |

### `BuildConfig` Fields Exposed at Runtime (`app/build.gradle.kts`)
- `BuildConfig.APPLICATION_ID` (`"com.aistudio.daiassistant.dkmxpq"`)
- `BuildConfig.VERSION_NAME` (`"<MAJOR>.<MINOR>.<PATCH>"` locally or `"<MAJOR>.<MINOR>.<PATCH>.<GITHUB_RUN_NUMBER>"` in CI)
- `BuildConfig.VERSION_CODE` (`VERSION_CODE` locally or `VERSION_CODE + GITHUB_RUN_NUMBER` in CI)
- `BuildConfig.DEFAULT_GITHUB_REPO` (`"dikacodefx/D-AI"`)
- `BuildConfig.RELEASE_CHANNEL` (from `version.properties`, e.g., `"stable"`)
- `BuildConfig.RELEASE_SUMMARY` (from `version.properties`)
- `BuildConfig.GIT_COMMIT_SHA` (`GITHUB_SHA` 7-char prefix or `"local"`)
- `BuildConfig.BUILD_DATE_UTC` (`"yyyy-MM-dd HH:mm 'UTC'"`)

---

## 2. Mandatory Versioning & Release Rules (CRITICAL)

Every agent or maintainer making **any bugfix, feature addition, or release** MUST keep APK versions incremented and traceable:

1. **Edit `/version.properties` on every fix/feature PR or commit:**
   - Fix / patch change: increment `VERSION_PATCH` by `1` (e.g., `1.1.0` -> `1.1.1`).
   - New feature / UX change: increment `VERSION_MINOR` by `1` and reset `VERSION_PATCH=0` (e.g., `1.1.0` -> `1.2.0`).
   - Breaking / major milestone: increment `VERSION_MAJOR` and reset `MINOR`/`PATCH` to `0`.
   - **Always increment `VERSION_CODE`** cleanly (monotonic positive integer; Android rejects downgrades or same-`versionCode` APKs if `versionName` isn't higher).
   - Update `RELEASE_SUMMARY` with a clear single-line summary of changes.
2. **UI Version Visibility:**
   - **Home Hero Banner** (`HomeScreen`): Shows clickable version pill `v${BuildConfig.VERSION_NAME} • b${BuildConfig.VERSION_CODE}` (`testTag = "home_version_pill"`).
   - **Settings -> App Version & Auto-Update** (`SettingsScreen`): Shows full installed version (`VERSION_NAME`, `VERSION_CODE`, `RELEASE_CHANNEL`, `APPLICATION_ID`, `GIT_COMMIT_SHA`, `BUILD_DATE_UTC`, and `RELEASE_SUMMARY`).
3. **GitHub Actions CI Tagging & APK Naming (`/.github/workflows/ci.yml`):**
   - Reads `/version.properties`, sets `DAI_VERSION_CODE = BASE_CODE + GITHUB_RUN_NUMBER`, `DAI_VERSION_NAME = "${MAJOR}.${MINOR}.${PATCH}.${GITHUB_RUN_NUMBER}"`.
   - Outputs signed R8-minified APK: `DAI-v${VERSION_NAME}-b${VERSION_CODE}-release.apk`.
   - Verifies APK signature via `apksigner verify --verbose`.
   - Publishes GitHub Release (`make_latest: true`) tagged `v${MAJOR}.${MINOR}.${PATCH}-b${VERSION_CODE}` with SHA-256 checksum & metadata table.
4. **Updater Parser Compatibility:**
   - `GitHubAppUpdater.parseVersionCodeFromNames` parses `-b<versionCode>` / `build-<code` markers AND keeps backward compatibility with legacy `v1.0.<run>` releases.
   - Any changes to tag or APK filename formats MUST keep `parseVersionCodeFromNames` and unit tests in `DaiCoreAndSecurityTest.kt` green.

---

## 3. Complete Repository Directory & File Tree

```text
/
├── AGENTS.md                                # This master agent/developer reference
├── README.md                                # High-level project overview
├── version.properties                       # Canonical semantic version, versionCode, channel, release summary
├── metadata.json                            # AI Studio platform name/description/capabilities
├── settings.gradle.kts                      # Root Gradle project name ("DAI") & repositories
├── build.gradle.kts                         # Root Gradle plugin declarations
├── gradle.properties                        # JVM -Xmx4g, nonTransitiveRClass, caching, in-process Kotlin compiler
├── Cargo.toml                               # Root Cargo metadata wrapper
├── .env.example                             # Secrets Gradle Plugin defaults (never put real secrets here)
├── debug.keystore.base64                    # Base64 debug keystore (DO NOT MODIFY)
├── gradle/
│   ├── libs.versions.toml                   # Version catalog (AGP, Kotlin, KSP, Compose, Room, OkHttp, Moshi, ML Kit)
│   └── wrapper/                             # Gradle wrapper config (use `gradle` in AI Studio container, `./gradlew` in CI)
├── .github/
│   └── workflows/
│       └── ci.yml                           # Rust cargo-ndk build + JDK 21 unit tests + R8 release APK + GitHub Releases upload
├── core/                                    # Rust native agent core crate (`dai_core`)
│   ├── Cargo.toml                           # Dependencies: serde, serde_json, thiserror, jni
│   └── src/
│       ├── lib.rs                           # Crate exports & JNI entrypoint (`nativeDispatchEnvelope`)
│       ├── protocol.rs                      # Typed BridgeEnvelope, ToolKind, TaskState, AgentEvent serde models
│       ├── planner.rs                       # Multi-step intent planning & @last_output chaining rules
│       ├── validator.rs                     # Risk classification & permission gate enforcement
│       └── agent.rs                         # Core state transitions & bridge execution tests
└── app/
    ├── build.gradle.kts                     # Android module config, version.properties loader, signingConfigs (PROTECTED), deps
    ├── proguard-rules.pro                   # R8 keep rules for Moshi/JNI/Entities
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml          # Permissions, FileProvider, dai://update deep-link, services, receiver
        │   ├── res/
        │   │   ├── drawable/                # dai_orb_icon.jpg, img_hero_neural_backdrop.jpg, img_onboarding_orb.jpg, ic_launcher_*.xml
        │   │   ├── font/                    # inter.ttf, plus_jakarta_sans.ttf, jetbrains_mono.ttf
        │   │   ├── mipmap-*/                # Adaptive launcher icon densities & mipmap-anydpi-v26
        │   │   ├── values/                  # strings.xml, themes.xml, colors.xml
        │   │   └── xml/
        │   │       ├── backup_rules.xml
        │   │       ├── data_extraction_rules.xml
        │   │       ├── dai_accessibility_service_config.xml
        │   │       └── file_paths.xml       # Cache path `updates/` for FileProvider
        │   └── java/com/example/
        │       ├── MainActivity.kt          # Single-activity Compose root, DaiAppRoot, responsive rail/dock chrome, deep-link handler
        │       ├── app/
        │       │   └── DaiApplication.kt    # Application class & manual DI `DaiAppContainer`
        │       ├── accessibility/
        │       │   └── DaiAccessibilityService.kt # Stealth UI node capture, tap/long-press/double-tap/drag/swipe/scroll/input/global actions
        │       ├── agent/
        │       │   └── AgentOrchestrator.kt # 40-tool autonomous AI loop (plan -> execute -> observe diff -> replan), AgentDecisionParser
        │       ├── bridge/
        │       │   └── BridgeProtocol.kt    # Typed Kotlin <-> Rust bridge contract, NativeRustBridge, Kotlin fallback engine, ToolKind enum
        │       ├── browser/
        │       │   └── BrowserController.kt # InternalWebViewBrowserAdapter + Lite Mode heavy-asset/tracker blocking + JS DOM extract/click/fill
        │       ├── capture/
        │       │   └── ScreenCaptureManager.kt # Stealth Accessibility vision + Photo Picker ML Kit TextRecognition OCR (zero MediaProjection)
        │       ├── data/
        │       │   ├── local/
        │       │   │   ├── DaiDatabase.kt   # Room v1 database ("dai_assistant.db")
        │       │   │   ├── Entities.kt      # ProviderEntity, ModelEntity, TaskHistoryEntity, WorkflowEntity, MemoryEntity, ExecutionEventEntity, TranslationCacheEntity
        │       │   │   └── DaiDaos.kt       # Reactive Flow DAOs for all 7 tables
        │       │   └── repository/
        │       │       └── DaiRepository.kt # Seeds 7 default providers + catalog models, wraps DAOs + memory retention cleanup
        │       ├── navigation/
        │       │   └── DaiRoutes.kt         # 13 navigation route constants
        │       ├── overlay/
        │       │   └── FloatingOverlayService.kt # WindowManager floating orb + expandable mini console, drag-resize, alpha/hide logo, iOS spring physics
        │       ├── permissions/
        │       │   └── PermissionMonitor.kt # Checks & settings intents for Overlay, Accessibility, Stealth Capture, Notification
        │       ├── providers/
        │       │   └── ProviderClient.kt    # MultiProviderClient (Gemini/OpenAI/Anthropic/OpenRouter/Local), ProviderRouter, ProviderModelCatalog
        │       ├── security/
        │       │   ├── AppPreferencesStore.kt # DataStore preferences (theme, onboarding, overlay size/alpha, githubRepoSlug, autoCheckUpdates)
        │       │   ├── EncryptedCredentialStore.kt # Encrypted API key vault backed by Android Keystore
        │       │   └── KeystoreCryptoManager.kt # AES-GCM Keystore crypto + SecretRedactor scrubbing bearer/API keys
        │       ├── service/
        │       │   └── DaiForegroundService.kt # Persistent dataSync notification for running autonomous tasks (Pause/Resume/Emergency Stop)
        │       ├── translation/
        │       │   └── TranslationEngine.kt # LLM-backed + cached offline-aware text & screen-line translation
        │       ├── ui/
        │       │   ├── components/
        │       │   │   └── DaiComponents.kt # Shared M3 capsule buttons, floating pill dock, cards, modals, status pills, progress bar
        │       │   ├── screens/
        │       │   │   ├── OnboardingScreen.kt
        │       │   │   ├── HomeAndAgentScreens.kt
        │       │   │   ├── ProvidersAndModelsScreens.kt
        │       │   │   ├── VisionBrowserTranslationScreens.kt
        │       │   │   └── AutomationWorkflowsMemoryHistorySettingsScreens.kt
        │       │   ├── theme/
        │       │   │   ├── Color.kt         # Obsidian/Slate dark + crisp daylight palettes, DaiEmerald/DaiAmber/DaiCoralRed
        │       │   │   ├── DaiMotion.kt     # Spring damping/stiffness constants & IosSpringInterpolator
        │       │   │   ├── Theme.kt         # DaiTheme + Typography + Shapes
        │       │   │   └── Type.kt          # Local `.ttf` font families (Plus Jakarta Sans, Inter, JetBrains Mono)
        │       │   └── viewmodel/
        │       │       └── DaiViewModel.kt  # Main MVVM AndroidViewModel bridging UI flows, orchestrator, and auto-updater
        │       └── update/
        │           ├── GitHubAppUpdater.kt # GitHub Releases checker, Moshi JSON parser, APK verifier, PackageInstaller session uploader, deep-link parser
        │           ├── UpdateCheckerService.kt # Foreground-safe dataSync service checking releases & posting deep-linked update notifications
        │           └── UpdateInstallStatusReceiver.kt # BroadcastReceiver for PackageInstaller status + overlay cleanup on STATUS_PENDING_USER_ACTION
        └── test/java/com/example/
            ├── DaiCoreAndSecurityTest.kt    # Core unit tests (Bridge, 40 tools, DecisionParser, SecretRedactor, Catalog, Browser Lite, Updater, DeepLinks)
            ├── ExampleRobolectricTest.kt    # Robolectric UI/navigation CUJ tests (`@Config(sdk = [36], qualifiers = "w411dp-h915dp-xhdpi")`)
            └── ExampleUnitTest.kt           # Basic JUnit sanity test
```

---

## 4. Architecture & Subsystem Details

### 4.1 Dependency Graph & Initialization (`DaiApplication.kt`)
- **Manual Constructor Injection** via `DaiAppContainer` (no Hilt/Koin).
- Singletons created once on `Application.onCreate()`:
  - `DaiDatabase` -> `DaiRepository` (seeds default providers & `ProviderModelCatalog` presets on startup)
  - `KeystoreCryptoManager` -> `EncryptedCredentialStore`
  - `AppPreferencesStore` (DataStore)
  - `PermissionMonitor`
  - `ScreenCaptureManager` (Stealth Accessibility + ML Kit OCR)
  - `InternalWebViewBrowserAdapter`
  - `MultiProviderClient` + `ProviderRouter`
  - `TranslationEngine`
  - `ProtocolAgentCoreBridge`
  - `AgentOrchestrator`
  - `GitHubAppUpdater`

### 4.2 Navigation & Adaptive Chrome (`DaiRoutes.kt`, `MainActivity.kt`)
- **13 Compose Destinations:**
  `onboarding`, `home`, `agent`, `providers`, `models`, `browser`, `screen_vision`, `translation`, `automation`, `workflows`, `memory`, `history`, `settings`.
- **Adaptive Chrome:**
  - Compact widths (`< 600.dp`): Floating capsule bottom dock (`DaiFloatingPillDock`) covering top 5 tabs (`Home`, `Agent`, `Browser`, `Providers`, `Settings`) + TopAppBar Tune button opening `AllDestinationsSheet` for all modules.
  - Medium/Expanded widths (`>= 600.dp`): Switches to `NavigationRail`.
  - Dock hides automatically when IME keyboard is open or on `onboarding`.
- **Deep Link Routing:** `MainActivity` (`launchMode="singleTop"`) intercepts `dai://update/install?tag=...&autoDownload=true` in `onCreate` and `onNewIntent`, navigates to `DaiRoutes.SETTINGS`, and triggers `vm.handleUpdateDeepLink(...)`.

### 4.3 Autonomous Agent & 40 AI-Only Tools (`AgentOrchestrator.kt` + `BridgeProtocol.kt`)
- **Loop:** `User Goal` -> `Plan` (LLM JSON or deterministic `ProtocolAgentCoreBridge` rule fallback) -> `Validate Step` (permissions + `ActionRisk.HIGH_IMPACT` gate) -> `Execute Tool` -> `Capture UI Observation & Diff` (`uiFingerprint()`, `diffSummaryFrom()`) -> `Replan Loop` (up to multi-turn completion with `@last_output` parameter substitution).
- **Important Design Constraint:** Device automation tools (`tap`, `swipe`, `scroll`, `open_app`, `clipboard`, `device_status`, `calendar`, `timer`, `deep_link`, `browser_*`, etc.) are exclusively for **AI autonomous execution**, never exposed as manual utility buttons inside the floating overlay.
- **40 `ToolKind` Values:**
  - Screen & Gestures (14): `OBSERVE_SCREEN`, `ACCESSIBILITY_TAP`, `FIND_AND_TAP`, `ACCESSIBILITY_DOUBLE_TAP`, `ACCESSIBILITY_LONG_PRESS`, `ACCESSIBILITY_DRAG`, `ACCESSIBILITY_SCROLL`, `ACCESSIBILITY_SWIPE`, `ACCESSIBILITY_INPUT`, `ACCESSIBILITY_PRESS_ENTER`, `ACCESSIBILITY_CLEAR_TEXT`, `ACCESSIBILITY_BACK`, `ACCESSIBILITY_HOME`, `ACCESSIBILITY_RECENTS`.
  - System / Device Control (15): `OPEN_NOTIFICATIONS`, `CLIPBOARD_ACTION`, `DEVICE_VOLUME_MEDIA`, `OPEN_SYSTEM_SETTINGS`, `OPEN_APP`, `LIST_INSTALLED_APPS`, `OPEN_APP_INFO`, `GET_DEVICE_STATUS`, `SET_TIMER_ALARM`, `CREATE_CALENDAR_EVENT`, `OPEN_DEEP_LINK`, `MEDIA_PLAY_SEARCH`, `SYSTEM_GLOBAL_ACTION`, `SYSTEM_SHARE`, `OPEN_DIALER`.
  - Browser & Synthesis (7): `BROWSER_OPEN`, `BROWSER_EXTRACT`, `BROWSER_CLICK`, `BROWSER_FILL`, `BROWSER_NAVIGATE_CONTROL`, `TRANSLATE_SCREEN`, `SUMMARIZE_CONTEXT`.
  - Memory & Flow (4): `SEARCH_MEMORY`, `SAVE_MEMORY`, `WAIT_DELAY`, `COMPLETE_TASK`.

### 4.4 Floating Overlay & Stealth Vision (`FloatingOverlayService.kt`, `ScreenCaptureManager.kt`)
- **Stealth Screen Observation (Zero `MediaProjection`):**
  - Never use `MediaProjection` or "Share screen" casting dialogs (explicitly banned because Android apps detect screen casting and trigger security warnings).
  - Vision uses `DaiAccessibilityService` node hierarchy extraction (`VisibleTextItem` list + coordinates) AND `ActivityResultContracts.PickVisualMedia` + ML Kit Text Recognition OCR for user-picked images.
- **Floating Orb UI:**
  - Uses `DaiMotion` (`IosSpringInterpolator`) physics for expand/collapse, edge-snap, and press rebound.
  - Supports corner drag-to-resize (`overlayWidthDp` / `overlayHeightDp` persisted in `AppPreferencesStore`), logo opacity slider (`overlayLogoAlpha`), and hide/show orb logo toggle (`overlayLogoVisible`).
  - Automatically passes through touch (`withOverlayPassThrough`) when Accessibility taps underlying views, and **automatically stops** before `PackageInstaller` commits an update so Android's tapjacking/overlay security guard never blocks APK installation.

### 4.5 Multi-Provider Routing & Security (`providers/`, `security/`)
- Supported `ProviderType`s: `GEMINI`, `OPENAI`, `ANTHROPIC`, `OPENROUTER`, `OPENAI_COMPATIBLE`, `LOCAL` (`127.0.0.1:11434`), `CUSTOM`.
- Users can pick per-provider presets from `ProviderModelCatalog` or add/edit custom `ModelEntity` records with `supportsVision`, `supportsToolCalling`, `contextWindowTokens`, and `TaskCategory`.
- API keys are encrypted via Android Keystore (`AES/GCM/NoPadding`) inside `EncryptedCredentialStore`; logs/outputs are scrubbed with `SecretRedactor`.

### 4.6 Seamless In-App Auto-Updater (`update/`)
1. **`UpdateCheckerService`** (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`):
   - Queries `https://api.github.com/repos/<owner>/<repo>/releases/latest` (falls back to `/releases?per_page=3` non-draft).
   - Compares `parsedVersionCode > installedVersionCode`, semantic `compareVersionStrings`, and `lastInstalledReleaseAssetId`.
   - When an update exists and `POST_NOTIFICATIONS` is granted, posts a notification on channel `dai_app_updates` with deep-link `dai://update/install?tag=<tag>` and quick action `autoDownload=true`.
2. **`GitHubAppUpdater`**:
   - Allowlists only `https://` URLs hosted on `github.com`, `*.github.com`, or `*.githubusercontent.com`.
   - Parses GitHub JSON with **Moshi `Map`/`List` adapters** (avoid `org.json.JSONObject` in pure Kotlin utilities so JVM tests run without Android stubs, and avoid reflection DTOs to prevent R8 issues).
   - Verifies ZIP `PK` magic bytes, matching `packageName`, and extracts APK SHA-256 signing certificate (`GET_SIGNING_CERTIFICATES`) to warn before install if `ApkSignatureStatus.CONFLICTS_WITH_INSTALLED`.
   - Checks `canRequestPackageInstalls()` (opens `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` if missing), stops `FloatingOverlayService` if active, and streams APK bytes directly into `android.content.pm.PackageInstaller.Session` (`MODE_FULL_INSTALL`).
3. **`UpdateInstallStatusReceiver`**:
   - Receives `PendingIntent.FLAG_MUTABLE` explicit broadcast from `PackageInstaller.Session.commit()`.
   - Ensures `FloatingOverlayService` is stopped before calling `startActivity(confirmIntent)` on `STATUS_PENDING_USER_ACTION`, cleans cached APKs on `STATUS_SUCCESS`, and updates `AppUpdateUiState`.

---

## 5. Dependencies & Version Catalog (`gradle/libs.versions.toml`)

- **Core AndroidX:** `androidx-core-ktx` (`1.18.0`), `activity-compose` (`1.10.1`), `lifecycle-*` (`2.8.7`), `navigation-compose` (`2.8.9`), `datastore-preferences` (`1.1.7`).
- **Database:** `androidx-room-runtime` & `androidx-room-ktx` (`2.7.0`, KSP compiler).
- **Networking & JSON:** `okhttp` & `logging-interceptor` (`4.10.0`), `moshi-kotlin` (`1.15.2`).
- **On-Device ML:** `com.google.mlkit:text-recognition` (`16.0.1`).
- **Testing:** `junit` (`4.13.2`), `androidx.test:core` (`1.6.1`), `androidx.test.ext:junit` (`1.3.0`), `kotlinx-coroutines-test` (`1.10.2`), `robolectric` (`4.16.1`), `compose-ui-test-junit4`.
- **Disabled/Commented Unused Libraries in `app/build.gradle.kts`:** Firebase (`bom`/`ai`/`firestore`/`auth`), CameraX, Retrofit, Coil, Play Services Location, Accompanist Permissions. Keep unused libs commented out unless implementing those features to minimize APK size.

---

## 6. Permissions & Manifest Declarations (`AndroidManifest.xml`)

| Permission / Component | Purpose | Runtime Flow |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | LLM API calls, WebView browser, GitHub Releases updater | Install-time (normal) |
| `SYSTEM_ALERT_WINDOW` | `FloatingOverlayService` orb/console over apps | `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` |
| `BIND_ACCESSIBILITY_SERVICE` | `DaiAccessibilityService` stealth observation & gestures | `Settings.ACTION_ACCESSIBILITY_SETTINGS` |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | `DaiForegroundService`, `FloatingOverlayService`, `UpdateCheckerService` | Install-time + persistent notification |
| `POST_NOTIFICATIONS` | Task status + update notifications (Android 13+) | `ActivityResultContracts.RequestPermission()` in `OnboardingScreen` & `SettingsScreen` |
| `REQUEST_INSTALL_PACKAGES` | In-app `PackageInstaller` APK updates | `Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES` |
| `com.android.alarm.permission.SET_ALARM` | `SET_TIMER_ALARM` AI tool | Install-time / system intent |
| `FileProvider` (`${applicationId}.fileprovider`) | `@xml/file_paths` (`updates/`) | Internal only (`exported="false"`) |

---

## 7. Build, Test & CI/CD Workflows

### Local Verification (AI Studio Container & CLI)
- **NEVER run `./gradlew` in the AI Studio container** — always use `gradle` (or `compile_applet`).
- **Compile check:** Use `compile_applet` tool (do NOT run `gradle` in parallel with `compile_applet`).
- **Fast JVM Unit Tests:**
  ```bash
  gradle :app:testDebugUnitTest --tests com.example.DaiCoreAndSecurityTest --tests com.example.ExampleUnitTest --no-configuration-cache
  ```
- **Robolectric Tests (requires JDK 21 & network access to Maven Central for SDK 36 jar on first run):**
  ```bash
  gradle :app:testDebugUnitTest --no-configuration-cache
  ```
- **Rust Core Tests (when Rust toolchain is installed):**
  ```bash
  cargo test --manifest-path core/Cargo.toml
  ```

### GitHub Actions CI (`/.github/workflows/ci.yml`)
1. `rust-core` job: Runs `cargo test`, builds `armeabi-v7a`, `arm64-v8a`, `x86_64` `.so` libs via `cargo-ndk` with `RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"`.
2. `android-build-test` job: Uses **Temurin JDK 21**, `android-actions/setup-android@v3` with `packages: 'platform-tools'`, resolves `version.properties`, runs `./gradlew :app:testDebugUnitTest --no-configuration-cache`, restores/prepares signing keystore, runs `./gradlew :app:assembleRelease --no-configuration-cache`, verifies APK via `apksigner verify --verbose`, uploads artifact + publishes GitHub Release.
3. **Signing Continuity:**
   - Optional GitHub Repo Secrets: `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`.
   - When secrets are absent, CI uses `actions/cache@v4` (`key: dai-ci-release-keystore-v1`) on `~/.dai-ci-keystore/my-upload-key.jks` so every CI release shares the exact same signing key (enabling seamless in-place `PackageInstaller` upgrades once the user installs any build from that key).

---

## 8. Strict Guardrails for Future Agents

1. **DO NOT MODIFY `signingConfigs` (`release`, `debugConfig`) or `buildTypes.*.signingConfig`** in `app/build.gradle.kts`, and never touch `debug.keystore` / `debug.keystore.base64`.
2. **DO NOT CREATE `local.properties`** anywhere in the repo (container uses `ANDROID_SDK_ROOT`).
3. **DO NOT REMOVE `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API`** from `metadata.json`.
4. **DO NOT CHANGE `applicationId` or `namespace`** in `app/build.gradle.kts`.
5. **ALWAYS UPDATE `/version.properties`** (increment `VERSION_PATCH`/`MINOR`, `VERSION_CODE`, and `RELEASE_SUMMARY`) for every fix or feature before shipping a release.
6. **NEVER USE `MediaProjection` / share-screen APIs** — keep screen observation on Accessibility/OCR (`ScreenCaptureManager`) and APK installation on `PackageInstaller` (`GitHubAppUpdater`) with overlay teardown.
7. **ALWAYS ADD `Modifier.testTag("snake_case_name")`** and `contentDescription` on new interactive Compose controls.
8. **NEVER USE `org.json.JSONObject`** in pure Kotlin logic tested on JVM (`DaiCoreAndSecurityTest`); use `Moshi` instead.
