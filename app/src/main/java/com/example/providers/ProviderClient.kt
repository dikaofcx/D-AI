package com.example.providers

import com.example.data.local.ModelEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.ProviderType
import com.example.data.local.TaskCategory
import com.example.security.SecretRedactor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

data class ProviderTestResult(
    val success: Boolean,
    val latencyMs: Long,
    val message: String
)

data class CompletionResult(
    val success: Boolean,
    val text: String,
    val providerName: String,
    val modelName: String,
    val errorMessage: String = ""
)

class ProviderRouter {
    fun selectRoute(
        category: TaskCategory,
        providers: List<ProviderEntity>,
        models: List<ModelEntity>,
        hasApiKey: (ProviderEntity) -> Boolean,
        requireVision: Boolean = false
    ): Pair<ProviderEntity, ModelEntity>? {
        val enabledProviders = providers.filter { provider ->
            if (!provider.enabled) return@filter false
            val type = runCatching { ProviderType.valueOf(provider.providerType) }.getOrNull()
            type == ProviderType.LOCAL || hasApiKey(provider)
        }
        if (enabledProviders.isEmpty()) return null
        val enabledById = enabledProviders.associateBy { it.id }

        val candidates = models.filter { model ->
            val p = enabledById[model.providerId] ?: return@filter false
            (!requireVision || model.supportsVision) && p.enabled
        }

        val exactActive = candidates.firstOrNull {
            it.defaultTaskCategory == category.name && it.isActiveForCategory
        }
        val categoryMatch = candidates.firstOrNull {
            it.defaultTaskCategory == category.name
        }
        val anyValid = candidates.firstOrNull()
            ?: models.firstOrNull { enabledById.containsKey(it.providerId) }

        val chosenModel = exactActive ?: categoryMatch ?: anyValid ?: return null
        val chosenProvider = enabledById[chosenModel.providerId] ?: return null
        return chosenProvider to chosenModel
    }
}

data class ModelPreset(
    val modelName: String,
    val displayName: String,
    val supportsVision: Boolean = true,
    val supportsToolCalling: Boolean = true,
    val contextWindowTokens: Int = 128_000,
    val defaultTaskCategory: TaskCategory = TaskCategory.GENERAL_REASONING
)

