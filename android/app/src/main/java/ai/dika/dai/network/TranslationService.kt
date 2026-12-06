package ai.dika.dai.network

import ai.dika.dai.core.ModelConfig
import ai.dika.dai.core.NativeBridge
import ai.dika.dai.core.ProviderConfig
import ai.dika.dai.core.TranslationRequest

/** Uses the same provider plumbing as the agent; prompts come from the core. */
class TranslationService(private val models: ModelService) {

    suspend fun translate(
        provider: ProviderConfig,
        model: ModelConfig,
        apiKey: String,
        request: TranslationRequest,
    ): String {
        if (request.text.isBlank()) return ""
        val messages = NativeBridge.buildTranslationMessages(request)
        val response = models.complete(provider, model, messages, apiKey)
        return response.text.trim()
    }
}
