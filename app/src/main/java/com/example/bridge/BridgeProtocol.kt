package com.example.bridge

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

const val BRIDGE_SCHEMA_VERSION = 1

enum class MessageType {
    START_TASK,
    SUBMIT_OBSERVATION,
    CONFIRM_ACTION,
    PAUSE_TASK,
    RESUME_TASK,
    CANCEL_TASK,
    EMERGENCY_STOP,
    VALIDATE_WORKFLOW,
    ROUTE_MODEL
}

enum class BridgeErrorCode {
    INVALID_SCHEMA,
    UNKNOWN_MESSAGE,
    PERMISSION_MISSING,
    ACTION_BLOCKED,
    HIGH_IMPACT_CONFIRMATION_REQUIRED,
    PROVIDER_UNAVAILABLE,
    STATE_TRANSITION_INVALID,
    CANCELLED
}

enum class ToolKind(val label: String) {
    OBSERVE_SCREEN("Observe Screen"),
    ACCESSIBILITY_TAP("Tap UI Element"),
    FIND_AND_TAP("Find & Tap Element"),
    ACCESSIBILITY_DOUBLE_TAP("Double Tap Element"),
    ACCESSIBILITY_LONG_PRESS("Long Press Element"),
    ACCESSIBILITY_DRAG("Drag & Drop Element"),
    ACCESSIBILITY_SCROLL("Scroll View"),
    ACCESSIBILITY_SWIPE("Swipe Gesture"),
    ACCESSIBILITY_INPUT("Fill Text Field"),
    ACCESSIBILITY_PRESS_ENTER("Press Enter / Submit"),
    ACCESSIBILITY_CLEAR_TEXT("Clear Input Field"),
    ACCESSIBILITY_BACK("Navigate Back"),
    ACCESSIBILITY_HOME("Go Home"),
    ACCESSIBILITY_RECENTS("Open Recent Apps"),
    OPEN_NOTIFICATIONS("Open Notifications / Quick Settings"),
    CLIPBOARD_ACTION("Read or Copy Clipboard"),
    DEVICE_VOLUME_MEDIA("Control Volume & Media"),
    OPEN_SYSTEM_SETTINGS("Open Android Settings"),
    OPEN_APP("Launch App"),
    LIST_INSTALLED_APPS("Discover Installed Apps"),
    OPEN_APP_INFO("Open App Info / Storage"),
    GET_DEVICE_STATUS("Check Device Status"),
    SET_TIMER_ALARM("Set Timer or Alarm"),
    CREATE_CALENDAR_EVENT("Schedule Calendar Event"),
    OPEN_DEEP_LINK("Open App URI / Deep Link"),
    MEDIA_PLAY_SEARCH("Search & Play Media App"),
    SYSTEM_GLOBAL_ACTION("System Screenshot / Power / Split"),
    SYSTEM_SHARE("Share Content"),
    OPEN_DIALER("Open Phone Dialer"),
    BROWSER_OPEN("Open URL"),
    BROWSER_EXTRACT("Extract Page Content"),
    BROWSER_CLICK("Click Web Element"),
    BROWSER_FILL("Fill Web Form"),
    BROWSER_NAVIGATE_CONTROL("Browser Navigation Control"),
    TRANSLATE_SCREEN("Translate Visible Text"),
    SUMMARIZE_CONTEXT("Analyze & Synthesize"),
    SEARCH_MEMORY("Recall Saved Memory"),
    SAVE_MEMORY("Save to Memory"),
    WAIT_DELAY("Wait for UI Load"),
    COMPLETE_TASK("Complete Task")
}

enum class ActionRisk {
    LOW,
    MEDIUM,
    HIGH_IMPACT
}

enum class StepStatus {
    PENDING,
    RUNNING,
    VERIFIED,
    FAILED,
    SKIPPED,
    AWAITING_CONFIRMATION
}

