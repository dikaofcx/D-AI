package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
    val captureActive: StateFlow<Boolean> = captureManager.isProjectionActive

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
    }

    fun refreshPermissions() {
        permissionMonitor.refresh(captureManager.isProjectionActive.value)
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
        DaiForegroundService.start(getApplication(), captureManager.isProjectionActive.value)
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

    fun onMediaProjectionResult(resultCode: Int, data: Intent?) {
        if (resultCode == android.app.Activity.RESULT_OK && data != null) {
            DaiForegroundService.start(getApplication(), withMediaProjection = true)
            val ok = captureManager.onConsentResult(resultCode, data)
            refreshPermissions()
            showMessage(if (ok) "Screen capture session active." else "Could not start MediaProjection.")
        } else {
            showMessage("Screen capture consent declined.")
        }
    }

    fun stopMediaProjection() {
        captureManager.stopProjection()
        refreshPermissions()
        showMessage("Screen capture stopped.")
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
            val model = repository.getAllModelsOnce().firstOrNull { it.providerId == provider.id }?.modelName.orEmpty()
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
        viewModelScope.launch { repository.setModelActiveForCategory(model) }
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
        DaiForegroundService.start(getApplication(), captureManager.isProjectionActive.value)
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
}
