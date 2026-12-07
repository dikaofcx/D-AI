package com.example.translation

import com.example.data.local.TaskCategory
import com.example.data.local.TranslationCacheEntity
import com.example.data.repository.DaiRepository
import com.example.providers.MultiProviderClient
import com.example.providers.ProviderRouter
import org.json.JSONArray
import java.security.MessageDigest

data class TranslationSegment(
    val id: String,
    val originalText: String,
    val detectedSourceLang: String,
    val targetLang: String,
    val translatedText: String,
    val fromCache: Boolean,
    val providerName: String
)

class TranslationEngine(
    private val repository: DaiRepository,
    private val providerClient: MultiProviderClient,
    private val providerRouter: ProviderRouter = ProviderRouter()
) {
    fun detectLanguage(text: String): String {
        val sample = text.trim()
        if (sample.isEmpty()) return "Unknown"

        val hasCjk = sample.any { it.code in 0x4E00..0x9FFF }
        val hasHiraganaKatakana = sample.any { it.code in 0x3040..0x30FF }
        val hasHangul = sample.any { it.code in 0xAC00..0xD7AF }
        val hasArabic = sample.any { it.code in 0x0600..0x06FF }
        val hasCyrillic = sample.any { it.code in 0x0400..0x04FF }

        return when {
            hasHiraganaKatakana -> "Japanese"
            hasHangul -> "Korean"
            hasCjk -> "Chinese"
            hasArabic -> "Arabic"
            hasCyrillic -> "Russian"
            else -> {
                val lower = " ${sample.lowercase()} "
                val idHits = listOf(" yang ", " dan ", " untuk ", " dengan ", " tidak ", " ini ", " saya ", " ke ").count { lower.contains(it) }
                val enHits = listOf(" the ", " and ", " for ", " with ", " that ", " this ", " is ", " to ").count { lower.contains(it) }
                val esHits = listOf(" el ", " la ", " para ", " con ", " que ", " los ").count { lower.contains(it) }
                when {
                    idHits > enHits && idHits > esHits -> "Indonesian"
                    esHits > enHits -> "Spanish"
                    enHits > 0 -> "English"
                    else -> "Latin-Script"
                }
            }
        }
    }

    suspend fun translateSegments(
        rawSegments: List<String>,
        sourceLangPreference: String,
        targetLang: String
    ): Result<List<TranslationSegment>> {
        val uniqueInputs = rawSegments
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
            .take(15)

        if (uniqueInputs.isEmpty()) {
            return Result.failure(IllegalArgumentException("No visible text segments available to translate."))
        }

        val results = mutableListOf<TranslationSegment>()
        val uncached = mutableListOf<String>()

        for (text in uniqueInputs) {
            val key = cacheKey(text, targetLang)
            val cached = repository.getCachedTranslation(key)
            if (cached != null) {
                results += TranslationSegment(
                    id = key.take(10),
                    originalText = text,
                    detectedSourceLang = cached.detectedSourceLang,
                    targetLang = cached.targetLang,
                    translatedText = cached.translatedText,
                    fromCache = true,
                    providerName = cached.providerName
                )
            } else {
                uncached += text
            }
        }

        if (uncached.isEmpty()) {
            return Result.success(results)
        }

        val providers = repository.getAllProvidersOnce()
        val models = repository.getAllModelsOnce()
        val route = providerRouter.selectRoute(
            category = TaskCategory.TRANSLATION,
            providers = providers,
            models = models,
            hasApiKey = { repository.getDecryptedApiKey(it.secretRef).isNotBlank() }
        ) ?: return Result.failure(
            IllegalStateException("No enabled AI provider with a valid API key (or Local endpoint) is configured for translation.")
        )

        val (provider, model) = route
        val apiKey = repository.getDecryptedApiKey(provider.secretRef)
        val providerLabel = "${provider.displayName} (${model.displayName})"

        val translatedBatch: List<String>? = if (uncached.size > 1) {
            val inputJson = JSONArray(uncached).toString()
            val batchCompletion = providerClient.complete(
                provider = provider,
                apiKey = apiKey,
                modelName = model.modelName,
                systemPrompt = "You are a precise live screen translator. Translate each string in the JSON array to $targetLang in the exact same order. Return ONLY a JSON array of translated strings.",
                userPrompt = inputJson
            )
            if (batchCompletion.success) {
                parseJsonStringArray(batchCompletion.text, expectedSize = uncached.size)
            } else null
        } else null

        if (translatedBatch != null) {
            uncached.forEachIndexed { idx, segment ->
                val detected = if (sourceLangPreference == "Auto") detectLanguage(segment) else sourceLangPreference
                val translated = translatedBatch[idx]
                val key = cacheKey(segment, targetLang)
                repository.cacheTranslation(
                    TranslationCacheEntity(
                        cacheKey = key,
                        sourceText = segment,
                        detectedSourceLang = detected,
                        targetLang = targetLang,
                        translatedText = translated,
                        providerName = providerLabel
                    )
                )
                results += TranslationSegment(
                    id = key.take(10),
                    originalText = segment,
                    detectedSourceLang = detected,
                    targetLang = targetLang,
                    translatedText = translated,
                    fromCache = false,
                    providerName = providerLabel
                )
            }
            return Result.success(results)
        }

        for (segment in uncached) {
            val detected = if (sourceLangPreference == "Auto") detectLanguage(segment) else sourceLangPreference
            val completion = providerClient.complete(
                provider = provider,
                apiKey = apiKey,
                modelName = model.modelName,
                systemPrompt = "You are a precise live screen translator. Translate the user text cleanly to $targetLang. Return ONLY the translated text.",
                userPrompt = segment
            )
            if (!completion.success) {
                return Result.failure(IllegalStateException(completion.errorMessage.ifBlank { "Translation request failed" }))
            }
            val key = cacheKey(segment, targetLang)
            repository.cacheTranslation(
                TranslationCacheEntity(
                    cacheKey = key,
                    sourceText = segment,
                    detectedSourceLang = detected,
                    targetLang = targetLang,
                    translatedText = completion.text,
                    providerName = providerLabel
                )
            )
            results += TranslationSegment(
                id = key.take(10),
                originalText = segment,
                detectedSourceLang = detected,
                targetLang = targetLang,
                translatedText = completion.text,
                fromCache = false,
                providerName = providerLabel
            )
        }

        return Result.success(results)
    }

    private fun parseJsonStringArray(raw: String, expectedSize: Int): List<String>? {
        return runCatching {
            val start = raw.indexOf('[')
            val end = raw.lastIndexOf(']')
            if (start < 0 || end <= start) return null
            val arr = JSONArray(raw.substring(start, end + 1))
            if (arr.length() != expectedSize) return null
            (0 until arr.length()).map { arr.optString(it, "").trim() }
                .takeIf { list -> list.all { it.isNotEmpty() } }
        }.getOrNull()
    }

    private fun cacheKey(text: String, targetLang: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$targetLang::$text".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}
