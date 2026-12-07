package com.example.app

import android.app.Application
import android.content.Context
import com.example.accessibility.DaiAccessibilityService
import com.example.agent.AgentEnvironmentDriver
import com.example.agent.AgentOrchestrator
import com.example.bridge.PermissionSnapshot
import com.example.bridge.ScreenObservation
import com.example.browser.InternalWebViewBrowserAdapter
import com.example.capture.ScreenCaptureManager
import com.example.data.local.DaiDatabase
import com.example.data.repository.DaiRepository
import com.example.permissions.PermissionMonitor
import com.example.providers.MultiProviderClient
import com.example.security.AppPreferencesStore
import com.example.security.EncryptedCredentialStore
import com.example.translation.TranslationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

class AndroidAgentDriver(
    private val permissionMonitor: PermissionMonitor,
    private val captureManager: ScreenCaptureManager,
    private val browserAdapter: InternalWebViewBrowserAdapter
) : AgentEnvironmentDriver {

    override fun currentPermissions(userConfirmedHighImpact: Boolean): PermissionSnapshot {
        return PermissionSnapshot(
            overlayGranted = permissionMonitor.isOverlayGranted(),
            accessibilityEnabled = permissionMonitor.isAccessibilityServiceEnabled(),
            captureConsented = captureManager.isProjectionActive.value,
            browserReady = true,
            userConfirmedHighImpact = userConfirmedHighImpact
        )
    }

    override suspend fun observeScreen(includeScreenshot: Boolean): ScreenObservation {
        val a11yObs = DaiAccessibilityService.currentInstance()?.captureSnapshot()
            ?: DaiAccessibilityService.latestObservation.value

        val frame = if (captureManager.isProjectionActive.value) {
            captureManager.captureSingleFrame()
        } else null

        val ocrObs = if (frame != null) {
            val res = captureManager.runOcrOnBitmap(frame, includeScreenshot)
            frame.recycle()
            res
        } else null

        val browserState = browserAdapter.state.value
        val combinedItems = buildList {
            if (a11yObs != null) addAll(a11yObs.visibleItems)
            if (ocrObs != null) addAll(ocrObs.visibleItems)
        }
        val sources = buildList {
            if (a11yObs != null) add("ACCESSIBILITY")
            if (ocrObs != null) add("MEDIA_PROJECTION_OCR")
            if (browserState.extractedText.isNotBlank()) add("BROWSER_DOM")
        }
        val limitations = buildList {
            if (a11yObs == null) add("Accessibility Service is disabled or no external window snapshot available.")
            if (!captureManager.isProjectionActive.value) add("MediaProjection capture is not active.")
        }

        val combinedText = buildString {
            if (ocrObs != null && ocrObs.ocrFullText.isNotBlank()) appendLine(ocrObs.ocrFullText)
            if (browserState.extractedText.isNotBlank()) {
                appendLine("Browser URL: ${browserState.currentUrl}")
                appendLine(browserState.extractedText.take(2500))
            }
        }.trim()

        return ScreenObservation(
            observationId = "obs_${UUID.randomUUID().toString().take(8)}",
            timestamp = System.currentTimeMillis(),
            widthPx = a11yObs?.widthPx ?: ocrObs?.widthPx ?: 1080,
            heightPx = a11yObs?.heightPx ?: ocrObs?.heightPx ?: 2400,
            sourceTypes = sources.ifEmpty { listOf("METADATA_ONLY") },
            packageName = a11yObs?.packageName.orEmpty(),
            windowTitle = a11yObs?.windowTitle.orEmpty().ifBlank { browserState.pageTitle },
            visibleItems = combinedItems,
            ocrFullText = combinedText,
            captureLimitations = limitations,
            screenshotBase64 = if (includeScreenshot) ocrObs?.screenshotBase64 else null
        )
    }

    override suspend fun performAccessibilityTap(target: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return svc.tapTarget(target)
    }

    override suspend fun performAccessibilityScroll(direction: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return svc.scrollWindow(direction)
    }

    override suspend fun performAccessibilityInput(target: String, text: String): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return svc.inputText(target, text)
    }

    override suspend fun performAccessibilityBack(): Result<String> {
        val svc = DaiAccessibilityService.currentInstance()
            ?: return Result.failure(IllegalStateException("Accessibility Service is not active."))
        return svc.navigateBack()
    }

    override suspend fun browserOpen(url: String): Result<String> = browserAdapter.openUrl(url)

    override suspend fun browserExtract(): Result<String> = browserAdapter.extractPageText()

    override suspend fun browserClick(selectorOrText: String): Result<String> =
        browserAdapter.clickElementByText(selectorOrText)

    override suspend fun browserFill(selector: String, value: String): Result<String> =
        browserAdapter.fillInput(selector, value)
}

class DaiAppContainer(context: Context) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database = DaiDatabase.getInstance(context)
    val credentialStore = EncryptedCredentialStore(context)
    val preferencesStore = AppPreferencesStore(context)
    val repository = DaiRepository(database, credentialStore)
    val providerClient = MultiProviderClient()
    val translationEngine = TranslationEngine(repository, providerClient)
    val permissionMonitor = PermissionMonitor(context)
    val captureManager = ScreenCaptureManager(context)
    val browserAdapter = InternalWebViewBrowserAdapter()
    val driver = AndroidAgentDriver(permissionMonitor, captureManager, browserAdapter)
    val orchestrator = AgentOrchestrator(
        repository = repository,
        preferencesStore = preferencesStore,
        providerClient = providerClient,
        translationEngine = translationEngine,
        driver = driver,
        scope = appScope
    )

    init {
        appScope.launch {
            repository.seedInitialCatalogIfEmpty()
        }
    }
}

class DaiApplication : Application() {
    lateinit var container: DaiAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DaiAppContainer(this)
    }
}
