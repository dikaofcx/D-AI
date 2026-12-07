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
    ACCESSIBILITY_SCROLL("Scroll View"),
    ACCESSIBILITY_INPUT("Fill Text Field"),
    ACCESSIBILITY_BACK("Navigate Back"),
    BROWSER_OPEN("Open URL"),
    BROWSER_EXTRACT("Extract Page Content"),
    BROWSER_CLICK("Click Web Element"),
    BROWSER_FILL("Fill Web Form"),
    TRANSLATE_SCREEN("Translate Visible Text"),
    SUMMARIZE_CONTEXT("Analyze & Synthesize"),
    SAVE_MEMORY("Save to Memory"),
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

    override fun buildInitialPlan(instruction: String): List<PlanStep> {
        val lower = instruction.lowercase()
        val steps = mutableListOf<PlanStep>()

        steps += PlanStep(
            stepId = "step_1",
            title = "Observe active screen and UI context",
            tool = ToolKind.OBSERVE_SCREEN,
            target = "active_window",
            expectedOutcome = "Structured observation captured with visible text or bounds"
        )

        when {
            lower.contains("translate") || lower.contains("terjemah") -> {
                steps += PlanStep(
                    stepId = "step_2",
                    title = "Translate extracted visible text",
                    tool = ToolKind.TRANSLATE_SCREEN,
                    target = "visible_text",
                    expectedOutcome = "Translated segments rendered and cached"
                )
            }
            lower.contains("http://") || lower.contains("https://") ||
                lower.contains("browser") || lower.contains("search") ||
                lower.contains("cari") || lower.contains("web") -> {
                steps += PlanStep(
                    stepId = "step_2",
                    title = "Open or navigate target web page",
                    tool = ToolKind.BROWSER_OPEN,
                    target = extractUrlOrSearch(instruction),
                    expectedOutcome = "Target page loaded in D.A.I Browser"
                )
                steps += PlanStep(
                    stepId = "step_3",
                    title = "Extract page content and verify outcome",
                    tool = ToolKind.BROWSER_EXTRACT,
                    target = "document_body",
                    expectedOutcome = "Page content extracted and summarized"
                )
                steps += PlanStep(
                    stepId = "step_4",
                    title = "Synthesize grounded task summary",
                    tool = ToolKind.SUMMARIZE_CONTEXT,
                    target = "browser_observation",
                    expectedOutcome = "Verified response ready for user",
                    risk = classifyRisk(instruction)
                )
            }
            lower.contains("tap ") || lower.contains("click ") || lower.contains("klik ") -> {
                val targetLabel = instruction.substringAfter("tap ", "")
                    .ifBlank { instruction.substringAfter("click ", "") }
                    .ifBlank { instruction.substringAfter("klik ", "") }
                    .trim()
                    .ifBlank { instruction }
                steps += PlanStep(
                    stepId = "step_2",
                    title = "Tap \"$targetLabel\" via Accessibility",
                    tool = ToolKind.ACCESSIBILITY_TAP,
                    target = targetLabel,
                    expectedOutcome = "Target node tapped and UI state updated",
                    risk = classifyRisk(instruction)
                )
                steps += PlanStep(
                    stepId = "step_3",
                    title = "Re-observe screen to verify action",
                    tool = ToolKind.OBSERVE_SCREEN,
                    target = "active_window",
                    expectedOutcome = "Updated screen state confirmed"
                )
            }
            lower.contains("scroll") || lower.contains("gulir") -> {
                steps += PlanStep(
                    stepId = "step_2",
                    title = "Scroll active screen forward",
                    tool = ToolKind.ACCESSIBILITY_SCROLL,
                    target = "forward",
                    expectedOutcome = "Scrollable container advanced"
                )
            }
            else -> {
                steps += PlanStep(
                    stepId = "step_2",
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
            ToolKind.ACCESSIBILITY_SCROLL,
            ToolKind.ACCESSIBILITY_INPUT,
            ToolKind.ACCESSIBILITY_BACK -> {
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
            ToolKind.BROWSER_FILL -> {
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
