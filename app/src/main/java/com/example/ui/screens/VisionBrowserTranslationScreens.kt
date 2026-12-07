package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.BrowserUiState
import com.example.browser.InternalWebViewBrowserAdapter
import com.example.data.local.TranslationCacheEntity
import com.example.ui.components.DAIButton
import com.example.ui.components.DAICard
import com.example.ui.components.DAIProgressIndicator
import com.example.ui.components.DAITextField
import com.example.ui.components.DaiButtonStyle
import com.example.ui.theme.DaiEmerald
import com.example.ui.viewmodel.TranslationUiState
import com.example.ui.viewmodel.VisionScreenState
import kotlinx.coroutines.launch

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    browserState: BrowserUiState,
    browserAdapter: InternalWebViewBrowserAdapter,
    onSummarizePage: (String) -> Unit
) {
    var urlInput by remember(browserState.currentUrl) { mutableStateOf(browserState.currentUrl) }
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("D.A.I Browser Agent", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DAITextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = "URL",
                    modifier = Modifier.weight(1f),
                    testTag = "browser_url_input"
                )
                DAIButton(
                    text = "Go",
                    onClick = { scope.launch { browserAdapter.openUrl(urlInput) } },
                    testTag = "browser_go_button"
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { browserAdapter.goBack() }, enabled = browserState.canGoBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                IconButton(onClick = { browserAdapter.goForward() }, enabled = browserState.canGoForward) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward")
                }
                IconButton(onClick = { browserAdapter.reload() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reload")
                }
                IconButton(onClick = { browserAdapter.clearSession() }) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear browser session")
                }
                Spacer(Modifier.weight(1f))
                DAIButton(
                    text = "Extract",
                    onClick = { scope.launch { browserAdapter.extractPageText() } },
                    style = DaiButtonStyle.TONAL,
                    testTag = "browser_extract_button"
                )
                Spacer(Modifier.width(6.dp))
                DAIButton(
                    text = "Summarize",
                    onClick = { onSummarizePage("Extract and summarize ${browserState.currentUrl} in D.A.I Browser") },
                    icon = Icons.Rounded.AutoAwesome,
                    testTag = "browser_summarize_button"
                )
            }
            if (browserState.isLoading) {
                DAIProgressIndicator(progress = browserState.progress / 100f)
            }
        }

        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val scheme = request?.url?.scheme.orEmpty()
                            return scheme != "http" && scheme != "https"
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            browserAdapter.onPageProgress(url, view?.title, 15, view?.canGoBack() == true, view?.canGoForward() == true)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            browserAdapter.onPageProgress(url, view?.title, 100, view?.canGoBack() == true, view?.canGoForward() == true)
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            browserAdapter.onPageProgress(view?.url, view?.title, newProgress, view?.canGoBack() == true, view?.canGoForward() == true)
                        }
                    }
                    browserAdapter.attachWebView(this)
                    loadUrl(browserState.currentUrl)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )

        DisposableEffect(Unit) {
            onDispose { /* WebView detaches when view leaves composition */ }
        }

        if (browserState.extractedText.isNotBlank()) {
            DAICard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Text("Extracted Page Content (${browserState.extractedText.length} chars)", style = MaterialTheme.typography.labelMedium, color = DaiEmerald)
                Spacer(Modifier.height(4.dp))
                Text(browserState.extractedText.take(360), style = MaterialTheme.typography.bodySmall, maxLines = 4)
            }
        }
    }
}

