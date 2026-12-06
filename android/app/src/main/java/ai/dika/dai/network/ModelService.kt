package ai.dika.dai.network

import ai.dika.dai.core.ChatMessage
import ai.dika.dai.core.DaiJson
import ai.dika.dai.core.ModelConfig
import ai.dika.dai.core.NativeBridge
import ai.dika.dai.core.ParsedResponse
import ai.dika.dai.core.ProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** User-facing failure. Messages are redacted before they leave this class. */
class ModelException(message: String, val kind: Kind = Kind.Unknown) : Exception(message) {
    enum class Kind { MissingKey, Network, Auth, RateLimit, Provider, InvalidResponse, Unknown }
}

/**
 * Executes provider requests.
 *
 * The request shape (URL, headers, body) is built by the Rust core; this class
 * only performs the HTTP call and hands the raw JSON back for parsing.
 */
class ModelService(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun complete(
        provider: ProviderConfig,
        model: ModelConfig,
        messages: List<ChatMessage>,
        apiKey: String,
    ): ParsedResponse = withContext(Dispatchers.IO) {
        if (messages.isEmpty()) throw ModelException("Nothing to send to the model.", ModelException.Kind.InvalidResponse)
        val spec = try {
            NativeBridge.buildProviderRequest(provider, model, messages, apiKey)
        } catch (e: Exception) {
            throw ModelException(e.message ?: "Could not build the provider request.", ModelException.Kind.Provider)
        }
        val body = spec.body.toString().toRequestBody(JSON)
        val builder = Request.Builder().url(spec.url).header("User-Agent", "D-AI/1.0 (Android)")
        spec.headers.forEach { (name, value) -> builder.header(name, value) }
        val request = when (spec.method.uppercase()) {
            "POST" -> builder.post(body).build()
            "GET" -> builder.get().build()
            else -> builder.method(spec.method.uppercase(), body).build()
        }

        val callClient = client.newBuilder()
            .callTimeout(spec.timeoutMs.coerceIn(5_000, 180_000), TimeUnit.MILLISECONDS)
            .build()

        val response = try {
            callClient.newCall(request).execute()
        } catch (e: IOException) {
            throw ModelException(
                "Network error: ${NativeBridge.redact(e.message ?: "the request failed")}",
                ModelException.Kind.Network,
            )
        }

        response.use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ModelException(describeHttpError(resp.code, raw), kindFor(resp.code))
            }
            val json = try {
                DaiJson.parseToJsonElement(raw)
            } catch (e: Exception) {
                throw ModelException("The provider returned a non-JSON response.", ModelException.Kind.InvalidResponse)
            }
            try {
                NativeBridge.parseProviderResponse(provider, json)
            } catch (e: Exception) {
                throw ModelException(
                    NativeBridge.redact(e.message ?: "Could not parse the provider response."),
                    ModelException.Kind.InvalidResponse,
                )
            }
        }
    }

    private fun describeHttpError(code: Int, raw: String): String {
        val hint = when (code) {
            401, 403 -> "The API key was rejected. Check the key in Providers."
            404 -> "The endpoint or model was not found."
            429 -> "Rate limit reached. Wait a moment or switch models."
            in 500..599 -> "The provider is having trouble. Try again shortly."
            else -> "Request failed with HTTP $code."
        }
        val snippet = NativeBridge.redact(raw.take(220)).trim()
        return if (snippet.isEmpty()) hint else "$hint\n$snippet"
    }

    private fun kindFor(code: Int): ModelException.Kind = when (code) {
        401, 403 -> ModelException.Kind.Auth
        429 -> ModelException.Kind.RateLimit
        in 500..599 -> ModelException.Kind.Network
        else -> ModelException.Kind.Provider
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}
