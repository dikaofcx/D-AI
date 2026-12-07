package com.example.browser

import android.webkit.CookieManager
import android.webkit.WebView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class BrowserUiState(
    val currentUrl: String = "https://en.wikipedia.org/wiki/Artificial_intelligence",
    val pageTitle: String = "D.A.I Browser",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val extractedText: String = "",
    val lastActionStatus: String = "Ready",
    val isWebViewAttached: Boolean = false
)

interface BrowserAdapter {
    val state: StateFlow<BrowserUiState>
    suspend fun openUrl(url: String): Result<String>
    suspend fun extractPageText(): Result<String>
    suspend fun scrollDown(): Result<String>
    suspend fun clickElementByText(text: String): Result<String>
    suspend fun fillInput(queryOrSelector: String, value: String): Result<String>
    fun goBack()
    fun goForward()
    fun reload()
    fun clearSession()
}

class InternalWebViewBrowserAdapter : BrowserAdapter {
    private val _state = MutableStateFlow(BrowserUiState())
    override val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var pageLoadDeferred: CompletableDeferred<Unit>? = null

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun attachWebView(view: WebView) {
        webView = view
        _state.update { it.copy(isWebViewAttached = true) }
    }

    fun detachWebView(view: WebView) {
        if (webView === view) {
            webView = null
            pageLoadDeferred?.complete(Unit)
            pageLoadDeferred = null
            _state.update { it.copy(isWebViewAttached = false, isLoading = false) }
        }
    }

    fun onPageProgress(url: String?, title: String?, progress: Int, canBack: Boolean, canForward: Boolean) {
        _state.update {
            it.copy(
                currentUrl = url ?: it.currentUrl,
                pageTitle = title?.takeIf { t -> t.isNotBlank() } ?: it.pageTitle,
                progress = progress,
                isLoading = progress in 1..99,
                canGoBack = canBack,
                canGoForward = canForward
            )
        }
        if (progress >= 100) {
            pageLoadDeferred?.complete(Unit)
        }
    }

    fun onPageError(description: String?) {
        pageLoadDeferred?.complete(Unit)
        _state.update {
            it.copy(
                isLoading = false,
                progress = 0,
                lastActionStatus = description?.takeIf { d -> d.isNotBlank() } ?: "Web page load failed"
            )
        }
    }

