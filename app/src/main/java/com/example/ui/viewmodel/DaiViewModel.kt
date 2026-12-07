package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.accessibility.DaiAccessibilityService
import com.example.app.DaiApplication
import com.example.bridge.ScreenObservation
import com.example.data.local.MemoryEntity
import com.example.data.local.ModelEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.TaskCategory
import com.example.data.local.TaskHistoryEntity
import com.example.data.local.TranslationCacheEntity
import com.example.data.local.WorkflowEntity
import com.example.overlay.FloatingOverlayService
import com.example.permissions.DevicePermissionsState
import com.example.security.DaiPreferences
import com.example.security.ThemeMode
import com.example.service.DaiForegroundService
import com.example.translation.TranslationSegment
import com.example.update.AppUpdateUiState
import com.example.update.UpdateCheckerService
import com.example.update.UpdateDeepLinkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.util.UUID

data class VisionScreenState(
    val isScanning: Boolean = false,
    val observation: ScreenObservation? = null,
    val aiAnalysis: String = "",
    val error: String? = null
)

data class TranslationUiState(
    val isTranslating: Boolean = false,
    val inputText: String = "",
    val segments: List<TranslationSegment> = emptyList(),
    val error: String? = null
)

class DaiViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as DaiApplication).container
    private val repository = container.repository
    private val prefsStore = container.preferencesStore
    private val providerClient = container.providerClient
    private val translationEngine = container.translationEngine
    val permissionMonitor = container.permissionMonitor
    val captureManager = container.captureManager
    val browserAdapter = container.browserAdapter
    val orchestrator = container.orchestrator

    private val _isPreferencesLoaded = MutableStateFlow(false)
    val isPreferencesLoaded: StateFlow<Boolean> = _isPreferencesLoaded.asStateFlow()

    val preferences: StateFlow<DaiPreferences> = prefsStore.preferences
        .let { flow ->
            kotlinx.coroutines.flow.flow {
                flow.collect {
                    _isPreferencesLoaded.value = true
                    emit(it)
                }
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            DaiPreferences()
        )

    val providers: StateFlow<List<ProviderEntity>> = repository.providers.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val models: StateFlow<List<ModelEntity>> = repository.models.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val history: StateFlow<List<TaskHistoryEntity>> = repository.history.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val workflows: StateFlow<List<WorkflowEntity>> = repository.workflows.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    private val _memorySearchQuery = MutableStateFlow("")
    val memorySearchQuery: StateFlow<String> = _memorySearchQuery.asStateFlow()

    val memoryEntries: StateFlow<List<MemoryEntity>> = combine(
        repository.memoryEntries,
        _memorySearchQuery
    ) { list, query ->
        if (query.isBlank()) list
        else list.filter {
            it.title.contains(query, ignoreCase = true) || it.content.contains(query, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val translationHistory: StateFlow<List<TranslationCacheEntity>> = repository.translationHistory.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val executionEvents = repository.recentEvents.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val permissions: StateFlow<DevicePermissionsState> = permissionMonitor.state
    val overlayRunning: StateFlow<Boolean> = FloatingOverlayService.isRunning
    val accessibilityConnected: StateFlow<Boolean> = DaiAccessibilityService.isConnected
    val captureActive: StateFlow<Boolean> = captureManager.isStealthVisionConnected
    val updateState: StateFlow<AppUpdateUiState> = container.appUpdater.state

    private val _testingProviderId = MutableStateFlow<String?>(null)
    val testingProviderId: StateFlow<String?> = _testingProviderId.asStateFlow()

    private val _visionState = MutableStateFlow(VisionScreenState())
    val visionState: StateFlow<VisionScreenState> = _visionState.asStateFlow()

    private val _translationState = MutableStateFlow(TranslationUiState())
    val translationState: StateFlow<TranslationUiState> = _translationState.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        refreshPermissions()
        viewModelScope.launch {
            val loadedPrefs = prefsStore.preferences.first()
            if (loadedPrefs.autoCheckUpdates) {
                val startedService = UpdateCheckerService.startCheck(
                    context = getApplication(),
                    manual = false,
                    repoSlug = loadedPrefs.githubRepoSlug
                )
                if (!startedService) {
                    container.appUpdater.checkForUpdates(
                        repoSlug = loadedPrefs.githubRepoSlug,
                        lastInstalledAssetId = loadedPrefs.lastInstalledReleaseAssetId,
                        silent = true
                    )
                }
            }
        }
    }

    fun refreshPermissions() {
        permissionMonitor.refresh(captureManager.isStealthVisionAvailable())
        container.appUpdater.refreshInstallPermissionFlag()
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun completeOnboarding() {
        viewModelScope.launch { prefsStore.setOnboardingCompleted(true) }
    }

    fun submitCommand(instruction: String) {
        if (instruction.isBlank()) {
            showMessage("Enter an instruction first.")
            return
        }
        DaiForegroundService.start(getApplication())
        orchestrator.startInstruction(instruction)
    }

    fun toggleFloatingOverlay(): Boolean {
        refreshPermissions()
        return if (FloatingOverlayService.isRunning.value) {
            FloatingOverlayService.stop(getApplication())
            true
        } else {
            val started = FloatingOverlayService.start(getApplication())
            if (!started) {
                showMessage("Grant 'Display over other apps' permission to launch the floating panel.")
            }
            started
        }
    }

    fun setOverlayLogoAlpha(alpha: Float) {
        viewModelScope.launch { prefsStore.setOverlayLogoAlpha(alpha) }
    }

    fun setOverlayLogoVisible(visible: Boolean) {
        viewModelScope.launch { prefsStore.setOverlayLogoVisible(visible) }
    }

    fun resetOverlayWindowSize() {
        viewModelScope.launch {
            prefsStore.saveOverlaySize(310, 380)
            showMessage("Floating panel size reset to default.")
        }
    }

    fun observeActiveContext() {
        viewModelScope.launch {
            _visionState.update { it.copy(isScanning = true, error = null) }
            val obs = container.driver.observeScreen(preferences.value.sendScreenshotsToVisionModels)
            _visionState.update { it.copy(isScanning = false, observation = obs) }
        }
    }

    fun runOcrFromPickedImage(uri: Uri) {
        viewModelScope.launch {
            _visionState.update { it.copy(isScanning = true, error = null) }
            runCatching {
                captureManager.runOcrOnUri(uri, preferences.value.sendScreenshotsToVisionModels)
            }.onSuccess { obs ->
                _visionState.update { it.copy(isScanning = false, observation = obs) }
            }.onFailure { err ->
                _visionState.update { it.copy(isScanning = false, error = err.message ?: "OCR failed") }
            }
        }
    }

    fun analyzeCurrentObservationWithAi() {
        val obs = _visionState.value.observation ?: return
        viewModelScope.launch {
            _visionState.update { it.copy(isScanning = true, error = null) }
            val providersList = repository.getAllProvidersOnce()
            val modelsList = repository.getAllModelsOnce()
            val router = com.example.providers.ProviderRouter()
            val sendImages = preferences.value.sendScreenshotsToVisionModels
            val route = router.selectRoute(
                category = TaskCategory.VISION_ANALYSIS,
                providers = providersList,
                models = modelsList,
                hasApiKey = { repository.getDecryptedApiKey(it.secretRef).isNotBlank() },
                requireVision = sendImages && obs.screenshotBase64 != null
            )
            if (route == null) {
                _visionState.update {
                    it.copy(
                        isScanning = false,
                        error = "No enabled provider with an API key (or Local endpoint) is configured."
                    )
                }
                return@launch
            }
            val (provider, model) = route
            val apiKey = repository.getDecryptedApiKey(provider.secretRef)
            val result = providerClient.complete(
                provider = provider,
                apiKey = apiKey,
                modelName = model.modelName,
                systemPrompt = "Analyze the observed Android screen context concisely. Highlight key text, UI actions, and any uncertainties.",
                userPrompt = obs.toCompactPromptContext(sendImages),
                imageBase64 = if (sendImages && model.supportsVision) obs.screenshotBase64 else null
            )
            _visionState.update {
                if (result.success) {
                    it.copy(isScanning = false, aiAnalysis = result.text)
                } else {
                    it.copy(isScanning = false, error = result.errorMessage)
                }
            }
        }
    }

    fun updateTranslationInput(text: String) {
        _translationState.update { it.copy(inputText = text) }
    }

    fun setTranslationLanguages(source: String, target: String) {
        viewModelScope.launch { prefsStore.setTranslationLanguages(source, target) }
    }

    fun translateTextLines(rawText: String) {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
        viewModelScope.launch {
            _translationState.update { it.copy(isTranslating = true, error = null) }
            val result = translationEngine.translateSegments(
                rawSegments = lines,
                sourceLangPreference = preferences.value.translationSourceLang,
                targetLang = preferences.value.translationTargetLang
            )
            result.onSuccess { segs ->
                _translationState.update { it.copy(isTranslating = false, segments = segs) }
            }.onFailure { err ->
                _translationState.update { it.copy(isTranslating = false, error = err.message) }
            }
        }
    }

    fun translateObservedScreen() {
        viewModelScope.launch {
            _translationState.update { it.copy(isTranslating = true, error = null) }
            val obs = container.driver.observeScreen(includeScreenshot = false)
            val texts = obs.visibleItems
                .filter { !it.isPassword }
                .mapNotNull { it.text.ifBlank { it.contentDescription }.takeIf { t -> t.isNotBlank() } }
                .ifEmpty {
                    obs.ocrFullText.lines().filter { it.isNotBlank() }
                }
            if (texts.isEmpty()) {
                _translationState.update {
                    it.copy(
                        isTranslating = false,
                        error = "No visible text extracted yet. Enable Accessibility or Screen Capture, or paste text below."
                    )
                }
                return@launch
            }
            val result = translationEngine.translateSegments(
                rawSegments = texts,
                sourceLangPreference = preferences.value.translationSourceLang,
                targetLang = preferences.value.translationTargetLang
            )
            result.onSuccess { segs ->
                _translationState.update { it.copy(isTranslating = false, segments = segs) }
            }.onFailure { err ->
                _translationState.update { it.copy(isTranslating = false, error = err.message) }
            }
        }
    }

    fun clearTranslationCache() {
        viewModelScope.launch {
            repository.clearTranslationCache()
            _translationState.update { it.copy(segments = emptyList()) }
            showMessage("Translation cache cleared.")
        }
    }

    fun saveProvider(provider: ProviderEntity, apiKey: String?) {
        if (!providerClient.isValidEndpointUrl(provider.baseUrl)) {
            showMessage("Invalid base URL. Must start with http:// or https://")
            return
        }
        viewModelScope.launch {
            repository.saveProvider(provider, apiKey)
            showMessage("Saved ${provider.displayName}.")
        }
    }

    fun toggleProvider(provider: ProviderEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.saveProvider(provider.copy(enabled = enabled), rawApiKey = null)
        }
    }

    fun testProviderConnection(provider: ProviderEntity) {
        viewModelScope.launch {
            _testingProviderId.value = provider.id
            val key = repository.getDecryptedApiKey(provider.secretRef)
            val providerModels = repository.getAllModelsOnce().filter { it.providerId == provider.id }
            val model = (providerModels.firstOrNull { it.isActiveForCategory } ?: providerModels.firstOrNull())?.modelName.orEmpty()
            val result = providerClient.testConnection(provider, key, model)
            repository.updateProviderTestResult(
                providerId = provider.id,
                status = if (result.success) "Connected (${result.latencyMs}ms)" else "Failed",
                message = result.message
            )
            _testingProviderId.value = null
            showMessage(if (result.success) "${provider.displayName}: ${result.message}" else "${provider.displayName} failed: ${result.message}")
        }
    }

    fun deleteProvider(id: String) {
        viewModelScope.launch { repository.deleteProvider(id) }
    }

    fun saveModel(model: ModelEntity) {
        viewModelScope.launch {
            repository.saveModel(model)
            showMessage("Saved model ${model.displayName}.")
        }
    }

    fun activateModel(model: ModelEntity) {
        viewModelScope.launch {
            repository.setModelActiveForCategory(model)
            showMessage("Active model set to ${model.displayName}.")
        }
    }

    fun deleteModel(id: String) {
        viewModelScope.launch { repository.deleteModel(id) }
    }

    fun saveWorkflow(name: String, description: String, stepsCsv: String, requiredPerms: String) {
        if (name.isBlank() || stepsCsv.isBlank()) {
            showMessage("Workflow name and steps are required.")
            return
        }
        val stepsJson = JSONArray(stepsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }).toString()
        viewModelScope.launch {
            repository.saveWorkflow(
                WorkflowEntity(
                    id = "wf_${UUID.randomUUID().toString().take(8)}",
                    name = name.trim(),
                    description = description.trim(),
                    stepsJson = stepsJson,
                    expectedOutcomesJson = """["All workflow steps verified"]""",
                    requiredPermissionsCsv = requiredPerms.trim()
                )
            )
            showMessage("Workflow \"$name\" saved.")
        }
    }

    fun runWorkflow(workflow: WorkflowEntity) {
        refreshPermissions()
        val reqs = workflow.requiredPermissionsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        val missing = reqs.filter { perm ->
            when (perm.uppercase()) {
                "ACCESSIBILITY" -> !permissions.value.accessibilityEnabled
                "OVERLAY" -> !permissions.value.overlayGranted
                "CAPTURE" -> !permissions.value.captureConsented
                else -> false
            }
        }
        if (missing.isNotEmpty()) {
            showMessage("Workflow blocked: missing permission(s) ${missing.joinToString(", ")}")
            return
        }
        DaiForegroundService.start(getApplication())
        orchestrator.startWorkflow(workflow)
    }

    fun deleteWorkflow(id: String) {
        viewModelScope.launch { repository.deleteWorkflow(id) }
    }

    fun setMemorySearch(query: String) {
        _memorySearchQuery.value = query
    }

    fun addMemory(category: String, title: String, content: String) {
        if (title.isBlank() || content.isBlank()) return
        viewModelScope.launch {
            repository.addMemory(category, title.trim(), content.trim())
            showMessage("Memory saved.")
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun pruneExpiredMemory() {
        viewModelScope.launch {
            repository.pruneMemoryOlderThanDays(preferences.value.memoryRetentionDays)
            showMessage("Applied ${preferences.value.memoryRetentionDays}-day retention policy.")
        }
    }

    fun clearAllMemory() {
        viewModelScope.launch {
            repository.clearAllMemory()
            showMessage("All memory entries deleted.")
        }
    }

    fun deleteHistoryItem(id: String) {
        viewModelScope.launch { repository.deleteHistory(id) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            showMessage("Task history cleared.")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsStore.setThemeMode(mode) }
    }

    fun setSendScreenshotsToVision(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setSendScreenshotsToVision(enabled) }
    }

    fun setConfirmHighImpact(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setConfirmHighImpact(enabled) }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setReducedMotion(enabled) }
    }

    fun setRetentionDays(days: Int) {
        viewModelScope.launch { prefsStore.setMemoryRetentionDays(days) }
    }

    fun wipeEncryptedVault() {
        container.credentialStore.clearAll()
        showMessage("All encrypted API keys wiped from vault.")
    }

    fun setGithubRepoSlug(slug: String) {
        viewModelScope.launch {
            prefsStore.setGithubRepoSlug(slug)
            showMessage("GitHub update repository saved.")
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { prefsStore.setAutoCheckUpdates(enabled) }
    }

    fun checkForAppUpdates(silent: Boolean = false) {
        viewModelScope.launch {
            val currentPrefs = prefsStore.preferences.first()
            val startedService = UpdateCheckerService.startCheck(
                context = getApplication(),
                manual = !silent,
                repoSlug = currentPrefs.githubRepoSlug
            )
            if (!startedService) {
                val res = container.appUpdater.checkForUpdates(
                    repoSlug = currentPrefs.githubRepoSlug,
                    lastInstalledAssetId = currentPrefs.lastInstalledReleaseAssetId,
                    silent = silent
                )
                if (!silent) {
                    res.onFailure { err ->
                        showMessage(err.message ?: "Could not check GitHub Releases.")
                    }
                }
            }
        }
    }

    fun downloadAndInstallUpdate() {
        viewModelScope.launch {
            val currentPrefs = prefsStore.preferences.first()
            val release = updateState.value.latestRelease
                ?: container.appUpdater.checkForUpdates(
                    repoSlug = currentPrefs.githubRepoSlug,
                    lastInstalledAssetId = currentPrefs.lastInstalledReleaseAssetId,
                    silent = false
                ).getOrNull()
                ?: return@launch

            val dl = container.appUpdater.downloadAndVerifyLatestApk(release)
            dl.onSuccess { file ->
                release.apkAsset?.id?.takeIf { it > 0L }?.let { assetId ->
                    prefsStore.setLastInstalledReleaseAssetId(assetId)
                }
                container.appUpdater.installApkViaPackageInstaller(file.absolutePath).onFailure { err ->
                    showMessage(err.message ?: "Unable to start PackageInstaller session.")
                }
            }.onFailure { err ->
                showMessage(err.message ?: "Failed to download release APK.")
            }
        }
    }

    fun installDownloadedApk() {
        viewModelScope.launch {
            container.appUpdater.installApkViaPackageInstaller().onFailure { err ->
                showMessage(err.message ?: "Unable to start PackageInstaller session.")
            }
        }
    }

    fun handleUpdateDeepLink(request: UpdateDeepLinkRequest) {
        refreshPermissions()
        viewModelScope.launch {
            val currentPrefs = prefsStore.preferences.first()
            val release = updateState.value.latestRelease
                ?.takeIf { request.tag == null || it.tagName.equals(request.tag, ignoreCase = true) }
                ?: container.appUpdater.checkForUpdates(
                    repoSlug = currentPrefs.githubRepoSlug,
                    lastInstalledAssetId = currentPrefs.lastInstalledReleaseAssetId,
                    silent = false
                ).getOrNull()

            if (request.autoDownload && release != null) {
                val existingPath = updateState.value.downloadedApkPath
                if (existingPath != null) {
                    container.appUpdater.installApkViaPackageInstaller(existingPath).onFailure { err ->
                        showMessage(err.message ?: "Unable to install downloaded APK.")
                    }
                } else {
                    downloadAndInstallUpdate()
                }
            }
        }
    }
}
