package com.example.app

import android.app.Application
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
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
import com.example.update.GitHubAppUpdater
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
            captureConsented = captureManager.isStealthVisionAvailable(),
            browserReady = true,
            userConfirmedHighImpact = userConfirmedHighImpact
        )
    }

    override suspend fun observeScreen(includeScreenshot: Boolean): ScreenObservation {
        val a11yService = DaiAccessibilityService.currentInstance()
        val a11yObs = a11yService?.captureSnapshot()
            ?: DaiAccessibilityService.latestObservation.value

        val needOcrOrFrame = includeScreenshot || (a11yObs != null && a11yObs.visibleItems.isEmpty())
        val frame = if (needOcrOrFrame && captureManager.isStealthVisionAvailable()) {
            FloatingOverlayService.withOverlayPassThrough {
                captureManager.captureStealthFrame()
            }
        } else null

        val ocrObs = if (frame != null) {
            try {
                captureManager.runOcrOnBitmap(frame, includeScreenshot, sourceTag = "STEALTH_A11Y_OCR")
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
            if (ocrObs != null) add("STEALTH_A11Y_OCR")
            if (browserState.extractedText.isNotBlank()) add("BROWSER_DOM")
        }
        val limitations = buildList {
            if (a11yObs == null) add("Accessibility Service is disabled or no external window snapshot available.")
            if (!captureManager.isStealthVisionAvailable()) add("Stealth Accessibility screenshot requires Android 11+ with Accessibility enabled.")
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
                    if (captureManager.isStealthVisionAvailable()) {
                        val frame = captureManager.captureStealthFrame()
                        if (frame != null) {
                            try {
                                captureManager.runOcrOnBitmap(frame, includeBase64 = false, sourceTag = "STEALTH_A11Y_OCR")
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
        val resolved = resolveInstalledAppMatch(appQuery)
            ?: return Result.failure(IllegalStateException("No installed launcher app matched \"${appQuery.trim()}\". Try LIST_INSTALLED_APPS to discover exact names."))
        val (label, pkg) = resolved
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(pkg)
            ?: return Result.failure(IllegalStateException("Cannot launch \"${appQuery.trim()}\" ($pkg)."))
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(launchIntent)
        delay(450)
        return Result.success("Launched $label ($pkg)")
    }

    private fun resolveInstalledAppMatch(appQuery: String): Pair<String, String>? {
        val rawQuery = appQuery.trim()
        if (rawQuery.isBlank()) return null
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
        if (pm.getLaunchIntentForPackage(query) != null) {
            return query to query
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
        } ?: return null
        return match.loadLabel(pm).toString().trim() to match.activityInfo.packageName
    }

    override suspend fun openAppInfo(appQuery: String): Result<String> {
        val (label, pkg) = resolveInstalledAppMatch(appQuery)
            ?: return Result.failure(IllegalStateException("No installed app matched \"$appQuery\" for App Info."))
        return runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            delay(350)
            "Opened App Info for $label ($pkg)"
        }
    }

    override suspend fun getDeviceStatus(): Result<String> {
        return runCatching {
            val batteryIntent = appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
            val pct = if (level >= 0) (level * 100) / scale else -1
            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            val networkDesc = when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Connected"
            }

            val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val volPct = if (audio != null) {
                val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / max
            } else -1
            val ringer = when (audio?.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                AudioManager.RINGER_MODE_NORMAL -> "Normal"
                else -> "Unknown"
            }

            val dm = appContext.resources.displayMetrics
            "Device Status — Battery: ${if (pct >= 0) "$pct%" else "N/A"} (${if (charging) "Charging" else "Discharging"}), " +
                "Network: $networkDesc, Media Volume: ${if (volPct >= 0) "$volPct%" else "N/A"}, " +
                "Ringer: $ringer, Display: ${dm.widthPixels}x${dm.heightPixels} (${dm.densityDpi}dpi)"
        }
    }

    override suspend fun setTimerOrAlarm(target: String, spec: String): Result<String> {
        return runCatching {
            val combined = "$target $spec".trim()
            val isAlarm = target.startsWith("alarm", ignoreCase = true) ||
                combined.contains(":") ||
                Regex("""\b(am|pm)\b""", RegexOption.IGNORE_CASE).containsMatchIn(combined)

            if (isAlarm) {
                val clean = combined.removePrefix("alarm:").trim()
                val match = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""", RegexOption.IGNORE_CASE).find(clean)
                var hour = match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 7
                val min = match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                val ampm = match?.groupValues?.getOrNull(3)?.lowercase().orEmpty()
                if (ampm == "pm" && hour in 1..11) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                hour = hour.coerceIn(0, 23)
                val safeMin = min.coerceIn(0, 59)

                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "D.A.I Alarm")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(intent)
                delay(300)
                "Opened Clock to set alarm for %02d:%02d".format(hour, safeMin)
            } else {
                val clean = combined.removePrefix("timer:").trim().lowercase()
                val num = Regex("""(\d+)""").find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 60
                val seconds = when {
                    clean.contains("hour") || clean.contains("jam") -> num * 3600
                    clean.contains("min") || clean.contains("menit") -> num * 60
                    clean.contains("sec") || clean.contains("detik") || clean.endsWith("s") -> num
                    else -> num * 60
                }.coerceIn(1, 86400)

                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "D.A.I Timer")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(intent)
                delay(300)
                "Opened Clock timer for ${seconds}s"
            }
        }
    }

    override suspend fun createCalendarEvent(title: String, description: String): Result<String> {
        return runCatching {
            val cleanTitle = title.trim().ifBlank { "D.A.I Event" }
            val startMs = System.currentTimeMillis() + 3_600_000L
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, cleanTitle)
                if (description.isNotBlank()) {
                    putExtra(CalendarContract.Events.DESCRIPTION, description.take(600))
                }
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 3_600_000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            delay(300)
            "Opened Calendar composer for \"$cleanTitle\""
        }
    }

    override suspend fun openDeepLink(uriString: String): Result<String> {
        val trimmed = uriString.trim()
        val parsed = Uri.parse(trimmed)
        val scheme = parsed.scheme?.lowercase().orEmpty()
        val allowedSchemes = setOf("https", "http", "geo", "mailto", "sms", "smsto", "tel", "market")
        if (scheme !in allowedSchemes) {
            return Result.failure(IllegalArgumentException("Blocked or unsupported URI scheme \"$scheme\". Allowed: $allowedSchemes"))
        }
        return runCatching {
            val action = if (scheme == "mailto" || scheme == "sms" || scheme == "smsto") {
                Intent.ACTION_SENDTO
            } else {
                Intent.ACTION_VIEW
            }
            val intent = Intent(action, parsed).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            delay(350)
            "Opened external app URI ($scheme)"
        }
    }

    override suspend fun playMediaSearch(query: String): Result<String> {
        val clean = query.trim().ifBlank { "music" }
        return runCatching {
            val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(SearchManager.QUERY, clean)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            delay(350)
            "Dispatched media search/play for \"$clean\""
        }
    }

    override suspend fun performSystemGlobalAction(mode: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return FloatingOverlayService.withOverlayPassThrough {
            svc.performSystemGlobalAction(mode)
        }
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

    override suspend fun browserNavigateControl(action: String): Result<String> =
        browserAdapter.navigateControl(action)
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
    val appUpdater = GitHubAppUpdater(context.applicationContext)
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