enum class TaskStatus {
    IDLE,
    PLANNING,
    OBSERVING,
    EXECUTING,
    AWAITING_CONFIRMATION,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

@JsonClass(generateAdapter = true)
data class BridgeEnvelope(
    val requestId: String,
    val taskId: String,
    val messageType: MessageType,
    val payload: String,
    val createdAt: Long = System.currentTimeMillis(),
    val schemaVersion: Int = BRIDGE_SCHEMA_VERSION
)

data class VisibleTextItem(
    val text: String,
    val contentDescription: String = "",
    val className: String = "",
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isPassword: Boolean = false,
    val source: String = "ACCESSIBILITY"
)

data class ScreenObservation(
    val observationId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val widthPx: Int = 1080,
    val heightPx: Int = 2400,
    val sourceTypes: List<String> = emptyList(),
    val packageName: String = "",
    val windowTitle: String = "",
    val visibleItems: List<VisibleTextItem> = emptyList(),
    val ocrFullText: String = "",
    val captureLimitations: List<String> = emptyList(),
    val screenshotBase64: String? = null
) {
    fun toCompactPromptContext(includeScreenshotHint: Boolean): String {
        val sb = StringBuilder()
        sb.appendLine("Observation ID: $observationId")
        if (packageName.isNotBlank()) sb.appendLine("Active Package: $packageName")
        if (windowTitle.isNotBlank()) sb.appendLine("Window: $windowTitle")
        sb.appendLine("Sources: ${sourceTypes.joinToString(", ").ifBlank { "None" }}")
        if (captureLimitations.isNotEmpty()) {
            sb.appendLine("Limitations: ${captureLimitations.joinToString("; ")}")
        }
        val safeItems = visibleItems.filter { !it.isPassword }.take(40)
        if (safeItems.isNotEmpty()) {
            sb.appendLine("Visible UI Elements:")
            safeItems.forEachIndexed { idx, item ->
                val flags = buildList {
                    if (item.isClickable) add("clickable")
                    if (item.isEditable) add("editable")
                }.joinToString(",")
                val label = item.text.ifBlank { item.contentDescription }.take(140)
                if (label.isNotBlank()) {
                    sb.appendLine("${idx + 1}. [$flags] \"$label\" (${item.left},${item.top},${item.right},${item.bottom})")
                }
            }
        }
        if (ocrFullText.isNotBlank()) {
            sb.appendLine("OCR Text:")
            sb.appendLine(ocrFullText.take(2000))
        }
        if (includeScreenshotHint && screenshotBase64 != null) {
            sb.appendLine("Screenshot attached: yes")
        }
        return sb.toString()
    }

    fun uiFingerprint(): String {
        val visibleLabels = visibleItems
            .asSequence()
            .filter { !it.isPassword }
            .map { it.text.ifBlank { it.contentDescription }.trim() }
            .filter { it.isNotBlank() }
            .take(24)
            .joinToString("|")
        val ocrSample = ocrFullText.trim().take(240)
        return listOf(packageName, windowTitle, visibleItems.size.toString(), visibleLabels, ocrSample)
            .joinToString("::")
            .hashCode()
            .toString()
    }

    fun diffSummaryFrom(previous: ScreenObservation?): String {
        if (previous == null) return "[Screen state initialized: pkg=${packageName.ifBlank { "unknown" }}]"
        val changed = previous.uiFingerprint() != uiFingerprint()
        if (!changed) {
            return "[Screen changed: false | pkg=${packageName.ifBlank { "unknown" }}]"
        }
        val prevLabels = previous.visibleItems
            .asSequence()
            .filter { !it.isPassword }
            .map { it.text.ifBlank { it.contentDescription }.trim() }
            .filter { it.isNotBlank() }
            .toSet()
        val newlyVisible = visibleItems
            .asSequence()
            .filter { !it.isPassword }
            .map { it.text.ifBlank { it.contentDescription }.trim() }
            .filter { it.isNotBlank() && it !in prevLabels }
            .distinct()
            .take(5)
            .joinToString(", ")
        val deltaPart = if (newlyVisible.isNotBlank()) " | new: $newlyVisible" else ""
        return "[Screen changed: true | pkg=${packageName.ifBlank { "unknown" }}$deltaPart]"
    }
}

data class PlanStep(
    val stepId: String,
    val title: String,
    val tool: ToolKind,
    val target: String,
    val parametersJson: String = "{}",
    val expectedOutcome: String,
    val risk: ActionRisk = ActionRisk.LOW,
    val status: StepStatus = StepStatus.PENDING,
    val evidence: String = ""
)

data class TaskState(
    val taskId: String,
    val originalInstruction: String,
    val currentObjective: String,
    val planSteps: List<PlanStep>,
    val currentStepIndex: Int = 0,
    val observationReference: String? = null,
    val status: TaskStatus = TaskStatus.PLANNING,
    val retryCount: Int = 0,
    val maxRetries: Int = 2,
    val cancelled: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class PermissionSnapshot(
    val overlayGranted: Boolean,
    val accessibilityEnabled: Boolean,
    val captureConsented: Boolean,
    val browserReady: Boolean,
    val userConfirmedHighImpact: Boolean
)

data class ValidationOutcome(
    val allowed: Boolean,
    val errorCode: BridgeErrorCode? = null,
    val reason: String
)

sealed class AgentEvent(val taskId: String, val timestamp: Long) {
    class AgentStarted(taskId: String, val objective: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class ObservationReady(taskId: String, val observationId: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class PlanUpdated(taskId: String, val stepCount: Int, val currentStepIndex: Int, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class ActionStarted(taskId: String, val stepId: String, val tool: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class ActionFinished(taskId: String, val stepId: String, val evidence: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class ActionFailed(taskId: String, val stepId: String, val reason: String, val recoverable: Boolean, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class TaskPaused(taskId: String, val reason: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class TaskResumed(taskId: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class TaskCancelled(taskId: String, val emergency: Boolean, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class TaskCompleted(taskId: String, val summary: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
    class AgentError(taskId: String, val code: BridgeErrorCode, val message: String, ts: Long = System.currentTimeMillis()) : AgentEvent(taskId, ts)
}

interface AgentCoreBridge {
    val runtimeKind: String
    fun buildInitialPlan(instruction: String): List<PlanStep>
    fun classifyRisk(instruction: String): ActionRisk
    fun validateStep(step: PlanStep, perms: PermissionSnapshot): ValidationOutcome
    fun dispatchEnvelope(envelope: BridgeEnvelope): String
}

object NativeRustBridge {
    val isNativeLoaded: Boolean = try {
        System.loadLibrary("dai_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun nativeDispatchEnvelope(envelopeJson: String): String
}

class ProtocolAgentCoreBridge : AgentCoreBridge {
    override val runtimeKind: String =
        if (NativeRustBridge.isNativeLoaded) "Rust Native JNI (libdai_core.so)"
        else "Kotlin Protocol Core (Rust-parity fallback)"

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val envelopeAdapter = moshi.adapter(BridgeEnvelope::class.java)

    override fun dispatchEnvelope(envelope: BridgeEnvelope): String {
        val json = envelopeAdapter.toJson(envelope)
        if (NativeRustBridge.isNativeLoaded) {
            return NativeRustBridge.nativeDispatchEnvelope(json)
        }
        return json
    }

    override fun classifyRisk(instruction: String): ActionRisk {
        val lower = instruction.lowercase()
        val highImpactKeywords = listOf(
            "send", "kirim", "purchase", "buy", "beli", "pay", "bayar",
            "delete", "hapus", "password", "account", "transfer", "submit order"
        )
        return if (highImpactKeywords.any { lower.contains(it) }) {
            ActionRisk.HIGH_IMPACT
        } else {
            ActionRisk.LOW
        }
    }

    fun isActionGoal(instruction: String): Boolean {
        val lower = instruction.lowercase()
        val actionMarkers = listOf(
            "http://", "https://", "open ", "buka ", "launch ", "tap ", "click ", "klik ",
            "double tap", "double click", "long press", "hold ", "drag ", "seret ",
            "find and tap", "find and click", "scroll", "gulir", "swipe", "geser",
            "type ", "input ", "ketik ", "press enter", "clear input", "clear field",
            "go back", "go home", "recent apps", "quick settings", "notifications",
            "copy ", "salin ", "clipboard", "share ", "bagikan ", "dial ", "telepon ",
            "volume", "mute", "unmute", "sound ", "suara", "play music", "pause music", "play song", "putar lagu",
            "settings", "pengaturan", "remember ", "catat ", "recall ", "translate", "terjemah",
            "search ", "cari ", "list apps", "installed apps", "what apps", "daftar aplikasi",
            "device status", "battery", "baterai", "network status", "wifi", "bluetooth",
            "app info", "set timer", "timer ", "set alarm", "alarm ",
            "pasang alarm", "atur timer", "take screenshot", "screenshot", "split screen",
            "power menu", "lock screen", "kunci layar", "navigate to ", "directions to ", "maps ",
            "schedule ", "calendar event", "buat jadwal", "email ", "sms ", "browser back",
            "browser forward", "reload page", "extract links"
        )
        return actionMarkers.any { lower.contains(it) }
    }

    private fun splitActionClauses(instruction: String): List<String> {
        val primaryClauses = instruction.split(
            Regex("""\s+(?:and\s+then|then|lalu|kemudian)\s+|;\s*""", RegexOption.IGNORE_CASE)
        ).map { it.trim() }.filter { it.isNotBlank() }

        val actionVerbLookahead = """(?:open\s+app\s+info|open\s+app|buka\s+app|launch|open|buka|find\s+and\s+tap|find\s+and\s+click|cari\s+dan\s+klik|scroll\s+to|scroll\s+and\s+tap|scroll|gulir|swipe|geser|double\s+tap|double\s+click|long\s+press|long\s+click|drag|seret|tap|click|klik|type|input|ketik|press\s+enter|hit\s+enter|submit|clear\s+input|clear\s+field|clear\s+text|hapus\s+input|wait|tunggu|go\s+back|back|go\s+home|home|open\s+recent|recent\s+apps|recents|quick\s+settings|notifications|copy|salin|read\s+clipboard|share|bagikan|dial|telepon|translate|terjemah|remember|save\s+memory|ingat|catat|recall|search\s+memory|cari\s+memori|search|cari|volume|mute|unmute|play\s+music|pause\s+music|next\s+track|previous\s+track|play\s+song|putar\s+lagu|list\s+apps|installed\s+apps|check\s+device|device\s+status|check\s+battery|set\s+timer|set\s+alarm|pasang\s+alarm|atur\s+timer|take\s+screenshot|screenshot|split\s+screen|power\s+menu|lock\s+screen|navigate\s+to|directions\s+to|schedule|add\s+calendar|buat\s+jadwal|browser\s+back|browser\s+forward|reload\s+page|extract\s+links)\b"""
        val secondarySplitRegex = Regex(
            """(?:,\s*|(?<!\b(?:find|scroll|cari|gulir))\s+(?:and|dan)\s+)(?=$actionVerbLookahead)""",
            RegexOption.IGNORE_CASE
        )

        return primaryClauses.flatMap { segment ->
            segment.split(secondarySplitRegex).map { it.trim() }.filter { it.isNotBlank() }
        }
    }

    override fun buildInitialPlan(instruction: String): List<PlanStep> {
        val clauses = splitActionClauses(instruction)

        val steps = mutableListOf<PlanStep>()
        steps += PlanStep(
            stepId = "step_1",
            title = "Observe active screen and UI context",
            tool = ToolKind.OBSERVE_SCREEN,
            target = "active_window",
            expectedOutcome = "Structured observation captured with visible text or bounds"
        )

        val effectiveClauses = if (clauses.isEmpty()) listOf(instruction) else clauses.take(8)
        effectiveClauses.forEach { clause ->
            steps += buildSingleClauseSteps(clause)
        }

        return steps.take(12).mapIndexed { idx, step ->
            step.copy(stepId = "step_${idx + 1}")
        }
    }

    private fun buildSingleClauseSteps(instruction: String): List<PlanStep> {
        val lower = instruction.lowercase().trim()
        val steps = mutableListOf<PlanStep>()
        val inAppSearchMatch = Regex(
            """^(?:search|cari)\s+(.+?)\s+(?:in|on|di)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(instruction.trim())

        when {
            lower.contains("device status") || lower.contains("check battery") ||
                lower.contains("battery status") || lower.contains("network status") ||
                lower.contains("status baterai") || lower.contains("cek baterai") -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Read live device telemetry",
                    tool = ToolKind.GET_DEVICE_STATUS,
                    target = "all",
                    expectedOutcome = "Battery, network, volume, and screen metrics retrieved"
                )
            }
            lower.startsWith("app info ") || lower.startsWith("open app info ") ||
                lower.startsWith("info app ") || lower.startsWith("info aplikasi ") -> {
                val targetApp = instruction
                    .replace(Regex("""^(open\s+app\s+info|app\s+info|info\s+app|info\s+aplikasi)\s+(?:for|of|untuk)?\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "Settings" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open App Info for \"$targetApp\"",
                    tool = ToolKind.OPEN_APP_INFO,
                    target = targetApp,
                    expectedOutcome = "Android App Info screen opened"
                )
            }
            lower.contains("take screenshot") || lower == "screenshot" ||
                lower.contains("ambil screenshot") || lower.contains("split screen") ||
                lower.contains("power menu") || lower.contains("power dialog") ||
                lower.contains("lock screen") || lower.contains("kunci layar") ||
                lower.contains("dismiss notifications") || lower.contains("close notifications") -> {
                val mode = when {
                    lower.contains("split") -> "split_screen"
                    lower.contains("power") -> "power_dialog"
                    lower.contains("lock") || lower.contains("kunci") -> "lock_screen"
                    lower.contains("dismiss") || lower.contains("close notif") -> "dismiss_notifications"
                    else -> "screenshot"
                }
                val risk = if (mode == "power_dialog" || mode == "lock_screen") ActionRisk.HIGH_IMPACT else ActionRisk.LOW
                steps += PlanStep(
                    stepId = "step_x",
                    title = "System global action ($mode)",
                    tool = ToolKind.SYSTEM_GLOBAL_ACTION,
                    target = mode,
                    expectedOutcome = "System global action ($mode) triggered",
                    risk = risk
                )
            }
            lower.startsWith("set timer") || lower.startsWith("timer ") ||
                lower.startsWith("atur timer") || lower.startsWith("set alarm") ||
                lower.startsWith("alarm ") || lower.startsWith("pasang alarm") -> {
                val isAlarm = lower.contains("alarm")
                val payload = instruction
                    .replace(Regex("""^(set\s+timer|timer|atur\s+timer|set\s+alarm|alarm|pasang\s+alarm)\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { if (isAlarm) "07:00" else "60s" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = if (isAlarm) "Set Alarm ($payload)" else "Set Timer ($payload)",
                    tool = ToolKind.SET_TIMER_ALARM,
                    target = if (isAlarm) "alarm:$payload" else "timer:$payload",
                    parametersJson = moshi.adapter(Map::class.java).toJson(mapOf("spec" to payload)),
                    expectedOutcome = if (isAlarm) "Alarm configured via Android Clock" else "Timer started via Android Clock"
                )
            }
            lower.startsWith("schedule ") || lower.startsWith("add calendar") ||
                lower.startsWith("create calendar") || lower.startsWith("buat jadwal") -> {
                val title = instruction
                    .replace(Regex("""^(schedule\s+meeting|schedule\s+event|schedule|add\s+calendar\s+event|add\s+calendar|create\s+calendar\s+event|buat\s+jadwal)\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "D.A.I Event" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Create calendar event \"$title\"",
                    tool = ToolKind.CREATE_CALENDAR_EVENT,
                    target = title,
                    parametersJson = moshi.adapter(Map::class.java).toJson(mapOf("title" to title)),
                    expectedOutcome = "Calendar event composer opened"
                )
            }
            lower.startsWith("play song ") || lower.startsWith("play artist ") ||
                lower.startsWith("putar lagu ") || lower.startsWith("play track ") -> {
                val mediaQuery = instruction
                    .replace(Regex("""^(play\s+song|play\s+artist|play\s+track|putar\s+lagu)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "music" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Play \"$mediaQuery\" in media app",
                    tool = ToolKind.MEDIA_PLAY_SEARCH,
                    target = mediaQuery,
                    expectedOutcome = "Media player opened searching/playing \"$mediaQuery\""
                )
            }
            lower.startsWith("navigate to ") || lower.startsWith("directions to ") ||
                lower.startsWith("maps ") || lower.startsWith("rute ke ") ||
                lower.startsWith("email ") || lower.startsWith("compose email ") ||
                lower.startsWith("sms ") || lower.startsWith("text ") ||
                lower.startsWith("deep link ") || lower.startsWith("open uri ") -> {
                val uri = when {
                    lower.startsWith("navigate to ") || lower.startsWith("directions to ") ||
                        lower.startsWith("maps ") || lower.startsWith("rute ke ") -> {
                        val place = instruction.replace(Regex("""^(navigate\s+to|directions\s+to|maps|rute\s+ke)\s+""", RegexOption.IGNORE_CASE), "").trim()
                        "geo:0,0?q=" + java.net.URLEncoder.encode(place.ifBlank { "nearby" }, "UTF-8")
                    }
                    lower.startsWith("email ") || lower.startsWith("compose email ") -> {
                        val addr = instruction.replace(Regex("""^(compose\s+email|email)\s+""", RegexOption.IGNORE_CASE), "").trim()
                        if (addr.startsWith("mailto:", ignoreCase = true)) addr else "mailto:$addr"
                    }
                    lower.startsWith("sms ") || lower.startsWith("text ") -> {
                        val bodySpec = instruction.replace(Regex("""^(sms|text)\s+""", RegexOption.IGNORE_CASE), "").trim()
                        val parts = bodySpec.split(Regex("""\s+"""), limit = 2)
                        val num = parts.getOrNull(0).orEmpty()
                        val msg = parts.getOrNull(1).orEmpty()
                        if (msg.isNotBlank()) "smsto:$num?body=" + java.net.URLEncoder.encode(msg, "UTF-8") else "smsto:$num"
                    }
                    else -> instruction.replace(Regex("""^(deep\s+link|open\s+uri)\s+""", RegexOption.IGNORE_CASE), "").trim()
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open external app URI",
                    tool = ToolKind.OPEN_DEEP_LINK,
                    target = uri,
                    expectedOutcome = "Target Android app launched via URI"
                )
            }
            lower == "browser back" || lower == "browser forward" ||
                lower == "reload page" || lower == "refresh page" ||
                lower.contains("extract links") || lower == "browser scroll up" ||
                lower == "clear browser session" -> {
                val ctrlAction = when {
                    lower.contains("back") -> "back"
                    lower.contains("forward") -> "forward"
                    lower.contains("reload") || lower.contains("refresh") -> "reload"
                    lower.contains("links") -> "extract_links"
                    lower.contains("scroll up") -> "scroll_up"
                    else -> "clear_session"
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Browser control ($ctrlAction)",
                    tool = ToolKind.BROWSER_NAVIGATE_CONTROL,
                    target = ctrlAction,
                    expectedOutcome = "Browser navigation control ($ctrlAction) executed"
                )
            }
            lower.contains("list apps") || lower.contains("installed apps") ||
                lower.contains("what apps") || lower.contains("daftar aplikasi") -> {
                val filter = instruction
                    .replace(Regex("""^(list|show|check|find)?\s*(installed\s+)?(apps|applications|aplikasi)\s*(matching|like|for)?\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "all" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Discover installed apps ($filter)",
                    tool = ToolKind.LIST_INSTALLED_APPS,
                    target = filter,
                    expectedOutcome = "Installed launcher apps enumerated"
                )
            }
            inAppSearchMatch != null &&
                !inAppSearchMatch.groupValues[2].trim().equals("memory", ignoreCase = true) &&
                !inAppSearchMatch.groupValues[2].trim().equals("memori", ignoreCase = true) &&
                !inAppSearchMatch.groupValues[2].contains("http", ignoreCase = true) -> {
                val query = inAppSearchMatch.groupValues[1].trim()
                val appName = inAppSearchMatch.groupValues[2].trim()
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Launch \"$appName\"",
                    tool = ToolKind.OPEN_APP,
                    target = appName,
                    expectedOutcome = "$appName launched to foreground"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Wait 800ms for $appName UI",
                    tool = ToolKind.WAIT_DELAY,
                    target = "800",
                    expectedOutcome = "App UI settled"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Find and tap Search in $appName",
                    tool = ToolKind.FIND_AND_TAP,
                    target = "Search",
                    expectedOutcome = "Search input opened"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Enter search query \"$query\"",
                    tool = ToolKind.ACCESSIBILITY_INPUT,
                    target = "search",
                    parametersJson = moshi.adapter(Map::class.java).toJson(mapOf("text" to query)),
                    expectedOutcome = "Query typed into search field"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Submit search query",
                    tool = ToolKind.ACCESSIBILITY_PRESS_ENTER,
                    target = "active_field",
                    expectedOutcome = "Search results triggered"
                )
            }
            lower.startsWith("find and tap ") || lower.startsWith("find and click ") ||
                lower.startsWith("cari dan klik ") || lower.startsWith("scroll and tap ") ||
                lower.startsWith("scroll and click ") || lower.startsWith("scroll to ") ||
                lower.startsWith("gulir ke ") -> {
                val targetLabel = instruction
                    .replace(Regex("""^(find\s+and\s+tap|find\s+and\s+click|cari\s+dan\s+klik|scroll\s+and\s+tap|scroll\s+and\s+click|scroll\s+to|gulir\s+ke)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { instruction }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Find & tap \"$targetLabel\"",
                    tool = ToolKind.FIND_AND_TAP,
                    target = targetLabel,
                    expectedOutcome = "Target located (scrolling if needed) and tapped",
                    risk = classifyRisk(instruction)
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Re-observe screen after finding target",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Updated screen state captured"
                )
            }
            lower.contains("translate") || lower.contains("terjemah") -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Translate extracted visible text",
                    tool = ToolKind.TRANSLATE_SCREEN,
                    target = "visible_text",
                    expectedOutcome = "Translated segments rendered and cached"
                )
            }
            lower.contains("http://") || lower.contains("https://") -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open or navigate target web page",
                    tool = ToolKind.BROWSER_OPEN,
                    target = extractUrlOrSearch(instruction),
                    expectedOutcome = "Target page loaded in D.A.I Browser"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Extract page content and verify outcome",
                    tool = ToolKind.BROWSER_EXTRACT,
                    target = "document_body",
                    expectedOutcome = "Page content extracted and summarized"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Synthesize grounded task summary",
                    tool = ToolKind.SUMMARIZE_CONTEXT,
                    target = "browser_observation",
                    expectedOutcome = "Verified response ready for user",
                    risk = classifyRisk(instruction)
                )
            }
            lower.startsWith("wait ") || lower.startsWith("tunggu ") -> {
                val ms = lower.filter { it.isDigit() }.ifBlank { "1000" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Wait ${ms}ms for UI settle",
                    tool = ToolKind.WAIT_DELAY,
                    target = ms,
                    expectedOutcome = "UI refreshed after wait"
                )
            }
            lower.contains("clear input") || lower.contains("clear field") ||
                lower.contains("clear text") || lower.contains("hapus input") -> {
                val targetLabel = instruction
                    .replace(Regex("""^(clear input|clear field|clear text|hapus input)\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "input" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Clear input field ($targetLabel)",
                    tool = ToolKind.ACCESSIBILITY_CLEAR_TEXT,
                    target = targetLabel,
                    expectedOutcome = "Editable field cleared"
                )
            }
            lower == "enter" || lower.contains("press enter") || lower.contains("hit enter") ||
                lower.contains("tekan enter") || lower == "submit" -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Press Enter / Submit active field",
                    tool = ToolKind.ACCESSIBILITY_PRESS_ENTER,
                    target = "active_field",
                    expectedOutcome = "IME Enter or submit button triggered"
                )
            }
            lower.contains("type ") || lower.contains("input ") || lower.contains("ketik ") -> {
                val rawBody = instruction
                    .replace(Regex("""^(type|input|ketik)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                val textVal = rawBody.substringBefore(" into ", rawBody).substringBefore(" di ").trim()
                val fieldTarget = when {
                    rawBody.contains(" into ", ignoreCase = true) -> rawBody.substringAfter(" into ").trim()
                    rawBody.contains(" di ", ignoreCase = true) -> rawBody.substringAfter(" di ").trim()
                    else -> ""
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Enter text into ${fieldTarget.ifBlank { "active field" }}",
                    tool = ToolKind.ACCESSIBILITY_INPUT,
                    target = fieldTarget.ifBlank { "input" },
                    parametersJson = moshi.adapter(Map::class.java).toJson(mapOf("text" to textVal)),
                    expectedOutcome = "Text entered cleanly into non-password field",
                    risk = classifyRisk(instruction)
                )
            }
            lower.contains("double tap ") || lower.contains("double click ") ||
                lower.contains("ketuk 2x ") || lower.contains("klik 2x ") -> {
                val targetLabel = instruction
                    .replace(Regex("""^(double tap|double click|ketuk 2x|klik 2x)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { instruction }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Double-tap \"$targetLabel\"",
                    tool = ToolKind.ACCESSIBILITY_DOUBLE_TAP,
                    target = targetLabel,
                    expectedOutcome = "Target double-tapped naturally",
                    risk = classifyRisk(instruction)
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Re-observe screen after double-tap",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Updated screen state captured"
                )
            }
            lower.contains("long press ") || lower.contains("long click ") ||
                lower.contains("hold ") || lower.contains("tekan lama ") -> {
                val targetLabel = instruction
                    .replace(Regex("""^(long press|long click|hold|tekan lama)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { instruction }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Long-press \"$targetLabel\"",
                    tool = ToolKind.ACCESSIBILITY_LONG_PRESS,
                    target = targetLabel,
                    expectedOutcome = "Context menu or long-press state triggered",
                    risk = classifyRisk(instruction)
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Re-observe screen after long-press",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Updated UI captured"
                )
            }
            lower.startsWith("drag ") || lower.startsWith("seret ") -> {
                val spec = instruction
                    .replace(Regex("""^(drag|seret)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { instruction }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Drag \"$spec\"",
                    tool = ToolKind.ACCESSIBILITY_DRAG,
                    target = spec,
                    expectedOutcome = "Human curved drag-and-drop executed"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Re-observe screen after drag",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Updated layout captured"
                )
            }
            lower.contains("tap ") || lower.contains("click ") || lower.contains("klik ") -> {
                val targetLabel = instruction.substringAfter("tap ", "")
                    .ifBlank { instruction.substringAfter("click ", "") }
                    .ifBlank { instruction.substringAfter("klik ", "") }
                    .trim()
                    .ifBlank { instruction }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Tap \"$targetLabel\" via Accessibility",
                    tool = ToolKind.ACCESSIBILITY_TAP,
                    target = targetLabel,
                    expectedOutcome = "Target node tapped and UI state updated",
                    risk = classifyRisk(instruction)
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Re-observe screen to verify action",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Updated screen state confirmed"
                )
            }
            lower.contains("swipe ") || lower.contains("geser ") -> {
                val spec = instruction
                    .replace(Regex("""^(swipe|geser)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "up" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Swipe gesture ($spec)",
                    tool = ToolKind.ACCESSIBILITY_SWIPE,
                    target = spec,
                    expectedOutcome = "Swipe gesture dispatched on screen"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Re-observe screen after swipe",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Updated screen state captured"
                )
            }
            lower.contains("scroll") || lower.contains("gulir") -> {
                val dir = when {
                    lower.contains("up") || lower.contains("atas") || lower.contains("back") -> "up"
                    lower.contains("left") || lower.contains("kiri") -> "left"
                    lower.contains("right") || lower.contains("kanan") -> "right"
                    else -> "down"
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Scroll active screen ($dir)",
                    tool = ToolKind.ACCESSIBILITY_SCROLL,
                    target = dir,
                    expectedOutcome = "Scrollable container advanced ($dir)"
                )
            }
            lower.contains("recents") || lower.contains("recent apps") || lower.contains("aplikasi terbaru") -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open Recent Apps switcher",
                    tool = ToolKind.ACCESSIBILITY_RECENTS,
                    target = "system_recents",
                    expectedOutcome = "Recent apps overview opened"
                )
            }
            lower.contains("quick settings") || lower.contains("notifications") ||
                lower.contains("notifikasi") || lower.contains("panel kontrol") -> {
                val targetPanel = if (lower.contains("quick") || lower.contains("kontrol")) "quick_settings" else "notifications"
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open $targetPanel panel",
                    tool = ToolKind.OPEN_NOTIFICATIONS,
                    target = targetPanel,
                    expectedOutcome = "System $targetPanel panel expanded"
                )
            }
            lower == "home" || lower.contains("go home") || lower.contains("ke home") || lower.contains("beranda") -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Navigate to Home screen",
                    tool = ToolKind.ACCESSIBILITY_HOME,
                    target = "system_home",
                    expectedOutcome = "Device returned to launcher Home"
                )
            }
            lower == "back" || lower.contains("go back") || lower.contains("kembali") -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Navigate back via Accessibility",
                    tool = ToolKind.ACCESSIBILITY_BACK,
                    target = "system_back",
                    expectedOutcome = "Navigated to previous screen"
                )
            }
            lower.startsWith("share ") || lower.startsWith("bagikan ") -> {
                val rawPayload = instruction
                    .replace(Regex("""^(share|bagikan)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "Shared from D.A.I" }
                val payload = when (rawPayload.lowercase()) {
                    "summary", "result", "output", "this", "ringkasan", "hasil" -> "@last_output"
                    "screen", "screen text", "layar" -> "@screen_text"
                    "clipboard" -> "@clipboard"
                    else -> rawPayload
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Share content via Android sheet",
                    tool = ToolKind.SYSTEM_SHARE,
                    target = payload,
                    parametersJson = moshi.adapter(Map::class.java).toJson(mapOf("text" to payload)),
                    expectedOutcome = "Android Share sheet launched"
                )
            }
            lower.startsWith("dial ") || lower.startsWith("telepon ") || lower.contains("open dialer") -> {
                val num = instruction
                    .replace(Regex("""^(dial|telepon|open dialer)\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { "open" }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open Phone Dialer",
                    tool = ToolKind.OPEN_DIALER,
                    target = num,
                    expectedOutcome = "Android dialer opened with number pre-filled"
                )
            }
            lower.contains("clipboard") || lower.startsWith("copy ") || lower.startsWith("salin ") -> {
                val isCopy = (lower.startsWith("copy ") || lower.startsWith("salin ")) && !lower.contains("clipboard")
                val rawClipText = instruction
                    .replace(Regex("""^(copy|salin)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                val clipText = when (rawClipText.lowercase()) {
                    "summary", "result", "output", "this", "ringkasan", "hasil" -> "@last_output"
                    "screen", "screen text", "layar" -> "@screen_text"
                    else -> rawClipText
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = if (isCopy) "Copy text to Clipboard" else "Read Android Clipboard",
                    tool = ToolKind.CLIPBOARD_ACTION,
                    target = if (isCopy) "copy" else "read",
                    parametersJson = if (isCopy) moshi.adapter(Map::class.java).toJson(mapOf("text" to clipText)) else "{}",
                    expectedOutcome = if (isCopy) "Text copied to system clipboard" else "Clipboard contents retrieved"
                )
            }
            lower.contains("volume") || lower == "mute" || lower == "unmute" ||
                lower.contains("play music") || lower.contains("pause music") ||
                lower.contains("next track") || lower.contains("previous track") || lower.contains("suara") -> {
                val cmd = when {
                    lower.contains("mute") && !lower.contains("unmute") -> "mute"
                    lower.contains("unmute") -> "unmute"
                    lower.contains("down") || lower.contains("lower") || lower.contains("turun") || lower.contains("kecil") -> "volume_down"
                    lower.contains("next") -> "media_next"
                    lower.contains("prev") -> "media_previous"
                    lower.contains("play") || lower.contains("pause") -> "media_play_pause"
                    else -> "volume_up"
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Media & Volume control ($cmd)",
                    tool = ToolKind.DEVICE_VOLUME_MEDIA,
                    target = cmd,
                    expectedOutcome = "Device audio/media control executed"
                )
            }
            lower.contains("wifi settings") || lower.contains("bluetooth settings") ||
                lower.contains("display settings") || lower.contains("battery settings") ||
                lower.contains("sound settings") || lower.contains("location settings") ||
                lower.contains("apps settings") || lower.contains("security settings") ||
                lower.contains("developer settings") || lower.contains("accessibility settings") ||
                lower.contains("open settings") || lower.contains("buka pengaturan") -> {
                val section = when {
                    lower.contains("wifi") -> "wifi"
                    lower.contains("bluetooth") -> "bluetooth"
                    lower.contains("display") -> "display"
                    lower.contains("battery") -> "battery"
                    lower.contains("sound") -> "sound"
                    lower.contains("location") -> "location"
                    lower.contains("apps") -> "apps"
                    lower.contains("security") -> "security"
                    lower.contains("developer") -> "developer"
                    lower.contains("accessibility") -> "accessibility"
                    else -> "main"
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open Android $section settings",
                    tool = ToolKind.OPEN_SYSTEM_SETTINGS,
                    target = section,
                    expectedOutcome = "Target system settings screen opened"
                )
            }
            lower == "open browser" || lower == "buka browser" -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open D.A.I Lightweight Browser",
                    tool = ToolKind.BROWSER_OPEN,
                    target = "https://en.wikipedia.org",
                    expectedOutcome = "Built-in browser loaded cleanly"
                )
            }
            lower.startsWith("open app ") || lower.startsWith("buka app ") || lower.startsWith("launch ") ||
                (lower.startsWith("buka ") && !lower.contains(".") && !lower.contains("http") && !lower.contains("browser")) ||
                (lower.startsWith("open ") && !lower.contains(".") && !lower.contains("http") && !lower.contains("browser")) -> {
                val appTarget = instruction
                    .replace(Regex("""^(open app|buka app|launch|buka|open)\s+""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { instruction }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Launch \"$appTarget\"",
                    tool = ToolKind.OPEN_APP,
                    target = appTarget,
                    expectedOutcome = "Target application launched to foreground"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Observe launched app screen",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Foreground app UI captured"
                )
            }
            lower.startsWith("recall ") || lower.contains("search memory") || lower.contains("cari memori") -> {
                val q = instruction
                    .replace(Regex("""^(recall|search memory|cari memori)\s*[:\-]?\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Search saved Memory",
                    tool = ToolKind.SEARCH_MEMORY,
                    target = q.ifBlank { instruction },
                    expectedOutcome = "Matching memory facts retrieved"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Synthesize recalled context",
                    tool = ToolKind.SUMMARIZE_CONTEXT,
                    target = "memory_observation",
                    expectedOutcome = "Answer grounded in Memory"
                )
            }
            lower.contains("remember ") || lower.contains("save memory") || lower.contains("ingat ") || lower.contains("catat ") -> {
                val rawNote = instruction
                    .replace(Regex("""^(remember|save memory|ingat|catat)\s*[:\-]?\s*""", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { instruction }
                val note = when (rawNote.lowercase()) {
                    "summary", "result", "output", "ringkasan", "hasil" -> "@last_output"
                    "screen", "screen text", "this", "layar" -> "@screen_text"
                    "clipboard" -> "@clipboard"
                    else -> rawNote
                }
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Save note to approved Memory",
                    tool = ToolKind.SAVE_MEMORY,
                    target = note,
                    expectedOutcome = "Fact persisted cleanly in Memory store"
                )
            }
            lower.contains("browser") || lower.contains("search") ||
                lower.contains("cari") || lower.contains("web") -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Open or navigate target web page",
                    tool = ToolKind.BROWSER_OPEN,
                    target = extractUrlOrSearch(instruction),
                    expectedOutcome = "Target page loaded in D.A.I Browser"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Extract page content and verify outcome",
                    tool = ToolKind.BROWSER_EXTRACT,
                    target = "document_body",
                    expectedOutcome = "Page content extracted and summarized"
                )
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Synthesize grounded task summary",
                    tool = ToolKind.SUMMARIZE_CONTEXT,
                    target = "browser_observation",
                    expectedOutcome = "Verified response ready for user",
                    risk = classifyRisk(instruction)
                )
            }
            else -> {
                steps += PlanStep(
                    stepId = "step_x",
                    title = "Analyze observation and produce grounded answer",
                    tool = ToolKind.SUMMARIZE_CONTEXT,
                    target = "observation",
                    expectedOutcome = "Verified response grounded in active screen or instruction",
                    risk = classifyRisk(instruction)
                )
            }
        }
        return steps
    }

    override fun validateStep(step: PlanStep, perms: PermissionSnapshot): ValidationOutcome {
        if (step.target.isBlank()) {
            return ValidationOutcome(false, BridgeErrorCode.ACTION_BLOCKED, "Action target cannot be empty.")
        }

        when (step.tool) {
            ToolKind.ACCESSIBILITY_TAP,
            ToolKind.FIND_AND_TAP,
            ToolKind.ACCESSIBILITY_DOUBLE_TAP,
            ToolKind.ACCESSIBILITY_LONG_PRESS,
            ToolKind.ACCESSIBILITY_DRAG,
            ToolKind.ACCESSIBILITY_SCROLL,
            ToolKind.ACCESSIBILITY_SWIPE,
            ToolKind.ACCESSIBILITY_INPUT,
            ToolKind.ACCESSIBILITY_PRESS_ENTER,
            ToolKind.ACCESSIBILITY_CLEAR_TEXT,
            ToolKind.ACCESSIBILITY_BACK,
            ToolKind.ACCESSIBILITY_HOME,
            ToolKind.ACCESSIBILITY_RECENTS,
            ToolKind.OPEN_NOTIFICATIONS,
            ToolKind.SYSTEM_GLOBAL_ACTION -> {
                if (!perms.accessibilityEnabled) {
                    return ValidationOutcome(
                        allowed = false,
                        errorCode = BridgeErrorCode.PERMISSION_MISSING,
                        reason = "Accessibility Service permission is required for UI interaction."
                    )
                }
            }
            ToolKind.BROWSER_OPEN,
            ToolKind.BROWSER_EXTRACT,
            ToolKind.BROWSER_CLICK,
            ToolKind.BROWSER_FILL,
            ToolKind.BROWSER_NAVIGATE_CONTROL -> {
                if (!perms.browserReady) {
                    return ValidationOutcome(
                        allowed = false,
                        errorCode = BridgeErrorCode.ACTION_BLOCKED,
                        reason = "Browser adapter is unavailable."
                    )
                }
            }
            else -> Unit
        }

        if (step.risk == ActionRisk.HIGH_IMPACT && !perms.userConfirmedHighImpact) {
            return ValidationOutcome(
                allowed = false,
                errorCode = BridgeErrorCode.HIGH_IMPACT_CONFIRMATION_REQUIRED,
                reason = "High-impact action requires explicit user confirmation."
            )
        }

        return ValidationOutcome(allowed = true, reason = "Validated")
    }

    private fun extractUrlOrSearch(instruction: String): String {
        val urlRegex = Regex("""https?://[^\s]+""")
        val urlMatch = urlRegex.find(instruction)?.value
        if (urlMatch != null) return urlMatch

        val cleaned = instruction
            .replace(Regex("""^(open|cari|search|browse|buka)\s+""", RegexOption.IGNORE_CASE), "")
            .trim()
        return if (cleaned.contains(".") && !cleaned.contains(" ")) {
            "https://$cleaned"
        } else {
            "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(cleaned.ifBlank { instruction }, "UTF-8")
        }
    }
}