object ProviderModelCatalog {
    fun presetsFor(providerType: ProviderType): List<ModelPreset> = when (providerType) {
        ProviderType.GEMINI -> listOf(
            ModelPreset("gemini-2.5-flash", "Gemini 2.5 Flash", true, true, 1_000_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("gemini-2.5-pro", "Gemini 2.5 Pro", true, true, 1_000_000, TaskCategory.COMPLEX_PLANNING),
            ModelPreset("gemini-2.5-flash-lite", "Gemini 2.5 Flash Lite", true, true, 1_000_000, TaskCategory.LIGHTWEIGHT_COMMAND),
            ModelPreset("gemini-2.0-flash", "Gemini 2.0 Flash", true, true, 1_000_000, TaskCategory.VISION_ANALYSIS)
        )
        ProviderType.OPENAI -> listOf(
            ModelPreset("gpt-4o-mini", "GPT-4o Mini", true, true, 128_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("gpt-4o", "GPT-4o", true, true, 128_000, TaskCategory.VISION_ANALYSIS),
            ModelPreset("gpt-4.1-mini", "GPT-4.1 Mini", true, true, 1_000_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("o4-mini", "o4-mini", true, true, 200_000, TaskCategory.COMPLEX_PLANNING)
        )
        ProviderType.ANTHROPIC -> listOf(
            ModelPreset("claude-3-5-sonnet-latest", "Claude 3.5 Sonnet", true, true, 200_000, TaskCategory.COMPLEX_PLANNING),
            ModelPreset("claude-3-7-sonnet-latest", "Claude 3.7 Sonnet", true, true, 200_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("claude-3-5-haiku-latest", "Claude 3.5 Haiku", true, true, 200_000, TaskCategory.LIGHTWEIGHT_COMMAND)
        )
        ProviderType.OPENROUTER -> listOf(
            ModelPreset("google/gemini-2.5-flash", "Gemini 2.5 Flash (OR)", true, true, 1_000_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("openai/gpt-4o-mini", "GPT-4o Mini (OR)", true, true, 128_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("anthropic/claude-3.5-sonnet", "Claude 3.5 Sonnet (OR)", true, true, 200_000, TaskCategory.COMPLEX_PLANNING),
            ModelPreset("deepseek/deepseek-chat", "DeepSeek Chat (OR)", false, true, 128_000, TaskCategory.GENERAL_REASONING)
        )
        ProviderType.OPENAI_COMPATIBLE -> listOf(
            ModelPreset("llama-3.3-70b-versatile", "Llama 3.3 70B", false, true, 128_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("deepseek-chat", "DeepSeek Chat", false, true, 128_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("qwen-2.5-72b-instruct", "Qwen 2.5 72B", false, true, 128_000, TaskCategory.TRANSLATION)
        )
        ProviderType.LOCAL -> listOf(
            ModelPreset("llama3.2", "Llama 3.2 (Local)", false, true, 32_000, TaskCategory.GENERAL_REASONING),
            ModelPreset("qwen2.5:7b", "Qwen 2.5 7B (Local)", false, true, 32_000, TaskCategory.LIGHTWEIGHT_COMMAND),
            ModelPreset("gemma3:4b", "Gemma 3 4B (Local)", true, true, 32_000, TaskCategory.VISION_ANALYSIS),
            ModelPreset("llava:7b", "LLaVA 7B Vision", true, false, 16_000, TaskCategory.VISION_ANALYSIS)
        )
        ProviderType.CUSTOM -> listOf(
            ModelPreset("custom-model", "Custom Endpoint Model", true, true, 128_000, TaskCategory.GENERAL_REASONING)
        )
    }

    fun presetsForTypeName(typeName: String): List<ModelPreset> {
        val type = runCatching { ProviderType.valueOf(typeName) }.getOrDefault(ProviderType.CUSTOM)
        return presetsFor(type)
    }
}

class MultiProviderClient {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun buildClient(timeoutSeconds: Int): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(timeoutSeconds.toLong().coerceIn(5, 120), TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds.toLong().coerceIn(5, 120), TimeUnit.SECONDS)
            .writeTimeout(timeoutSeconds.toLong().coerceIn(5, 120), TimeUnit.SECONDS)
            .build()
    }

    fun isValidEndpointUrl(url: String): Boolean {
        return try {
            val uri = URI(url.trim())
            (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun testConnection(
        provider: ProviderEntity,
        apiKey: String,
        modelName: String
    ): ProviderTestResult = withContext(Dispatchers.IO) {
        if (!isValidEndpointUrl(provider.baseUrl)) {
            return@withContext ProviderTestResult(false, 0L, "Invalid base URL format.")
        }
        val type = runCatching { ProviderType.valueOf(provider.providerType) }.getOrDefault(ProviderType.CUSTOM)
        if (type != ProviderType.LOCAL && apiKey.isBlank()) {
            return@withContext ProviderTestResult(false, 0L, "API key is missing for ${provider.displayName}.")
        }
        val start = System.currentTimeMillis()
        val response = complete(
            provider = provider,
            apiKey = apiKey,
            modelName = modelName.ifBlank { defaultModelFor(type) },
            systemPrompt = "You are a connectivity probe.",
            userPrompt = "Reply with exactly: OK",
            imageBase64 = null
        )
        val latency = System.currentTimeMillis() - start
        if (response.success) {
            ProviderTestResult(true, latency, "Connected (${latency}ms): ${response.text.take(40)}")
        } else {
            ProviderTestResult(false, latency, SecretRedactor.redact(response.errorMessage))
        }
    }

    suspend fun complete(
        provider: ProviderEntity,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
        imageBase64: String? = null
    ): CompletionResult = withContext(Dispatchers.IO) {
        if (!isValidEndpointUrl(provider.baseUrl)) {
            return@withContext CompletionResult(
                success = false,
                text = "",
                providerName = provider.displayName,
                modelName = modelName,
                errorMessage = "Invalid endpoint URL"
            )
        }
        val type = runCatching { ProviderType.valueOf(provider.providerType) }.getOrDefault(ProviderType.CUSTOM)
        if (type != ProviderType.LOCAL && apiKey.isBlank()) {
            return@withContext CompletionResult(
                success = false,
                text = "",
                providerName = provider.displayName,
                modelName = modelName,
                errorMessage = "Missing encrypted API key for ${provider.displayName}"
            )
        }

        val client = buildClient(provider.timeoutSeconds)
        return@withContext try {
            when (type) {
                ProviderType.GEMINI -> executeGemini(client, provider, apiKey, modelName, systemPrompt, userPrompt, imageBase64)
                ProviderType.ANTHROPIC -> executeAnthropic(client, provider, apiKey, modelName, systemPrompt, userPrompt, imageBase64)
                ProviderType.OPENAI,
                ProviderType.OPENROUTER,
                ProviderType.OPENAI_COMPATIBLE,
                ProviderType.LOCAL,
                ProviderType.CUSTOM -> executeOpenAiStyle(client, provider, apiKey, modelName, systemPrompt, userPrompt, imageBase64)
            }
        } catch (t: Throwable) {
            CompletionResult(
                success = false,
                text = "",
                providerName = provider.displayName,
                modelName = modelName,
                errorMessage = SecretRedactor.redact(t.message ?: "Network error")
            )
        }
    }

    private fun executeGemini(
        client: OkHttpClient,
        provider: ProviderEntity,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
        imageBase64: String?
    ): CompletionResult {
        val base = provider.baseUrl.trimEnd('/')
        val resolvedPath = provider.endpointPath.replace("{model}", modelName.ifBlank { "gemini-2.5-flash" })
        val url = "$base$resolvedPath"

        val parts = JSONArray().apply {
            put(JSONObject().put("text", "$systemPrompt\n\n$userPrompt"))
            if (!imageBase64.isNullOrBlank()) {
                put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("data", imageBase64)
                    )
                )
            }
        }

        val bodyJson = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 0.2))

        val reqBuilder = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey)
            .post(bodyJson.toString().toRequestBody(jsonMedia))
        applyCustomHeaders(reqBuilder, provider.customHeadersJson)

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return CompletionResult(false, "", provider.displayName, modelName, "HTTP ${resp.code}: ${extractError(raw)}")
            }
            val parsed = JSONObject(raw)
            val text = parsed.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
            return CompletionResult(true, text.trim(), provider.displayName, modelName)
        }
    }

    private fun executeAnthropic(
        client: OkHttpClient,
        provider: ProviderEntity,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
        imageBase64: String?
    ): CompletionResult {
        val url = provider.baseUrl.trimEnd('/') + provider.endpointPath
        val contentArr = JSONArray().apply {
            if (!imageBase64.isNullOrBlank()) {
                put(
                    JSONObject()
                        .put("type", "image")
                        .put(
                            "source",
                            JSONObject()
                                .put("type", "base64")
                                .put("media_type", "image/jpeg")
                                .put("data", imageBase64)
                        )
                )
            }
            put(JSONObject().put("type", "text").put("text", userPrompt))
        }
        val bodyJson = JSONObject()
            .put("model", modelName.ifBlank { "claude-3-5-sonnet-latest" })
            .put("max_tokens", 1024)
            .put("system", systemPrompt)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentArr)))

        val reqBuilder = Request.Builder()
            .url(url)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .post(bodyJson.toString().toRequestBody(jsonMedia))
        applyCustomHeaders(reqBuilder, provider.customHeadersJson)

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return CompletionResult(false, "", provider.displayName, modelName, "HTTP ${resp.code}: ${extractError(raw)}")
            }
            val parsed = JSONObject(raw)
            val text = parsed.optJSONArray("content")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
            return CompletionResult(true, text.trim(), provider.displayName, modelName)
        }
    }

    private fun executeOpenAiStyle(
        client: OkHttpClient,
        provider: ProviderEntity,
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        userPrompt: String,
        imageBase64: String?
    ): CompletionResult {
        val url = provider.baseUrl.trimEnd('/') + provider.endpointPath
        val userContent: Any = if (!imageBase64.isNullOrBlank()) {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", userPrompt))
                put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64"))
                )
            }
        } else {
            userPrompt
        }

        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userContent))

        val bodyJson = JSONObject()
            .put("model", modelName.ifBlank { "gpt-4o-mini" })
            .put("messages", messages)
            .put("temperature", 0.2)

        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }
        applyCustomHeaders(reqBuilder, provider.customHeadersJson)

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                return CompletionResult(false, "", provider.displayName, modelName, "HTTP ${resp.code}: ${extractError(raw)}")
            }
            val parsed = JSONObject(raw)
            val text = parsed.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
            return CompletionResult(true, text.trim(), provider.displayName, modelName)
        }
    }

    private fun applyCustomHeaders(builder: Request.Builder, headersJson: String) {
        if (headersJson.isBlank() || headersJson == "{}") return
        runCatching {
            val obj = JSONObject(headersJson)
            obj.keys().forEach { key ->
                val value = obj.optString(key)
                if (key.isNotBlank() && value.isNotBlank()) {
                    builder.addHeader(key, value)
                }
            }
        }
    }

    private fun extractError(raw: String): String {
        return runCatching {
            val obj = JSONObject(raw)
            obj.optJSONObject("error")?.optString("message")
                ?: obj.optString("message")
                ?: raw.take(220)
        }.getOrDefault(raw.take(220))
    }

    private fun defaultModelFor(type: ProviderType): String = when (type) {
        ProviderType.GEMINI -> "gemini-2.5-flash"
        ProviderType.OPENAI -> "gpt-4o-mini"
        ProviderType.ANTHROPIC -> "claude-3-5-sonnet-latest"
        ProviderType.OPENROUTER -> "openai/gpt-4o-mini"
        else -> "llama3.2"
    }
}
