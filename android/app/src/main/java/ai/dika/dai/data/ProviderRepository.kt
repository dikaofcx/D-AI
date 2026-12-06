package ai.dika.dai.data

import ai.dika.dai.core.DaiJson
import ai.dika.dai.core.ModelConfig
import ai.dika.dai.core.ProviderConfig
import ai.dika.dai.core.ProviderKind
import ai.dika.dai.data.db.DaiDatabase
import ai.dika.dai.data.db.ModelEntity
import ai.dika.dai.data.db.ProviderEntity
import ai.dika.dai.data.security.SecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Provider and model registry. Keys are handed to [SecretStore] and never enter
 * the database, a log line or the Rust core.
 */
class ProviderRepository(
    private val db: DaiDatabase,
    private val secrets: SecretStore,
) {
    val providers: Flow<List<ProviderConfig>> =
        db.providers().observeAll().map { rows -> rows.map { it.toConfig() } }

    val models: Flow<List<ModelConfig>> =
        db.models().observeAll().map { rows -> rows.map { it.toConfig() } }

    fun modelsFor(providerId: String): Flow<List<ModelConfig>> =
        db.models().observeForProvider(providerId).map { rows -> rows.map { it.toConfig() } }

    suspend fun snapshot(): List<ProviderConfig> = db.providers().getAll().map { it.toConfig() }

    suspend fun modelSnapshot(): List<ModelConfig> = db.models().getAll().map { it.toConfig() }

    suspend fun provider(id: String): ProviderConfig? = db.providers().find(id)?.toConfig()

    suspend fun model(id: String): ModelConfig? = db.models().getAll().firstOrNull { it.id == id }?.toConfig()

    fun apiKey(providerId: String): String = secrets.get(providerId).orEmpty()

    fun hasKey(providerId: String): Boolean = secrets.has(providerId)

    fun saveKey(providerId: String, key: String) = secrets.put(providerId, key.trim())

    fun deleteKey(providerId: String) = secrets.delete(providerId)

    suspend fun saveProvider(config: ProviderConfig) {
        db.providers().upsert(config.toEntity())
    }

    suspend fun deleteProvider(config: ProviderConfig) {
        db.providers().delete(config.id)
        secrets.delete(config.id)
    }

    suspend fun saveModel(config: ModelConfig) {
        db.models().upsert(config.toEntity())
    }

    suspend fun deleteModel(config: ModelConfig) {
        db.models().delete(config.id)
    }

    /** Installs the built-in providers once; user edits are never overwritten. */
    suspend fun seedDefaults() {
        if (db.providers().getAll().isNotEmpty()) return
        PRESETS.forEach { db.providers().upsert(it.toEntity()) }
        DEFAULT_MODELS.forEach { db.models().upsert(it.toEntity()) }
    }

    private fun ProviderEntity.toConfig() = ProviderConfig(
        id = id,
        kind = runCatching { ProviderKind.valueOf(kind) }.getOrDefault(ProviderKind.Custom),
        displayName = displayName,
        baseUrl = baseUrl,
        endpointPath = endpointPath,
        headers = runCatching {
            DaiJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), headersJson)
        }.getOrDefault(emptyMap()),
        timeoutMs = timeoutMs,
        streaming = streaming,
        enabled = enabled,
    )

    private fun ProviderConfig.toEntity() = ProviderEntity(
        id = id,
        kind = kind.name,
        displayName = displayName,
        baseUrl = baseUrl,
        endpointPath = endpointPath,
        headersJson = DaiJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), headers),
        timeoutMs = timeoutMs,
        streaming = streaming,
        enabled = enabled,
    )

    private fun ModelEntity.toConfig() = ModelConfig(
        id = id,
        providerId = providerId,
        displayName = displayName,
        vision = vision,
        toolCalling = toolCalling,
        contextWindow = contextWindow,
        defaultCategory = defaultCategory,
        enabled = enabled,
    )

    private fun ModelConfig.toEntity() = ModelEntity(
        id = id,
        providerId = providerId,
        displayName = displayName,
        vision = vision,
        toolCalling = toolCalling,
        contextWindow = contextWindow,
        defaultCategory = defaultCategory,
        enabled = enabled,
    )

    companion object {
        private val PRESETS = listOf(
            ProviderConfig(
                id = "openai",
                kind = ProviderKind.OpenAi,
                displayName = "OpenAI",
                baseUrl = "https://api.openai.com/v1",
                timeoutMs = 90_000,
            ),
            ProviderConfig(
                id = "anthropic",
                kind = ProviderKind.Anthropic,
                displayName = "Anthropic",
                baseUrl = "https://api.anthropic.com",
                timeoutMs = 90_000,
            ),
            ProviderConfig(
                id = "gemini",
                kind = ProviderKind.Gemini,
                displayName = "Google Gemini",
                baseUrl = "https://generativelanguage.googleapis.com",
                timeoutMs = 90_000,
            ),
            ProviderConfig(
                id = "openrouter",
                kind = ProviderKind.OpenRouter,
                displayName = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                headers = mapOf("HTTP-Referer" to "https://dika.ai", "X-Title" to "D.A.I"),
                timeoutMs = 90_000,
            ),
            ProviderConfig(
                id = "local",
                kind = ProviderKind.Local,
                displayName = "Local server",
                baseUrl = "http://127.0.0.1:11434/v1",
                timeoutMs = 120_000,
                enabled = false,
            ),
        )

        private val DEFAULT_MODELS = listOf(
            ModelConfig("gpt-4o", "openai", "GPT-4o", vision = true, toolCalling = true, contextWindow = 128_000, defaultCategory = "vision"),
            ModelConfig("gpt-4o-mini", "openai", "GPT-4o mini", vision = true, toolCalling = true, contextWindow = 128_000),
            ModelConfig("claude-3-5-sonnet-latest", "anthropic", "Claude 3.5 Sonnet", vision = true, toolCalling = true, contextWindow = 200_000),
            ModelConfig("claude-3-5-haiku-latest", "anthropic", "Claude 3.5 Haiku", vision = false, toolCalling = true, contextWindow = 200_000),
            ModelConfig("gemini-1.5-pro", "gemini", "Gemini 1.5 Pro", vision = true, toolCalling = true, contextWindow = 1_000_000, defaultCategory = "vision"),
            ModelConfig("gemini-1.5-flash", "gemini", "Gemini 1.5 Flash", vision = true, toolCalling = true, contextWindow = 1_000_000),
            ModelConfig("openai/gpt-4o-mini", "openrouter", "GPT-4o mini (OpenRouter)", vision = true, toolCalling = true),
            ModelConfig("meta-llama/llama-3.1-8b-instruct", "openrouter", "Llama 3.1 8B (OpenRouter)"),
            ModelConfig("llama3.1", "local", "Llama 3.1 (local server)"),
        )
    }
}
