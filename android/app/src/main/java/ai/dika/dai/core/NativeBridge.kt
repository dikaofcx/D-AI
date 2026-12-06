package ai.dika.dai.core

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Thrown when the Rust core rejects a call. The message is already redacted
 * by the core, so it is safe to show in the UI. */
class NativeFailure(val code: String, override val message: String) : Exception(message)

@Serializable
private data class Envelope(
    val ok: Boolean = false,
    val data: JsonElement? = null,
    val error: NativeError? = null,
)

@Serializable
data class PlanningPrompt(
    val system: String,
    val user: String,
    val outputFormat: String = "",
    val tools: List<String> = emptyList(),
)

@Serializable
data class MemoryUpsertResult(val store: MemoryStore, val record: MemoryRecord)

@Serializable
data class MemorySearchResult(val records: List<MemoryRecord> = emptyList())

@Serializable
data class TranslationMessages(val messages: List<ChatMessage> = emptyList())

@Serializable
data class WorkflowValidation(val valid: Boolean = false, val stepCount: Int = 0)

/**
 * Typed Kotlin entry point to the Rust agent core.
 *
 * Every native method returns a JSON envelope; [unwrap] verifies it so the rest
 * of the app deals only with Kotlin types. Calls block, so they belong on a
 * background dispatcher.
 */
object NativeBridge {
    private const val LIBRARY = "dai_core"

    val available: Boolean by lazy {
        runCatching { System.loadLibrary(LIBRARY) }.isSuccess
    }

    private fun unwrap(block: () -> String): JsonElement {
        if (!available) {
            throw NativeFailure("core_unavailable", "The Rust core library is not loaded on this device.")
        }
        val raw = block()
        val envelope = DaiJson.decodeFromString(Envelope.serializer(), raw)
        if (!envelope.ok) {
            val error = envelope.error ?: NativeError("unknown", "The core returned an empty error.")
            throw NativeFailure(error.code, error.message)
        }
        return envelope.data ?: throw NativeFailure("empty_payload", "The core returned no data.")
    }

    private fun <T> invoke(deserializer: DeserializationStrategy<T>, block: () -> String): T =
        DaiJson.decodeFromJsonElement(deserializer, unwrap(block))

    private fun invokeUnit(block: () -> String) {
        unwrap(block)
    }

    fun createTask(taskId: String, instruction: String, now: Long): TaskState =
        invoke(TaskState.serializer()) { nativeCreateTask(taskId, instruction, now) }

    fun taskCommand(task: TaskState, command: String, now: Long): TaskState =
        invoke(TaskState.serializer()) {
            nativeTaskCommand(DaiJson.encodeToString(task), command, now)
        }

    fun requestConfirmation(task: TaskState, action: ActionSpec, now: Long): TaskState =
        invoke(TaskState.serializer()) {
            nativeRequestConfirmation(DaiJson.encodeToString(task), DaiJson.encodeToString(action), now)
        }

    fun buildPlanningPrompt(
        task: TaskState,
        observation: Observation,
        events: List<AgentEvent>,
        capabilities: Capabilities,
        memories: List<String> = emptyList(),
    ): PlanningPrompt = invoke(PlanningPrompt.serializer()) {
        nativeBuildPlanningPrompt(
            DaiJson.encodeToString(task),
            DaiJson.encodeToString(observation),
            DaiJson.encodeToString(events),
            DaiJson.encodeToString(capabilities),
            DaiJson.encodeToString(memories),
        )
    }

    fun parseDecision(text: String): ModelDecision =
        invoke(ModelDecision.serializer()) { nativeParseDecision(text) }

    fun validateAction(action: ActionSpec, capabilities: Capabilities): ValidationResult =
        invoke(ValidationResult.serializer()) {
            nativeValidateAction(DaiJson.encodeToString(action), DaiJson.encodeToString(capabilities))
        }

    fun applyStepResult(
        task: TaskState,
        decision: ModelDecision,
        result: ActionResultInput,
        observation: Observation,
        now: Long,
    ): StepOutcome = invoke(StepOutcome.serializer()) {
        nativeApplyStepResult(
            DaiJson.encodeToString(task),
            DaiJson.encodeToString(decision),
            DaiJson.encodeToString(result),
            DaiJson.encodeToString(observation),
            now,
        )
    }