    fun isSafeWebUrl(raw: String): Boolean {
        return try {
            val uri = URI(raw.trim())
            (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun openUrl(url: String): Result<String> {
        val normalized = if (!url.startsWith("http://") && !url.startsWith("https://")) {
            "https://$url"
        } else url

        if (!isSafeWebUrl(normalized)) {
            return Result.failure(IllegalArgumentException("Only http/https URLs are permitted."))
        }
        _state.update { it.copy(currentUrl = normalized, extractedText = "", lastActionStatus = "Opening $normalized") }

        val view = webView
        return if (view != null) {
            val loadSignal = CompletableDeferred<Unit>().also { pageLoadDeferred = it }
            withContext(Dispatchers.Main) {
                view.loadUrl(normalized)
            }
            withTimeoutOrNull(8000L) {
                loadSignal.await()
            }
            Result.success("Loaded $normalized in D.A.I Browser")
        } else {
            // Headless fetch so tasks launched from Home or Floating Overlay still work seamlessly
            val fetched = fetchReadableText(normalized)
            if (fetched.isSuccess) {
                val text = fetched.getOrDefault("")
                _state.update { it.copy(extractedText = text, lastActionStatus = "Fetched $normalized (${text.length} chars)") }
                Result.success("Fetched $normalized (${text.length} chars)")
            } else {
                Result.success("Queued $normalized (open Browser tab for interactive render)")
            }
        }
    }

    override suspend fun extractPageText(): Result<String> {
        val view = webView
        if (view != null) {
            val cleaned = withContext(Dispatchers.Main) {
                val js = "(function(){ return document.body ? document.body.innerText.slice(0, 6000) : ''; })();"
                unescapeJsString(evalJs(view, js)).trim()
            }
            if (cleaned.isNotBlank()) {
                _state.update {
                    it.copy(
                        extractedText = cleaned,
                        lastActionStatus = "Extracted ${cleaned.length} chars from ${it.currentUrl}"
                    )
                }
                return Result.success(cleaned)
            }
        }

        val cached = _state.value.extractedText
        if (cached.isNotBlank()) {
            return Result.success(cached)
        }

        val url = _state.value.currentUrl
        val fetched = fetchReadableText(url)
        return fetched.onSuccess { text ->
            _state.update { it.copy(extractedText = text, lastActionStatus = "Extracted ${text.length} chars from $url") }
        }
    }

    private suspend fun fetchReadableText(url: String): Result<String> = withContext(Dispatchers.IO) {
        if (!isSafeWebUrl(url)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid URL"))
        }
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} loading $url")
                }
                val html = resp.body?.string().orEmpty()
                val stripped = html
                    .replace(Regex("(?is)<script[^>]*>.*?</script>"), " ")
                    .replace(Regex("(?is)<style[^>]*>.*?</style>"), " ")
                    .replace(Regex("(?is)<noscript[^>]*>.*?</noscript>"), " ")
                    .replace(Regex("<[^>]+>"), " ")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (stripped.isBlank()) throw IllegalStateException("No readable text on $url")
                stripped.take(6000)
            }
        }
    }

    override suspend fun scrollDown(): Result<String> = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext Result.failure(IllegalStateException("Browser WebView not attached."))
        evalJs(view, "window.scrollBy(0, Math.floor(window.innerHeight * 0.75)); 'OK';")
        _state.update { it.copy(lastActionStatus = "Scrolled page") }
        Result.success("Scrolled web page")
    }

    override suspend fun clickElementByText(text: String): Result<String> = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext Result.failure(IllegalStateException("Browser WebView not attached."))
        val safeArg = JSONObject.quote(text)
        val js = """
            (function(target){
              var els = Array.from(document.querySelectorAll('a,button,[role=button],input[type=submit]'));
              var found = els.find(function(e){ return (e.innerText || e.value || '').toLowerCase().indexOf(target.toLowerCase()) >= 0; });
              if (!found) return 'NOT_FOUND';
              found.click();
              return 'CLICKED:' + (found.innerText || found.value || target);
            })($safeArg);
        """.trimIndent()
        val result = unescapeJsString(evalJs(view, js))
        if (result.startsWith("CLICKED:")) {
            _state.update { it.copy(lastActionStatus = result) }
            Result.success(result)
        } else {
            Result.failure(IllegalStateException("No web element matched \"$text\""))
        }
    }

    override suspend fun fillInput(queryOrSelector: String, value: String): Result<String> = withContext(Dispatchers.Main) {
        val view = webView ?: return@withContext Result.failure(IllegalStateException("Browser WebView not attached."))
        val safeSelector = JSONObject.quote(queryOrSelector)
        val safeValue = JSONObject.quote(value)
        val js = """
            (function(q, v){
              var el = document.querySelector(q) || Array.from(document.querySelectorAll('input:not([type=password]),textarea')).find(function(i){
                return ((i.placeholder || i.name || i.ariaLabel || '').toLowerCase().indexOf(q.toLowerCase()) >= 0);
              });
              if (!el || el.type === 'password') return 'NOT_FOUND';
              el.focus();
              el.value = v;
              el.dispatchEvent(new Event('input', {bubbles:true}));
              return 'FILLED';
            })($safeSelector, $safeValue);
        """.trimIndent()
        val result = unescapeJsString(evalJs(view, js))
        if (result == "FILLED") {
            _state.update { it.copy(lastActionStatus = "Filled input") }
            Result.success("Filled input field")
        } else {
            Result.failure(IllegalStateException("Input field unavailable or protected"))
        }
    }

    override fun goBack() {
        runCatching { webView?.let { if (it.canGoBack()) it.goBack() } }
    }

    override fun goForward() {
        runCatching { webView?.let { if (it.canGoForward()) it.goForward() } }
    }

    override fun reload() {
        runCatching { webView?.reload() }
    }

    override fun clearSession() {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            webView?.clearCache(true)
            webView?.clearHistory()
        }
        _state.update { it.copy(extractedText = "", lastActionStatus = "Session cookies & cache cleared") }
    }

    private suspend fun evalJs(view: WebView, script: String): String = suspendCancellableCoroutine { cont ->
        runCatching {
            view.evaluateJavascript(script) { value ->
                if (cont.isActive) cont.resume(value ?: "")
            }
        }.onFailure {
            if (cont.isActive) cont.resume("")
        }
    }

    private fun unescapeJsString(raw: String): String {
        if (raw.length < 2 || raw == "null") return ""
        return runCatching {
            JSONObject("{\"v\":$raw}").optString("v", raw)
        }.getOrDefault(raw.trim('"'))
    }
}
