package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Build
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.io.ByteArrayInputStream
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.ui.components.DAIFloatingPillChip
import com.example.ui.components.DAIProgressIndicator
import com.example.ui.components.DAITextField
import com.example.ui.components.DaiButtonStyle
import com.example.ui.components.LocalDockBottomPadding
import com.example.ui.theme.DaiEmerald
import com.example.ui.theme.DaiMotion
import com.example.ui.viewmodel.TranslationUiState
import com.example.ui.viewmodel.VisionScreenState
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    browserState: BrowserUiState,
    browserAdapter: InternalWebViewBrowserAdapter,
    onSummarizePage: (String) -> Unit,
    reducedMotion: Boolean = false
) {
    var urlInput by remember(browserState.currentUrl) { mutableStateOf(browserState.currentUrl) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var rendererCrashNotice by remember { mutableStateOf<String?>(null) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    val scope = rememberCoroutineScope()

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        runCatching { activeWebView?.onPause() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        runCatching { activeWebView?.onResume() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Browser Agent", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                DAIFloatingPillChip(
                    label = if (browserState.liteMode) "Lite ON" else "Full",
                    selected = browserState.liteMode,
                    onClick = { browserAdapter.toggleLiteMode() },
                    reducedMotion = reducedMotion,
                    testTag = "browser_lite_mode_chip"
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DAITextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = "URL",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(
                        onGo = { scope.launch { browserAdapter.openUrl(urlInput) } }
                    ),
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
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAIButton(
                        text = "Extract",
                        onClick = { scope.launch { browserAdapter.extractPageText() } },
                        style = DaiButtonStyle.TONAL,
                        testTag = "browser_extract_button"
                    )
                    DAIButton(
                        text = "Summarize",
                        onClick = {
                            scope.launch {
                                browserAdapter.extractPageText()
                                onSummarizePage("Extract and summarize ${browserState.currentUrl} in D.A.I Browser")
                            }
                        },
                        icon = Icons.Rounded.AutoAwesome,
                        testTag = "browser_summarize_button"
                    )
                }
            }
            AnimatedVisibility(
                visible = browserState.isLoading,
                enter = fadeIn(DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.STATE_STIFFNESS, reducedMotion)),
                exit = fadeOut(DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.PANEL_EXIT_STIFFNESS, reducedMotion))
            ) {
                Column {
                    Spacer(Modifier.height(4.dp))
                    DAIProgressIndicator(
                        progress = browserState.progress / 100f,
                        reducedMotion = reducedMotion
                    )
                }
            }
        }

        if (rendererCrashNotice != null) {
            DAICard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                borderColor = MaterialTheme.colorScheme.error
            ) {
                Text(
                    "WebView Renderer Recovered",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    rendererCrashNotice.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                DAIButton(
                    text = "Reload Browser View",
                    onClick = {
                        rendererCrashNotice = null
                        webViewGeneration++
                    },
                    icon = Icons.Rounded.Refresh,
                    style = DaiButtonStyle.TONAL,
                    testTag = "browser_reload_renderer_button"
                )
            }
        } else {
            key(webViewGeneration) {
                val destroySafely = remember {
                    { wv: WebView ->
                        if (wv.tag != "dai_webview_destroyed") {
                            wv.tag = "dai_webview_destroyed"
                            if (activeWebView === wv) activeWebView = null
                            browserAdapter.detachWebView(wv)
                            runCatching { wv.onPause() }
                            runCatching { wv.stopLoading() }
                            runCatching { wv.webChromeClient = null }
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            runCatching { wv.destroy() }
                        }
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            activeWebView = this
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = false
                                allowFileAccess = false
                                allowContentAccess = false
                                setGeolocationEnabled(false)
                                mediaPlaybackRequiresUserGesture = true
                                setSupportMultipleWindows(false)
                                setNeedInitialFocus(false)
                                builtInZoomControls = true
                                displayZoomControls = false
                                useWideViewPort = true
                                loadWithOverviewMode = true
                                cacheMode = WebSettings.LOAD_DEFAULT
                                loadsImagesAutomatically = !browserState.liteMode
                                blockNetworkImage = browserState.liteMode
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val scheme = request?.url?.scheme.orEmpty()
                                    return scheme != "http" && scheme != "https"
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString().orEmpty()
                                    if (reqUrl.isNotBlank() && browserAdapter.shouldBlockLightweightRequest(reqUrl)) {
                                        return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                                    }
                                    return null
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    browserAdapter.onPageProgress(url, view?.title, 15, view?.canGoBack() == true, view?.canGoForward() == true)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    browserAdapter.onPageProgress(url, view?.title, 100, view?.canGoBack() == true, view?.canGoForward() == true)
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame == true) {
                                        browserAdapter.onPageError(error?.description?.toString())
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    val crashed = detail?.didCrash() == true
                                    view?.let { wv -> destroySafely(wv) }
                                    if (webViewGeneration == 0) {
                                        webViewGeneration++
                                    } else {
                                        rendererCrashNotice = if (crashed) {
                                            "Chromium renderer stopped unexpectedly. Tap Reload Browser View or use Extract for headless fetch."
                                        } else {
                                            "System reclaimed WebView renderer memory. Tap Reload Browser View to resume."
                                        }
                                    }
                                    return true
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    browserAdapter.onPageProgress(view?.url, view?.title, newProgress, view?.canGoBack() == true, view?.canGoForward() == true)
                                }
                            }
                            browserAdapter.attachWebView(this)
                            if (browserAdapter.isSafeWebUrl(browserState.currentUrl)) {
                                loadUrl(browserState.currentUrl)
                            }
                        }
                    },
                    onRelease = { wv ->
                        destroySafely(wv)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }

        AnimatedVisibility(
            visible = browserState.extractedText.isNotBlank(),
            enter = DaiMotion.springRevealEnter(reducedMotion = reducedMotion),
            exit = DaiMotion.springRevealExit(reducedMotion = reducedMotion)
        ) {
            DAICard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                reducedMotion = reducedMotion
            ) {
                Text("Extracted Page Content (${browserState.extractedText.length} chars)", style = MaterialTheme.typography.labelMedium, color = DaiEmerald)
                Spacer(Modifier.height(4.dp))
                Text(browserState.extractedText.take(360), style = MaterialTheme.typography.bodySmall, maxLines = 4)
            }
        }
        Spacer(Modifier.height((LocalDockBottomPadding.current - 16.dp).coerceAtLeast(0.dp)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenVisionScreen(
    visionState: VisionScreenState,
    captureActive: Boolean,
    accessibilityConnected: Boolean,
    sendScreenshotsEnabled: Boolean,
    onObserveScreen: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onPickPhotoForOcr: (android.net.Uri) -> Unit,
    onAnalyzeWithAi: () -> Unit,
    reducedMotion: Boolean = false
) {
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickPhotoForOcr(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = LocalDockBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Screen Vision & OCR", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (sendScreenshotsEnabled) "Stealth Vision mode: silent Accessibility frames may be sent to vision models."
                else "Privacy text-only mode: only extracted Accessibility & OCR text is sent.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Stealth Sources (Zero Share-Screen Dialog)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "• Accessibility UI Tree: ${if (accessibilityConnected) "Connected" else "Disabled"}\n" +
                        "• Silent Accessibility Frame Capture: ${if (captureActive) "Ready (Android 11+)" else "Enable Accessibility"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DAIButton(
                        text = "Observe Now",
                        onClick = onObserveScreen,
                        modifier = Modifier.weight(1f),
                        testTag = "vision_observe_button"
                    )
                    if (!accessibilityConnected) {
                        DAIButton(
                            text = "Enable Accessibility",
                            onClick = onOpenAccessibilitySettings,
                            style = DaiButtonStyle.TONAL,
                            icon = Icons.Rounded.CameraAlt,
                            modifier = Modifier.weight(1f),
                            testTag = "vision_enable_accessibility_button"
                        )
                    }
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

        item(key = "vision_scanning_bar") {
            AnimatedVisibility(
                visible = visionState.isScanning,
                enter = fadeIn(DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.STATE_STIFFNESS, reducedMotion)),
                exit = fadeOut(DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.PANEL_EXIT_STIFFNESS, reducedMotion))
            ) {
                DAIProgressIndicator(progress = null, reducedMotion = reducedMotion)
            }
        }

        item(key = "vision_error_card") {
            AnimatedVisibility(
                visible = !visionState.error.isNullOrBlank(),
                enter = DaiMotion.springRevealEnter(reducedMotion = reducedMotion),
                exit = DaiMotion.springRevealExit(reducedMotion = reducedMotion)
            ) {
                DAICard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.error,
                    reducedMotion = reducedMotion
                ) {
                    Text(visionState.error.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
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
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Observation ${obs.observationId}",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                    )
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

            item(key = "vision_ai_analysis_card") {
                AnimatedVisibility(
                    visible = visionState.aiAnalysis.isNotBlank(),
                    enter = DaiMotion.springRevealEnter(reducedMotion = reducedMotion),
                    exit = DaiMotion.springRevealExit(reducedMotion = reducedMotion)
                ) {
                    DAICard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = DaiEmerald.copy(alpha = 0.5f),
                        reducedMotion = reducedMotion
                    ) {
                        Text("Grounded AI Analysis", style = MaterialTheme.typography.titleSmall, color = DaiEmerald)
                        Spacer(Modifier.height(6.dp))
                        Text(visionState.aiAnalysis, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            items(
                items = obs.visibleItems.take(25),
                key = { node -> "${node.source}_${node.left}_${node.top}_${System.identityHashCode(node)}" }
            ) { node ->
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
    onClearCache: () -> Unit,
    reducedMotion: Boolean = false
) {
    val targetOptions = listOf("Indonesian", "English", "Japanese", "Korean", "Spanish", "Arabic")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = LocalDockBottomPadding.current),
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
            DAICard(modifier = Modifier.fillMaxWidth(), reducedMotion = reducedMotion) {
                Text("Target Language (Source: $sourceLang)", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    targetOptions.forEach { lang ->
                        DAIFloatingPillChip(
                            label = lang,
                            selected = targetLang == lang,
                            onClick = { onLanguagesChange("Auto", lang) },
                            reducedMotion = reducedMotion,
                            testTag = "lang_pill_$lang"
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
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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

        item(key = "translation_loading_bar") {
            AnimatedVisibility(
                visible = translationState.isTranslating,
                enter = fadeIn(DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.STATE_STIFFNESS, reducedMotion)),
                exit = fadeOut(DaiMotion.floatSpec(DaiMotion.PANEL_EXIT_DAMPING, DaiMotion.PANEL_EXIT_STIFFNESS, reducedMotion))
            ) {
                DAIProgressIndicator(progress = null, reducedMotion = reducedMotion)
            }
        }

        item(key = "translation_error_card") {
            AnimatedVisibility(
                visible = !translationState.error.isNullOrBlank(),
                enter = DaiMotion.springRevealEnter(reducedMotion = reducedMotion),
                exit = DaiMotion.springRevealExit(reducedMotion = reducedMotion)
            ) {
                DAICard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.error,
                    reducedMotion = reducedMotion
                ) {
                    Text(translationState.error.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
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
