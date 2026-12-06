package ai.dika.dai.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(vm: AppViewModel, onOpenAgent: () -> Unit) {
    val context = LocalContext.current
    var address by remember { mutableStateOf("") }
    var currentUrl by remember { mutableStateOf<String?>(null) }
    var pageTitle by remember { mutableStateOf("") }
    var progress by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var pageText by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var webView by remember { mutableStateOf<WebView?>(null) }

    fun normalize(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return ""
        val looksLikeUrl = trimmed.contains(".") && !trimmed.contains(" ")
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            looksLikeUrl -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=" + android.net.Uri.encode(trimmed)
        }
    }

    fun load(target: String) {
        val url = normalize(target)
        if (url.isBlank()) return
        error = null
        pageText = ""
        address = url
        webView?.loadUrl(url)
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(16.dp))
            ScreenHeader("Browser", "A private tab D.A.I can read from, with your permission.")
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Search or enter address") },
                    singleLine = true,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    textStyle = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.width(6.dp))
                Button(onClick = { load(address) }) { Text("Go") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { webView?.let { if (it.canGoBack()) it.goBack() } }) { Text("Back") }
                TextButton(onClick = { webView?.let { if (it.canGoForward()) it.goForward() } }) { Text("Forward") }
                TextButton(onClick = { webView?.reload() }) { Text("Reload") }
                TextButton(onClick = {
                    webView?.evaluateJavascript(
                        "(function(){var t=document.body?document.body.innerText:'';return t.slice(0,6000);})()",
                    ) { raw ->
                        pageText = raw
                            .removeSurrounding("\"")
                            .replace("\\n", "\n")
                            .replace("\\\"", "\"")
                            .replace("\\\\", "\\")
                    }
                }) { Text("Extract text") }
            }
            if (progress in 1..99) {
                LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.loadsImagesAutomatically = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    currentUrl = url
                                    progress = 5
                                    error = null
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    progress = 100
                                    pageTitle = view?.title.orEmpty()
                                    if (url != null) currentUrl = url
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                    errorResponse: android.webkit.WebResourceError?,
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        error = errorResponse?.description?.toString() ?: "The page could not load."
                                        progress = 100
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: android.webkit.WebResourceRequest?,
                                ): Boolean {
                                    val target = request?.url ?: return true
                                    val scheme = target.scheme ?: return true
                                    return scheme != "http" && scheme != "https"
                                }
                            }
                            webView = this
                        }
                    },
                )
                if (currentUrl == null) {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Type an address or a search", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Nothing loads until you press Go. Pages run in this sandboxed tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (error != null) {
                StateMessage("Page error", error ?: "", StateTone.Error, actionLabel = "Retry", onAction = { webView?.reload() })
            }
            if (pageText.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                ) {
                    Column(Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState()).padding(14.dp)) {
                        Text(
                            "${pageTitle.ifBlank { "Page" }} · ${pageText.length} characters extracted",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(pageText.take(1200), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        DaiTextField(question, { question = it }, "Ask about this page", singleLine = true)
                        Row {
                            Button(
                                onClick = {
                                    vm.startTask(
                                        "Using this page text, answer: ${question.ifBlank { "summarise it in five bullets" }}\n\nPage: ${pageText.take(3500)}",
                                    )
                                    onOpenAgent()
                                },
                            ) { Text("Ask D.A.I") }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { pageText = "" }) { Text("Clear") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView?.destroy(); webView = null }
    }
}
