package com.example.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.view.KeyEvent
import com.example.accessibility.DaiAccessibilityService
import com.example.agent.AgentEnvironmentDriver
import com.example.agent.AgentOrchestrator
import com.example.bridge.PermissionSnapshot
import com.example.bridge.ScreenObservation
import com.example.browser.InternalWebViewBrowserAdapter
import com.example.capture.ScreenCaptureManager
import com.example.data.local.DaiDatabase
import com.example.data.repository.DaiRepository
import com.example.overlay.FloatingOverlayService
import com.example.permissions.PermissionMonitor
import com.example.providers.MultiProviderClient
import com.example.security.AppPreferencesStore
import com.example.security.EncryptedCredentialStore
import com.example.translation.TranslationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class AndroidAgentDriver(
    private val appContext: Context,
    private val permissionMonitor: PermissionMonitor,
    private val captureManager: ScreenCaptureManager,
    private val browserAdapter: InternalWebViewBrowserAdapter
) : AgentEnvironmentDriver {

    override fun currentPermissions(userConfirmedHighImpact: Boolean): PermissionSnapshot {
        return PermissionSnapshot(
            overlayGranted = permissionMonitor.isOverlayGranted(),
            accessibilityEnabled = permissionMonitor.isAccessibilityServiceEnabled(),
            captureConsented = captureManager.isProjectionActive.value,
            browserReady = true,
            userConfirmedHighImpact = userConfirmedHighImpact
        )
    }

    override suspend fun observeScreen(includeScreenshot: Boolean): ScreenObservation {
        val frame = if (captureManager.isProjectionActive.value) {
            FloatingOverlayService.withOverlayPassThrough {
                captureManager.captureSingleFrame()
            }
        } else null

        val a11yObs = DaiAccessibilityService.currentInstance()?.captureSnapshot()
            ?: DaiAccessibilityService.latestObservation.value

        val ocrObs = if (frame != null) {
            try {
                captureManager.runOcrOnBitmap(frame, includeScreenshot)
            } finally {
                if (!frame.isRecycled) frame.recycle()
            }
        } else null

        val browserState = browserAdapter.state.value
        val combinedItems = buildList {
            if (a11yObs != null) addAll(a11yObs.visibleItems)
            if (ocrObs != null) addAll(ocrObs.visibleItems)
        }
        val sources = buildList {
            if (a11yObs != null) add("ACCESSIBILITY")
            if (ocrObs != null) add("MEDIA_PROJECTION_OCR")
            if (browserState.extractedText.isNotBlank()) add("BROWSER_DOM")
        }
        val limitations = buildList {
            if (a11yObs == null) add("Accessibility Service is disabled or no external window snapshot available.")
            if (!captureManager.isProjectionActive.value) add("MediaProjection capture is not active.")
        }

        val combinedText = buildString {
            if (ocrObs != null && ocrObs.ocrFullText.isNotBlank()) appendLine(ocrObs.ocrFullText)
            if (browserState.extractedText.isNotBlank()) {
                appendLine("Browser URL: ${browserState.currentUrl}")
                appendLine(browserState.extractedText.take(2500))
            }
        }.trim()

        return ScreenObservation(
            observationId = "obs_${UUID.randomUUID().toString().take(8)}",
            timestamp = System.currentTimeMillis(),
            widthPx = a11yObs?.widthPx ?: ocrObs?.widthPx ?: 1080,
            heightPx = a11yObs?.heightPx ?: ocrObs?.heightPx ?: 2400,
            sourceTypes = sources.ifEmpty { listOf("METADATA_ONLY") },
            packageName = a11yObs?.packageName.orEmpty(),
            windowTitle = a11yObs?.windowTitle.orEmpty().ifBlank { browserState.pageTitle },
            visibleItems = combinedItems,
            ocrFullText = combinedText,
            captureLimitations = limitations,
            screenshotBase64 = if (includeScreenshot) ocrObs?.screenshotBase64 else null
        )
    }

    override suspend fun performAccessibilityTap(target: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            val direct = svc.tapTarget(target)
            if (direct.isSuccess) return@withOverlayPassThrough direct

            findOcrCenter(target)?.let { (cx, cy) ->
                svc.tapCoordinates(cx, cy).map {
                    "OCR-gesture tapped \"$target\" at (${cx.toInt()}, ${cy.toInt()})"
                }
            } ?: direct
        }
    }

    override suspend fun findAndTapTarget(target: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            repeat(4) { attempt ->
                val direct = svc.tapTarget(target)
                if (direct.isSuccess) {
                    return@withOverlayPassThrough direct.map { "$it (attempt ${attempt + 1})" }
                }
                findOcrCenter(target)?.let { (cx, cy) ->
                    return@withOverlayPassThrough svc.tapCoordinates(cx, cy).map {
                        "OCR-gesture tapped \"$target\" at (${cx.toInt()}, ${cy.toInt()}) on attempt ${attempt + 1}"
                    }
                }
                if (attempt < 3) {
                    svc.scrollWindow("down")
                    delay(420)
                    svc.captureSnapshot()
                    if (captureManager.isProjectionActive.value) {
                        val frame = captureManager.captureSingleFrame()
                        if (frame != null) {
                            try {
                                captureManager.runOcrOnBitmap(frame, includeBase64 = false)
                            } finally {
                                if (!frame.isRecycled) frame.recycle()
                            }
                        }
                    }
                }
            }
            Result.failure(IllegalStateException("Could not find \"$target\" on screen after scrolling 3 times."))
        }
    }

    override suspend fun performAccessibilityLongPress(target: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            val direct = svc.longPressTarget(target)
            if (direct.isSuccess) return@withOverlayPassThrough direct

            findOcrCenter(target)?.let { (cx, cy) ->
                svc.longPressCoordinates(cx, cy).map {
                    "OCR-gesture long-pressed \"$target\" at (${cx.toInt()}, ${cy.toInt()})"
                }
            } ?: direct
        }
    }

    override suspend fun performAccessibilityDoubleTap(target: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            val direct = svc.doubleTapTarget(target)
            if (direct.isSuccess) return@withOverlayPassThrough direct

            findOcrCenter(target)?.let { (cx, cy) ->
                svc.doubleTapCoordinates(cx, cy).map {
                    "OCR-gesture double-tapped \"$target\" at (${cx.toInt()}, ${cy.toInt()})"
                }
            } ?: direct
        }
    }

    override suspend fun performAccessibilityDrag(spec: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            svc.dragTargetOrCoords(spec)
        }
    }

    private fun findOcrCenter(target: String): Pair<Float, Float>? {
        val ocrMatch = listOfNotNull(
            captureManager.lastOcrObservation.value,
            DaiAccessibilityService.latestObservation.value
        )
            .flatMap { it.visibleItems }
            .firstOrNull { item ->
                val label = item.text.ifBlank { item.contentDescription }
                label.contains(target, ignoreCase = true) &&
                    item.right > item.left &&
                    item.bottom > item.top
            } ?: return null
        return ((ocrMatch.left + ocrMatch.right) / 2f) to ((ocrMatch.top + ocrMatch.bottom) / 2f)
    }

    override suspend fun performAccessibilityScroll(direction: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            svc.scrollWindow(direction)
        }
    }

    override suspend fun performAccessibilitySwipe(spec: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            svc.swipeGesture(spec)
        }
    }

    override suspend fun performAccessibilityInput(target: String, text: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            svc.inputText(target, text)
        }
    }

    override suspend fun performAccessibilityPressEnter(): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            svc.pressEnterOrSubmit()
        }
    }

    override suspend fun performAccessibilityClearText(target: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            svc.clearInputText(target)
        }
    }

    override suspend fun performAccessibilityBack(): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return svc.navigateBack()
    }

    override suspend fun performAccessibilityHome(): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return svc.navigateHome()
    }

    override suspend fun performAccessibilityRecents(): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return svc.openRecents()
    }

    override suspend fun openNotificationsOrQuickSettings(mode: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        val quick = mode.contains("quick", ignoreCase = true)
        return svc.openNotificationsPanel(quickSettings = quick)
    }

    override suspend fun performClipboardAction(action: String, text: String): Result<String> = withContext(Dispatchers.Main) {
        runCatching {
            val mgr = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: throw IllegalStateException("ClipboardManager unavailable")
            if (action.equals("copy", ignoreCase = true) && text.isNotBlank()) {
                mgr.setPrimaryClip(ClipData.newPlainText("D.A.I", text))
                "Copied ${text.length} chars to clipboard"
            } else {
                val clip = mgr.primaryClip
                val itemText = if (clip != null && clip.itemCount > 0) {
                    clip.getItemAt(0).coerceToText(appContext)?.toString().orEmpty()
                } else ""
                if (itemText.isBlank()) "Clipboard is empty" else "Clipboard text: ${itemText.take(600)}"
            }
        }
    }

    override suspend fun controlDeviceVolumeOrMedia(command: String): Result<String> {
        return runCatching {
            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: throw IllegalStateException("AudioManager unavailable")
            when (command.trim().lowercase()) {
                "volume_up" -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "Increased media volume"
                }
                "volume_down" -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "Decreased media volume"
                }
                "mute" -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    "Muted media volume"
                }
                "unmute" -> {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    "Unmuted media volume"
                }
                "media_next" -> {
                    dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_NEXT)
                    "Skipped to next media track"
                }
                "media_previous" -> {
                    dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    "Returned to previous media track"
                }
                else -> {
                    dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    "Toggled media play/pause"
                }
            }
        }
    }

    private fun dispatchMediaKey(audio: AudioManager, keyCode: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    override suspend fun openSystemSettings(section: String): Result<String> {
        return runCatching {
            val action = when (section.trim().lowercase()) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS
                "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                "display" -> Settings.ACTION_DISPLAY_SETTINGS
                "sound" -> Settings.ACTION_SOUND_SETTINGS
                "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
                "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
                "apps" -> Settings.ACTION_APPLICATION_SETTINGS
                "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
                "developer" -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                "security" -> Settings.ACTION_SECURITY_SETTINGS
                "date" -> Settings.ACTION_DATE_SETTINGS
                else -> Settings.ACTION_SETTINGS
            }
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            delay(350)
            "Opened Android $section settings"
        }
    }

    override suspend fun listInstalledApps(filter: String): Result<String> {
        return runCatching {
            val pm = appContext.packageManager
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
                .map { info ->
                    val label = info.loadLabel(pm).toString().trim()
                    val pkg = info.activityInfo.packageName
                    label to pkg
                }
                .distinctBy { it.second }
                .sortedBy { it.first.lowercase() }

            val cleanFilter = filter.trim()
            val filtered = if (cleanFilter.isBlank() ||
                cleanFilter.equals("all", true) ||
                cleanFilter.equals("apps", true)
            ) {
                apps
            } else {
                apps.filter { (label, pkg) ->
                    label.contains(cleanFilter, true) || pkg.contains(cleanFilter, true)
                }
            }
            if (filtered.isEmpty()) {
                "No installed launcher apps matched \"$cleanFilter\"."
            } else {
                "Installed apps (${filtered.size}): " +
                    filtered.take(30).joinToString(", ") { (label, pkg) -> "$label ($pkg)" }
            }
        }
    }

    override suspend fun launchInstalledApp(appQuery: String): Result<String> {
        val rawQuery = appQuery.trim()
        if (rawQuery.isBlank()) {
            return Result.failure(IllegalArgumentException("App name cannot be empty."))
        }
        val aliasMap = mapOf(
            "yt" to "youtube",
            "wa" to "whatsapp",
            "ig" to "instagram",
            "fb" to "facebook",
            "tt" to "tiktok",
            "tg" to "telegram",
            "tele" to "telegram",
            "gm" to "gmail",
            "play" to "vending",
            "play store" to "vending",
            "playstore" to "vending",
            "calc" to "calculator",
            "cam" to "camera",
            "notes" to "keep"
        )
        val query = aliasMap[rawQuery.lowercase()] ?: rawQuery

        val pm = appContext.packageManager
        val directIntent = pm.getLaunchIntentForPackage(query)
        if (directIntent != null) {
            directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(directIntent)
            delay(450)
            return Result.success("Launched package $query")
        }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
        val queryTokens = query.lowercase().split(Regex("""\s+""")).filter { it.length >= 2 }
        val match = candidates.firstOrNull { info ->
            val label = info.loadLabel(pm).toString()
            label.equals(query, ignoreCase = true) || info.activityInfo.packageName.equals(query, ignoreCase = true)
        } ?: candidates.firstOrNull { info ->
            val label = info.loadLabel(pm).toString()
            label.contains(query, ignoreCase = true) || info.activityInfo.packageName.contains(query, ignoreCase = true)
        } ?: candidates.firstOrNull { info ->
            val hay = "${info.loadLabel(pm)} ${info.activityInfo.packageName}".lowercase()
            queryTokens.isNotEmpty() && queryTokens.all { tok -> hay.contains(tok) }
        }

        if (match == null) {
            return Result.failure(IllegalStateException("No installed launcher app matched \"$rawQuery\". Try LIST_INSTALLED_APPS to discover exact names."))
        }
        val pkg = match.activityInfo.packageName
        val launchIntent = pm.getLaunchIntentForPackage(pkg)
            ?: return Result.failure(IllegalStateException("Cannot launch \"$rawQuery\" ($pkg)."))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(launchIntent)
        delay(450)
        return Result.success("Launched ${match.loadLabel(pm)} ($pkg)")
    }

    override suspend fun shareContent(text: String): Result<String> {
        val clean = text.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Nothing to share."))
        return runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, clean)
            }
            val chooser = Intent.createChooser(sendIntent, "Share via D.A.I").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(chooser)
            "Opened Android Share sheet (${clean.length} chars)"
        }
    }

    override suspend fun openDialer(number: String): Result<String> {
        return runCatching {
            val sanitized = number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
            val uri = if (sanitized.isNotBlank()) Uri.parse("tel:$sanitized") else Uri.parse("tel:")
            val dialIntent = Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(dialIntent)
            delay(300)
            if (sanitized.isNotBlank()) "Opened Phone Dialer with $sanitized" else "Opened Phone Dialer"
        }
    }

    override suspend fun browserOpen(url: String): Result<String> = browserAdapter.openUrl(url)

    override suspend fun browserExtract(): Result<String> = browserAdapter.extractPageText()

    override suspend fun browserClick(selectorOrText: String): Result<String> =
        browserAdapter.clickElementByText(selectorOrText)

    override suspend fun browserFill(selector: String, value: String): Result<String> =
        browserAdapter.fillInput(selector, value)

    override suspend fun browserScroll(): Result<String> =
        browserAdapter.scrollDown()
}

class DaiAppContainer(context: Context) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = DaiDatabase.getInstance(context)
    val credentialStore = EncryptedCredentialStore(context)
    val preferencesStore = AppPreferencesStore(context)
    val repository = DaiRepository(database, credentialStore)
    val providerClient = MultiProviderClient()
    val translationEngine = TranslationEngine(repository, providerClient)
    val permissionMonitor = PermissionMonitor(context)
    val captureManager = ScreenCaptureManager(context)
    val browserAdapter = InternalWebViewBrowserAdapter()
    val driver = AndroidAgentDriver(context.applicationContext, permissionMonitor, captureManager, browserAdapter)
    val orchestrator = AgentOrchestrator(
        repository = repository,
        preferencesStore = preferencesStore,
        providerClient = providerClient,
        translationEngine = translationEngine,
        driver = driver,
        scope = appScope
    )

    init {
        appScope.launch {
            repository.seedInitialCatalogIfEmpty()
        }
    }
}

class DaiApplication : Application() {
    lateinit var container: DaiAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DaiAppContainer(this)
    }
}