@Composable
fun ScreenVisionScreen(
    visionState: VisionScreenState,
    captureActive: Boolean,
    accessibilityConnected: Boolean,
    sendScreenshotsEnabled: Boolean,
    onObserveScreen: () -> Unit,
    onRequestCaptureConsent: () -> Unit,
    onStopCapture: () -> Unit,
    onPickPhotoForOcr: (android.net.Uri) -> Unit,
    onAnalyzeWithAi: () -> Unit
) {
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhotoForOcr(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Screen Vision & OCR", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (sendScreenshotsEnabled) "Vision mode: compressed frames may be sent to vision-capable models."
                else "Privacy text-only mode: only extracted Accessibility & OCR text is sent.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Sources", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "• Accessibility: ${if (accessibilityConnected) "Connected" else "Disabled"}\n" +
                        "• MediaProjection Capture: ${if (captureActive) "Active" else "Not Active"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DAIButton(
                        text = "Observe Now",
                        onClick = onObserveScreen,
                        modifier = Modifier.weight(1f),
                        testTag = "vision_observe_button"
                    )
                    DAIButton(
                        text = if (captureActive) "Stop Capture" else "Screen Consent",
                        onClick = if (captureActive) onStopCapture else onRequestCaptureConsent,
                        style = if (captureActive) DaiButtonStyle.DESTRUCTIVE else DaiButtonStyle.TONAL,
                        icon = Icons.Rounded.CameraAlt,
                        modifier = Modifier.weight(1f),
                        testTag = "vision_capture_consent_button"
                    )
                }
                Spacer(Modifier.height(8.dp))
                DAIButton(
                    text = "OCR Photo via Android Photo Picker",
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    style = DaiButtonStyle.OUTLINE,
                    icon = Icons.Rounded.PhotoLibrary,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "vision_photo_picker_button"
                )
            }
        }

        if (visionState.isScanning) {
            item { DAIProgressIndicator(progress = null) }
        }

        if (!visionState.error.isNullOrBlank()) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth(), borderColor = MaterialTheme.colorScheme.error) {
                    Text(visionState.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        val obs = visionState.observation
        if (obs == null) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("No observation captured yet", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Tap Observe Now to inspect Accessibility nodes/screen capture, or run ML Kit OCR on a picked image.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Observation ${obs.observationId}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        DAIButton(
                            text = "Analyze with AI",
                            onClick = onAnalyzeWithAi,
                            icon = Icons.Rounded.AutoAwesome,
                            testTag = "vision_analyze_ai_button"
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Sources: ${obs.sourceTypes.joinToString(", ")} • Items: ${obs.visibleItems.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (obs.captureLimitations.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Limitations: ${obs.captureLimitations.joinToString("; ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (obs.ocrFullText.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text("OCR Text:", style = MaterialTheme.typography.labelMedium)
                        Text(obs.ocrFullText, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (visionState.aiAnalysis.isNotBlank()) {
                item {
                    DAICard(modifier = Modifier.fillMaxWidth(), borderColor = DaiEmerald.copy(alpha = 0.5f)) {
                        Text("Grounded AI Analysis", style = MaterialTheme.typography.titleSmall, color = DaiEmerald)
                        Spacer(Modifier.height(6.dp))
                        Text(visionState.aiAnalysis, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            items(obs.visibleItems.take(25)) { node ->
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        node.text.ifBlank { node.contentDescription.ifBlank { "(Unlabeled element)" } },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "${node.source} • Bounds(${node.left},${node.top},${node.right},${node.bottom})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TranslationScreen(
    translationState: TranslationUiState,
    sourceLang: String,
    targetLang: String,
    history: List<TranslationCacheEntity>,
    onInputChange: (String) -> Unit,
    onLanguagesChange: (String, String) -> Unit,
    onTranslateInput: () -> Unit,
    onTranslateObservedScreen: () -> Unit,
    onClearCache: () -> Unit
) {
    val targetOptions = listOf("Indonesian", "English", "Japanese", "Korean", "Spanish", "Arabic")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Live Translation", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Auto-detects source language, deduplicates segments, and caches identical translations.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Target Language (Source: $sourceLang)", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    targetOptions.forEach { lang ->
                        FilterChip(
                            selected = targetLang == lang,
                            onClick = { onLanguagesChange("Auto", lang) },
                            label = { Text(lang) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                DAITextField(
                    value = translationState.inputText,
                    onValueChange = onInputChange,
                    label = "Text lines to translate",
                    placeholder = "Paste or type text, or translate active screen",
                    singleLine = false,
                    maxLines = 4,
                    testTag = "translation_input"
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DAIButton(
                        text = "Translate Text",
                        onClick = onTranslateInput,
                        icon = Icons.Rounded.Translate,
                        enabled = translationState.inputText.isNotBlank() && !translationState.isTranslating,
                        modifier = Modifier.weight(1f),
                        testTag = "translation_run_button"
                    )
                    DAIButton(
                        text = "Screen Text",
                        onClick = onTranslateObservedScreen,
                        style = DaiButtonStyle.TONAL,
                        enabled = !translationState.isTranslating,
                        modifier = Modifier.weight(1f),
                        testTag = "translation_screen_button"
                    )
                }
            }
        }

        if (translationState.isTranslating) {
            item { DAIProgressIndicator(progress = null) }
        }

        if (!translationState.error.isNullOrBlank()) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth(), borderColor = MaterialTheme.colorScheme.error) {
                    Text(translationState.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        if (translationState.segments.isNotEmpty()) {
            item { Text("Live Results", style = MaterialTheme.typography.titleMedium) }
            items(translationState.segments, key = { it.id }) { seg ->
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("${seg.detectedSourceLang} → ${seg.targetLang} ${if (seg.fromCache) "(Cached)" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text(seg.originalText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(seg.translatedText, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cached History (${history.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                DAIButton(text = "Clear Cache", onClick = onClearCache, style = DaiButtonStyle.OUTLINE)
            }
        }

        items(history.take(10), key = { it.cacheKey }) { cached ->
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("${cached.detectedSourceLang} → ${cached.targetLang}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(cached.sourceText, style = MaterialTheme.typography.bodySmall)
                Text(cached.translatedText, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
