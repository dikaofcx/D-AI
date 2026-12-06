@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package ai.dika.dai.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy

/** Single JSON configuration shared by every layer. Field names are snake_case
 * so Kotlin and the Rust core speak the same protocol without manual mapping. */
val DaiJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    namingStrategy = JsonNamingStrategy.SnakeCase
}

@Serializable
enum class ActionKind {
    @SerialName("observe") Observe,
    @SerialName("click") Click,
    @SerialName("click_text") ClickText,
    @SerialName("set_text") SetText,
    @SerialName("scroll") Scroll,
    @SerialName("back") Back,
    @SerialName("home") Home,
    @SerialName("open_app") OpenApp,
    @SerialName("open_url") OpenUrl,
    @SerialName("extract_page") ExtractPage,
    @SerialName("translate") Translate,
    @SerialName("wait") Wait,
    @SerialName("ask_user") AskUser,
    @SerialName("finish") Finish,
    @SerialName("fail") Fail,
}

fun ActionKind.isTerminal(): Boolean = this == ActionKind.Finish || this == ActionKind.Fail

fun ActionKind.label(): String = when (this) {
    ActionKind.Observe -> "Observe"
    ActionKind.Click -> "Click"
    ActionKind.ClickText -> "Click text"
    ActionKind.SetText -> "Type text"
    ActionKind.Scroll -> "Scroll"
    ActionKind.Back -> "Back"
    ActionKind.Home -> "Home"
    ActionKind.OpenApp -> "Open app"
    ActionKind.OpenUrl -> "Open URL"
    ActionKind.ExtractPage -> "Read page"
    ActionKind.Translate -> "Translate"
    ActionKind.Wait -> "Wait"
    ActionKind.AskUser -> "Ask user"
    ActionKind.Finish -> "Finish"
    ActionKind.Fail -> "Stop"
}

@Serializable
data class ActionSpec(
    val type: ActionKind = ActionKind.Observe,
    val target: String? = null,
    val text: String? = null,
    val value: String? = null,
    val direction: String? = null,
    val packageName: String? = null,
    val url: String? = null,
    val language: String? = null,
    val reason: String? = null,
)

@Serializable
enum class StepStatus {
    @SerialName("pending") Pending,
    @SerialName("running") Running,
    @SerialName("succeeded") Succeeded,
    @SerialName("failed") Failed,
    @SerialName("skipped") Skipped,
}

@Serializable
enum class RiskLevel {
    @SerialName("low") Low,
    @SerialName("medium") Medium,
    @SerialName("high") High,
}

@Serializable
data class PlanStep(
    val id: String,
    val index: Int = 0,
    val description: String = "",
    val action: ActionSpec = ActionSpec(),
    val expectedOutcome: String = "",
    val status: StepStatus = StepStatus.Pending,
    val risk: RiskLevel = RiskLevel.Low,
)

@Serializable
enum class TaskStatus {
    @SerialName("created") Created,
    @SerialName("planning") Planning,
    @SerialName("running") Running,
    @SerialName("waiting_confirmation") WaitingConfirmation,
    @SerialName("paused") Paused,
    @SerialName("verifying") Verifying,
    @SerialName("completed") Completed,
    @SerialName("failed") Failed,
    @SerialName("cancelled") Cancelled,
}

fun TaskStatus.isActive(): Boolean = when (this) {
    TaskStatus.Created, TaskStatus.Planning, TaskStatus.Running,
    TaskStatus.WaitingConfirmation, TaskStatus.Paused, TaskStatus.Verifying -> true
    else -> false
}

fun TaskStatus.label(): String = when (this) {
    TaskStatus.Created -> "Queued"
    TaskStatus.Planning -> "Planning"
    TaskStatus.Running -> "Running"
    TaskStatus.WaitingConfirmation -> "Needs confirmation"
    TaskStatus.Paused -> "Paused"
    TaskStatus.Verifying -> "Verifying"
    TaskStatus.Completed -> "Completed"
    TaskStatus.Failed -> "Failed"
    TaskStatus.Cancelled -> "Cancelled"
}

@Serializable
data class TaskState(
    val taskId: String,
    val instruction: String,
    val objective: String = "",
    val status: TaskStatus = TaskStatus.Created,
    val steps: List<PlanStep> = emptyList(),
    val currentStep: Int = 0,
    val retryCount: Int = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val lastError: String? = null,
    val observationRef: String? = null,
    val pendingConfirmation: ActionSpec? = null,
    val resultSummary: String? = null,
)

