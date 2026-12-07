package com.example.data.repository

import com.example.data.local.DaiDatabase
import com.example.data.local.ExecutionEventEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.ModelEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.ProviderType
import com.example.data.local.TaskCategory
import com.example.data.local.TaskHistoryEntity
import com.example.data.local.TranslationCacheEntity
import com.example.data.local.WorkflowEntity
import com.example.security.EncryptedCredentialStore
import com.example.security.SecretRedactor
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class DaiRepository(
    private val db: DaiDatabase,
    private val credentialStore: EncryptedCredentialStore
) {
    val providers: Flow<List<ProviderEntity>> = db.providerDao().observeProviders()
    val models: Flow<List<ModelEntity>> = db.modelDao().observeModels()
    val history: Flow<List<TaskHistoryEntity>> = db.taskHistoryDao().observeHistory()
    val workflows: Flow<List<WorkflowEntity>> = db.workflowDao().observeWorkflows()
    val memoryEntries: Flow<List<MemoryEntity>> = db.memoryDao().observeMemory()
    val recentEvents: Flow<List<ExecutionEventEntity>> = db.executionEventDao().observeRecentEvents()
    val translationHistory: Flow<List<TranslationCacheEntity>> = db.translationCacheDao().observeTranslations()

    suspend fun seedInitialCatalogIfEmpty() {
        val existingProviders = db.providerDao().getAllProvidersOnce()
        if (existingProviders.isEmpty()) {
            val defaults = listOf(
                ProviderEntity(
                    id = "prov_gemini",
                    displayName = "Google Gemini",
                    providerType = ProviderType.GEMINI.name,
                    baseUrl = ProviderType.GEMINI.defaultBaseUrl,
                    endpointPath = ProviderType.GEMINI.defaultPath,
                    secretRef = "secret_prov_gemini",
                    maskedKeyHint = "",
                    enabled = true,
                    lastTestStatus = "Needs API Key",
                    lastTestMessage = "Add a Gemini API key to enable live cloud reasoning & vision."
                ),
                ProviderEntity(
                    id = "prov_openai",
                    displayName = "OpenAI",
                    providerType = ProviderType.OPENAI.name,
                    baseUrl = ProviderType.OPENAI.defaultBaseUrl,
                    endpointPath = ProviderType.OPENAI.defaultPath,
                    secretRef = "secret_prov_openai",
                    maskedKeyHint = "",
                    enabled = false,
                    lastTestStatus = "Needs API Key",
                    lastTestMessage = "Configure OpenAI API key to activate."
                ),
                ProviderEntity(
                    id = "prov_anthropic",
                    displayName = "Anthropic Claude",
                    providerType = ProviderType.ANTHROPIC.name,
                    baseUrl = ProviderType.ANTHROPIC.defaultBaseUrl,
                    endpointPath = ProviderType.ANTHROPIC.defaultPath,
                    secretRef = "secret_prov_anthropic",
                    maskedKeyHint = "",
                    enabled = false,
                    lastTestStatus = "Needs API Key",
                    lastTestMessage = "Configure Anthropic API key to activate."
                ),
                ProviderEntity(
                    id = "prov_local",
                    displayName = "Local Endpoint (Ollama / vLLM)",
                    providerType = ProviderType.LOCAL.name,
                    baseUrl = ProviderType.LOCAL.defaultBaseUrl,
                    endpointPath = ProviderType.LOCAL.defaultPath,
                    secretRef = "secret_prov_local",
                    maskedKeyHint = "",
                    enabled = false,
                    lastTestStatus = "Untested",
                    lastTestMessage = "Optional local OpenAI-compatible runtime on LAN or localhost."
                )
            )
            defaults.forEach { db.providerDao().upsertProvider(it) }

            val defaultModels = listOf(
                ModelEntity(
                    id = "mod_gemini_flash",
                    providerId = "prov_gemini",
                    modelName = "gemini-2.5-flash",
                    displayName = "Gemini 2.5 Flash",
                    supportsVision = true,
                    supportsToolCalling = true,
                    contextWindowTokens = 1_000_000,
                    defaultTaskCategory = TaskCategory.GENERAL_REASONING.name,
                    isActiveForCategory = true
                ),
                ModelEntity(
                    id = "mod_gemini_pro",
                    providerId = "prov_gemini",
                    modelName = "gemini-2.5-pro",
                    displayName = "Gemini 2.5 Pro",
                    supportsVision = true,
                    supportsToolCalling = true,
                    contextWindowTokens = 1_000_000,
                    defaultTaskCategory = TaskCategory.COMPLEX_PLANNING.name,
                    isActiveForCategory = true
                ),
                ModelEntity(
                    id = "mod_gemini_vision",
                    providerId = "prov_gemini",
                    modelName = "gemini-2.5-flash",
                    displayName = "Gemini 2.5 Flash Vision",
                    supportsVision = true,
                    supportsToolCalling = true,
                    contextWindowTokens = 1_000_000,
                    defaultTaskCategory = TaskCategory.VISION_ANALYSIS.name,
                    isActiveForCategory = true
                ),
                ModelEntity(
                    id = "mod_gpt4o_mini",
                    providerId = "prov_openai",
                    modelName = "gpt-4o-mini",
                    displayName = "GPT-4o Mini",
                    supportsVision = true,
                    supportsToolCalling = true,
                    contextWindowTokens = 128_000,
                    defaultTaskCategory = TaskCategory.TRANSLATION.name,
                    isActiveForCategory = false
                ),
                ModelEntity(
                    id = "mod_gpt4o",
                    providerId = "prov_openai",
                    modelName = "gpt-4o",
                    displayName = "GPT-4o",
                    supportsVision = true,
                    supportsToolCalling = true,
                    contextWindowTokens = 128_000,
                    defaultTaskCategory = TaskCategory.VISION_ANALYSIS.name,
                    isActiveForCategory = false
                ),
                ModelEntity(
                    id = "mod_claude_sonnet",
                    providerId = "prov_anthropic",
                    modelName = "claude-3-5-sonnet-latest",
                    displayName = "Claude 3.5 Sonnet",
                    supportsVision = true,
                    supportsToolCalling = true,
                    contextWindowTokens = 200_000,
                    defaultTaskCategory = TaskCategory.COMPLEX_PLANNING.name,
                    isActiveForCategory = false
                ),
                ModelEntity(
                    id = "mod_local_llama",
                    providerId = "prov_local",
                    modelName = "llama3.2",
                    displayName = "Llama 3.2 (Local)",
                    supportsVision = false,
                    supportsToolCalling = true,
                    contextWindowTokens = 32_000,
                    defaultTaskCategory = TaskCategory.LIGHTWEIGHT_COMMAND.name,
                    isActiveForCategory = false
                )
            )
            defaultModels.forEach { db.modelDao().upsertModel(it) }

            val starterWorkflows = listOf(
                WorkflowEntity(
                    id = "wf_summarize_web",
                    name = "Summarize Current Web Page",
                    description = "Opens the active URL in D.A.I Browser, extracts visible text, and synthesizes a structured summary.",
                    stepsJson = """["OBSERVE_SCREEN","BROWSER_EXTRACT","SUMMARIZE_CONTEXT"]""",
                    expectedOutcomesJson = """["Grounded 3-bullet summary saved to history"]""",
                    requiredPermissionsCsv = "INTERNET"
                ),
                WorkflowEntity(
                    id = "wf_live_translate",
                    name = "Live Screen Translation",
                    description = "Extracts visible text via Accessibility or OCR, detects language, and renders cached bilingual overlay.",
                    stepsJson = """["OBSERVE_SCREEN","TRANSLATE_SCREEN"]""",
                    expectedOutcomesJson = """["Translated segments displayed without repeating cached strings"]""",
                    requiredPermissionsCsv = "ACCESSIBILITY"
                ),
                WorkflowEntity(
                    id = "wf_form_assistant",
                    name = "Assisted Form Check",
                    description = "Reads accessible input fields on screen and prepares structured review before any submission.",
                    stepsJson = """["OBSERVE_SCREEN","SUMMARIZE_CONTEXT"]""",
                    expectedOutcomesJson = """["Form fields audited; high-impact submission gated"]""",
                    requiredPermissionsCsv = "ACCESSIBILITY"
                )
            )
            starterWorkflows.forEach { db.workflowDao().upsertWorkflow(it) }
        }
    }

    suspend fun saveProvider(provider: ProviderEntity, rawApiKey: String?) {
        val updatedHint = if (!rawApiKey.isNullOrBlank()) {
            credentialStore.saveSecret(provider.secretRef, rawApiKey)
            SecretRedactor.maskKeyHint(rawApiKey)
        } else {
            provider.maskedKeyHint
        }
        db.providerDao().upsertProvider(
            provider.copy(
                maskedKeyHint = updatedHint,
                updatedAt = System.currentTimeMillis()
            )
        )
        if (db.modelDao().getModelsForProvider(provider.id).isEmpty()) {
            val type = runCatching { ProviderType.valueOf(provider.providerType) }.getOrDefault(ProviderType.CUSTOM)
            val presets = com.example.providers.ProviderModelCatalog.presetsFor(type).take(2)
            presets.forEachIndexed { idx, preset ->
                db.modelDao().upsertModel(
                    ModelEntity(
                        id = "mod_${provider.id}_${idx}_${UUID.randomUUID().toString().take(4)}",
                        providerId = provider.id,
                        modelName = preset.modelName,
                        displayName = preset.displayName,
                        supportsVision = preset.supportsVision,
                        supportsToolCalling = preset.supportsToolCalling,
                        contextWindowTokens = preset.contextWindowTokens,
                        defaultTaskCategory = preset.defaultTaskCategory.name,
                        isActiveForCategory = false
                    )
                )
            }
        }
    }

    suspend fun updateProviderTestResult(providerId: String, status: String, message: String) {
        val current = db.providerDao().getProviderById(providerId) ?: return
        db.providerDao().upsertProvider(
            current.copy(
                lastTestStatus = status,
                lastTestMessage = SecretRedactor.redact(message),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteProvider(providerId: String) {
        val current = db.providerDao().getProviderById(providerId)
        if (current != null) {
            credentialStore.deleteSecret(current.secretRef)
        }
        db.modelDao().deleteModelsByProvider(providerId)
        db.providerDao().deleteProvider(providerId)
    }

    fun getDecryptedApiKey(secretRef: String): String = credentialStore.readSecret(secretRef)

    suspend fun getAllProvidersOnce(): List<ProviderEntity> = db.providerDao().getAllProvidersOnce()

    suspend fun getAllModelsOnce(): List<ModelEntity> = db.modelDao().getAllModelsOnce()

    suspend fun saveModel(model: ModelEntity) {
        if (model.isActiveForCategory) {
            db.modelDao().clearActiveForCategory(model.defaultTaskCategory)
        }
        db.modelDao().upsertModel(model)
    }

    suspend fun setModelActiveForCategory(model: ModelEntity) {
        db.modelDao().clearActiveForCategory(model.defaultTaskCategory)
        db.modelDao().upsertModel(model.copy(isActiveForCategory = true))
    }

    suspend fun deleteModel(id: String) = db.modelDao().deleteModel(id)

    suspend fun recordHistory(item: TaskHistoryEntity) {
        db.taskHistoryDao().insertHistory(
            item.copy(
                actionSummary = SecretRedactor.redact(item.actionSummary),
                errorCode = SecretRedactor.redact(item.errorCode)
            )
        )
    }

    suspend fun deleteHistory(id: String) = db.taskHistoryDao().deleteHistory(id)

    suspend fun clearHistory() = db.taskHistoryDao().clearAll()

    suspend fun saveWorkflow(workflow: WorkflowEntity) = db.workflowDao().upsertWorkflow(workflow)

    suspend fun deleteWorkflow(id: String) = db.workflowDao().deleteWorkflow(id)

    suspend fun addMemory(category: String, title: String, content: String, sourceTaskId: String = "") {
        db.memoryDao().upsertMemory(
            MemoryEntity(
                id = "mem_${UUID.randomUUID().toString().take(8)}",
                category = category,
                title = title,
                content = SecretRedactor.redact(content),
                sourceTaskId = sourceTaskId
            )
        )
    }

    suspend fun getRecentMemoryOnce(limit: Int = 8): List<MemoryEntity> = db.memoryDao().getRecentMemoryOnce(limit)

    suspend fun searchMemoryOnce(query: String, limit: Int = 8): List<MemoryEntity> =
        if (query.isBlank()) getRecentMemoryOnce(limit) else db.memoryDao().searchMemoryOnce(query, limit)

    suspend fun deleteMemory(id: String) = db.memoryDao().deleteMemory(id)

    suspend fun clearAllMemory() = db.memoryDao().clearAll()

    suspend fun pruneMemoryOlderThanDays(days: Int) {
        val cutoff = System.currentTimeMillis() - days.toLong() * 24L * 3600L * 1000L
        db.memoryDao().deleteOlderThan(cutoff)
    }

    suspend fun logEvent(taskId: String, eventType: String, detail: String) {
        db.executionEventDao().insertEvent(
            ExecutionEventEntity(
                taskId = taskId,
                eventType = eventType,
                detail = SecretRedactor.redact(detail)
            )
        )
    }

    suspend fun getCachedTranslation(key: String): TranslationCacheEntity? =
        db.translationCacheDao().getByKey(key)

    suspend fun cacheTranslation(entry: TranslationCacheEntity) =
        db.translationCacheDao().upsertTranslation(entry)

    suspend fun clearTranslationCache() = db.translationCacheDao().clearAll()
}