    fun buildProviderRequest(
        provider: ProviderConfig,
        model: ModelConfig,
        messages: List<ChatMessage>,
        apiKey: String,
    ): ProviderRequest = invoke(ProviderRequest.serializer()) {
        nativeBuildProviderRequest(
            DaiJson.encodeToString(provider),
            DaiJson.encodeToString(model),
            DaiJson.encodeToString(messages),
            apiKey,
        )
    }

    fun parseProviderResponse(provider: ProviderConfig, body: JsonElement): ParsedResponse =
        invoke(ParsedResponse.serializer()) {
            nativeParseProviderResponse(DaiJson.encodeToString(provider), body.toString())
        }

    fun selectModel(models: List<ModelConfig>, category: String, needsVision: Boolean): ModelConfig? {
        val payload: JsonObject = invoke(JsonObject.serializer()) {
            nativeSelectModel(DaiJson.encodeToString(models), category, needsVision)
        }
        val chosen = payload["model"] ?: return null
        if (chosen is JsonNull) return null
        return DaiJson.decodeFromJsonElement(ModelConfig.serializer(), chosen)
    }

    fun memoryUpsert(store: MemoryStore, record: MemoryRecord, now: Long): MemoryUpsertResult =
        invoke(MemoryUpsertResult.serializer()) {
            nativeMemoryUpsert(DaiJson.encodeToString(store), DaiJson.encodeToString(record), now)
        }

    fun memorySearch(store: MemoryStore, query: String, limit: Int): List<MemoryRecord> =
        invoke(MemorySearchResult.serializer()) {
            nativeMemorySearch(DaiJson.encodeToString(store), query, limit.toLong())
        }.records

    fun validateWorkflow(workflow: Workflow): WorkflowValidation =
        invoke(WorkflowValidation.serializer()) { nativeValidateWorkflow(DaiJson.encodeToString(workflow)) }

    fun workflowFromTask(task: TaskState, workflowId: String, name: String, now: Long): WorkflowFromTaskResult =
        invoke(WorkflowFromTaskResult.serializer()) {
            nativeWorkflowFromTask(DaiJson.encodeToString(task), workflowId, name, now)
        }

    fun buildTranslationMessages(request: TranslationRequest): List<ChatMessage> =
        invoke(TranslationMessages.serializer()) {
            nativeBuildTranslationMessages(DaiJson.encodeToString(request))
        }.messages

    fun redact(text: String): String {
        val payload: JsonObject = invoke(JsonObject.serializer()) { nativeRedact(text) }
        return payload["text"]?.jsonPrimitive?.content ?: text
    }

    fun redactJson(value: JsonElement): JsonElement = unwrap { nativeRedactJson(value.toString()) }

    fun coreVersion(): String {
        val payload: JsonObject = invoke(JsonObject.serializer()) { nativeVersion() }
        return payload["version"]?.jsonPrimitive?.content ?: "unknown"
    }

    private external fun nativeVersion(): String
    private external fun nativeCreateTask(taskId: String, instruction: String, now: Long): String
    private external fun nativeTaskCommand(taskJson: String, command: String, now: Long): String
    private external fun nativeRequestConfirmation(taskJson: String, actionJson: String, now: Long): String
    private external fun nativeBuildPlanningPrompt(
        taskJson: String, observationJson: String, eventsJson: String, capabilitiesJson: String, memoryJson: String,
    ): String
    private external fun nativeParseDecision(text: String): String
    private external fun nativeValidateAction(actionJson: String, capabilitiesJson: String): String
    private external fun nativeApplyStepResult(
        taskJson: String, decisionJson: String, resultJson: String, observationJson: String, now: Long,
    ): String
    private external fun nativeBuildProviderRequest(
        providerJson: String, modelJson: String, messagesJson: String, apiKey: String,
    ): String
    private external fun nativeParseProviderResponse(providerJson: String, bodyJson: String): String
    private external fun nativeSelectModel(modelsJson: String, category: String, needsVision: Boolean): String
    private external fun nativeMemoryUpsert(storeJson: String, recordJson: String, now: Long): String
    private external fun nativeMemorySearch(storeJson: String, query: String, limit: Long): String
    private external fun nativeValidateWorkflow(workflowJson: String): String
    private external fun nativeWorkflowFromTask(
        taskJson: String, workflowId: String, name: String, now: Long,
    ): String
    private external fun nativeBuildTranslationMessages(requestJson: String): String
    private external fun nativeRedact(text: String): String
    private external fun nativeRedactJson(valueJson: String): String
}
