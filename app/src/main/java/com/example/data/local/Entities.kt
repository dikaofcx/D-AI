package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ProviderType(val label: String, val defaultBaseUrl: String, val defaultPath: String) {
    GEMINI("Google Gemini", "https://generativelanguage.googleapis.com", "/v1beta/models/{model}:generateContent"),
    OPENAI("OpenAI", "https://api.openai.com", "/v1/chat/completions"),
    ANTHROPIC("Anthropic", "https://api.anthropic.com", "/v1/messages"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api", "/v1/chat/completions"),
    OPENAI_COMPATIBLE("OpenAI-Compatible", "https://api.groq.com/openai", "/v1/chat/completions"),
    LOCAL("Local Endpoint", "http://127.0.0.1:11434", "/v1/chat/completions"),
    CUSTOM("Custom Endpoint", "https://example.com", "/v1/chat/completions")
}

enum class TaskCategory(val label: String) {
    GENERAL_REASONING("General Reasoning"),
    VISION_ANALYSIS("Vision & Screen Analysis"),
    TRANSLATION("Live Translation"),
    LIGHTWEIGHT_COMMAND("Lightweight Command"),
    COMPLEX_PLANNING("Complex Planning")
}

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val providerType: String,
    val baseUrl: String,
    val endpointPath: String,
    val secretRef: String,
    val maskedKeyHint: String,
    val customHeadersJson: String = "{}",
    val timeoutSeconds: Int = 30,
    val streamingEnabled: Boolean = false,
    val enabled: Boolean = true,
    val lastTestStatus: String = "Untested",
    val lastTestMessage: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "models")
data class ModelEntity(
    @PrimaryKey val id: String,
    val providerId: String,
    val modelName: String,
    val displayName: String,
    val supportsVision: Boolean = false,
    val supportsToolCalling: Boolean = true,
    val contextWindowTokens: Int = 128000,
    val defaultTaskCategory: String = TaskCategory.GENERAL_REASONING.name,
    val isActiveForCategory: Boolean = false
)

@Entity(tableName = "task_history")
data class TaskHistoryEntity(
    @PrimaryKey val id: String,
    val instruction: String,
    val objective: String,
    val status: String,
    val providerName: String,
    val modelName: String,
    val actionSummary: String,
    val errorCode: String = "",
    val durationMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "workflows")
data class WorkflowEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val inputSchemaJson: String = "{}",
    val stepsJson: String,
    val expectedOutcomesJson: String,
    val requiredPermissionsCsv: String = "",
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "memory_entries")
data class MemoryEntity(
    @PrimaryKey val id: String,
    val category: String, // TASK_CONTEXT, USER_PREFERENCE, TASK_SUMMARY, WORKFLOW_REF
    val title: String,
    val content: String,
    val sourceTaskId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "execution_events")
data class ExecutionEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: String,
    val eventType: String,
    val detail: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "translation_cache")
data class TranslationCacheEntity(
    @PrimaryKey val cacheKey: String,
    val sourceText: String,
    val detectedSourceLang: String,
    val targetLang: String,
    val translatedText: String,
    val providerName: String,
    val createdAt: Long = System.currentTimeMillis()
)