@Serializable
data class Bounds(
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

@Serializable
data class TextItem(
    val text: String,
    val bounds: Bounds? = null,
    val source: String = "",
    val clickable: Boolean = false,
    val nodeId: String? = null,
    val contentDescription: String? = null,
    val editable: Boolean? = null,
)

@Serializable
data class Observation(
    val observationId: String = "",
    val timestamp: Long = 0,
    val displayWidth: Int = 0,
    val displayHeight: Int = 0,
    val packageName: String? = null,
    val windowTitle: String? = null,
    val sourceTypes: List<String> = emptyList(),
    val texts: List<TextItem> = emptyList(),
    val limitations: List<String> = emptyList(),
) {
    fun visibleText(): String = texts.mapNotNull { it.text.trim().ifBlank { null } }.joinToString("\n")
}

@Serializable
data class Capabilities(
    val accessibility: Boolean = false,
    val overlay: Boolean = false,
    val capture: Boolean = false,
    val internet: Boolean = true,
    val notifications: Boolean = false,
)

@Serializable
data class ModelDecision(
    val action: ActionSpec,
    val expectedOutcome: String = "",
    val reasoning: String? = null,
    val summary: String? = null,
)

@Serializable
data class ActionResultInput(
    val status: String,
    val detail: String = "",
    val changed: Boolean = false,
) {
    val succeeded: Boolean get() = status == "success" || status == "succeeded" || status == "ok"
}

@Serializable
data class Verification(
    val verified: Boolean = false,
    val confidence: Double = 0.0,
    val evidence: List<String> = emptyList(),
    val note: String = "",
)

@Serializable
data class ValidationResult(
    val allowed: Boolean = false,
    val requiresConfirmation: Boolean = false,
    val risk: RiskLevel = RiskLevel.Low,
    val reason: String = "",
)

@Serializable
data class StepOutcome(
    val task: TaskState,
    val verification: Verification,
    val events: List<AgentEvent> = emptyList(),
)

@Serializable
data class AgentEvent(
    val eventType: String,
    val taskId: String,
    val stepId: String? = null,
    val timestamp: Long = 0,
    val detail: String = "",
    val data: kotlinx.serialization.json.JsonElement? = null,
)

@Serializable
enum class ProviderKind {
    @SerialName("open_ai") OpenAi,
    @SerialName("anthropic") Anthropic,
    @SerialName("gemini") Gemini,
    @SerialName("open_router") OpenRouter,
    @SerialName("open_ai_compatible") OpenAiCompatible,
    @SerialName("custom") Custom,
    @SerialName("local") Local,
}

fun ProviderKind.label(): String = when (this) {
    ProviderKind.OpenAi -> "OpenAI"
    ProviderKind.Anthropic -> "Anthropic"
    ProviderKind.Gemini -> "Google Gemini"
    ProviderKind.OpenRouter -> "OpenRouter"
    ProviderKind.OpenAiCompatible -> "OpenAI-compatible"
    ProviderKind.Custom -> "Custom endpoint"
    ProviderKind.Local -> "Local / self-hosted"
}

@Serializable
data class ProviderConfig(
    val id: String,
    val kind: ProviderKind,
    val displayName: String,
    val baseUrl: String,
    val endpointPath: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val timeoutMs: Long = 60_000,
    val streaming: Boolean = false,
    val enabled: Boolean = true,
)

@Serializable
data class ModelConfig(
    val id: String,
    val providerId: String,
    val displayName: String,
    val vision: Boolean = false,
    val toolCalling: Boolean = false,
    val contextWindow: Int? = null,
    val defaultCategory: String? = null,
    val enabled: Boolean = true,
)

@Serializable
data class ChatMessage(
    val role: String,
    val content: String,
    val images: List<String> = emptyList(),
)

@Serializable
data class ProviderRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: kotlinx.serialization.json.JsonElement,
    val timeoutMs: Long = 60_000,
)

@Serializable
data class ParsedResponse(
    val text: String,
    val model: String = "",
    val finishReason: String? = null,
    val usage: kotlinx.serialization.json.JsonElement? = null,
)

@Serializable
enum class MemoryKind {
    @SerialName("preference") Preference,
    @SerialName("fact") Fact,
    @SerialName("procedure") Procedure,
    @SerialName("note") Note,
}

@Serializable
data class MemoryRecord(
    val id: String = "",
    val kind: MemoryKind = MemoryKind.Note,
    val key: String,
    val value: String,
    val tags: List<String> = emptyList(),
    val importance: Float = 0.5f,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val sourceTaskId: String? = null,
)

@Serializable
data class MemoryStore(
    val records: List<MemoryRecord> = emptyList(),
    val capacity: Int = 500,
)

@Serializable
data class WorkflowStep(
    val id: String,
    val description: String = "",
    val action: ActionSpec = ActionSpec(),
)

@Serializable
data class Workflow(
    val id: String,
    val name: String,
    val description: String = "",
    val steps: List<WorkflowStep> = emptyList(),
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val runCount: Int = 0,
    val lastRunAt: Long? = null,
)

@Serializable
data class WorkflowFromTaskResult(
    val workflow: Workflow,
    val markdown: String = "",
)

@Serializable
data class TranslationRequest(
    val text: String,
    val sourceLanguage: String? = null,
    val targetLanguage: String,
)

@Serializable
data class NativeError(
    val code: String,
    val message: String,
)
