package ai.dika.dai.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ai.dika.dai.AppContainer
import ai.dika.dai.agent.AgentController
import ai.dika.dai.agent.OcrReader
import ai.dika.dai.agent.ScreenCaptureService
import ai.dika.dai.agent.SystemCapabilities
import ai.dika.dai.core.MemoryKind
import ai.dika.dai.core.MemoryRecord
import ai.dika.dai.core.ModelConfig
import ai.dika.dai.core.NativeBridge
import ai.dika.dai.core.Observation
import ai.dika.dai.core.ProviderConfig
import ai.dika.dai.core.TaskState
import ai.dika.dai.core.TranslationRequest
import ai.dika.dai.core.Workflow
import ai.dika.dai.data.prefs.AppSettings
import ai.dika.dai.data.prefs.ThemeMode
import ai.dika.dai.network.TranslationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class AppViewModel(
    private val container: AppContainer,
    private val app: Application,
) : ViewModel() {

    private val ocr = OcrReader()
    private val translation = TranslationService(container.models)

    val settings: StateFlow<AppSettings> = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val providers: StateFlow<List<ProviderConfig>> = container.providers.providers
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val models: StateFlow<List<ModelConfig>> = container.providers.models
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val history: StateFlow<List<TaskState>> = container.tasks.history()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val memories: StateFlow<List<MemoryRecord>> = container.memories.memories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val workflows: StateFlow<List<Workflow>> = container.workflows.workflows
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val agent: StateFlow<AgentController.UiState> = container.agent.state

    private val _capabilities = MutableStateFlow(SystemCapabilities.snapshot(app))
    val capabilities: StateFlow<ai.dika.dai.core.Capabilities> = _capabilities.asStateFlow()

    private val _working = MutableStateFlow<String?>(null)
    val working: StateFlow<String?> = _working.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _testResults = MutableStateFlow<Map<String, String>>(emptyMap())
    val testResults: StateFlow<Map<String, String>> = _testResults.asStateFlow()

    private val _keyPresence = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val keyPresence: StateFlow<Map<String, Boolean>> = _keyPresence.asStateFlow()

    init {
        refreshKeyPresence()
    }

    fun refreshKeyPresence() {
        viewModelScope.launch(Dispatchers.IO) {
            val present = container.providers.snapshot().associate { provider ->
                provider.id to runCatching { container.providers.apiKey(provider.id).isNotBlank() }.getOrDefault(false)
            }
            _keyPresence.value = present
        }
    }

    private val _screenObservation = MutableStateFlow<Observation?>(null)
    val screenObservation: StateFlow<Observation?> = _screenObservation.asStateFlow()

    private val _screenBusy = MutableStateFlow(false)
    val screenBusy: StateFlow<Boolean> = _screenBusy.asStateFlow()

    fun refreshCapabilities() {
        _capabilities.value = SystemCapabilities.snapshot(app)
    }

    fun clearMessage() {
        _message.value = null
    }

    fun startTask(instruction: String) {
        container.agent.start(instruction)
    }

    fun pauseTask() = container.agent.pause()
    fun resumeTask() = container.agent.resume()
    fun stopTask() = container.agent.stop()
    fun approve(approved: Boolean) = container.agent.approve(approved)
    fun answer(text: String) = container.agent.answer(text)

    fun saveKey(providerId: String, key: String) {
        if (key.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.providers.saveKey(providerId, key) }
                .onSuccess {
                    _message.value = "API key saved on this device."
                    refreshKeyPresence()
                }
                .onFailure { _message.value = "Could not save the key: ${it.message}" }
        }
    }

    fun deleteKey(providerId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.providers.deleteKey(providerId) }
            _message.value = "Key removed for this provider."
            refreshKeyPresence()
        }
    }

    fun toggleProvider(provider: ProviderConfig) {
        viewModelScope.launch(Dispatchers.IO) {
            container.providers.saveProvider(provider.copy(enabled = !provider.enabled))
        }
    }

    fun toggleModel(model: ModelConfig) {
        viewModelScope.launch(Dispatchers.IO) {
            container.providers.saveModel(model.copy(enabled = !model.enabled))
        }
    }

    fun addModel(providerId: String, id: String, displayName: String) {
        val trimmedId = id.trim()
        val trimmedName = displayName.trim().ifBlank { trimmedId }
        if (trimmedId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.providers.saveModel(
                    ModelConfig(id = trimmedId, providerId = providerId, displayName = trimmedName),
                )
            }.onSuccess { _message.value = "Model added." }
                .onFailure { _message.value = "Could not add the model: ${it.message}" }
        }
    }

    fun deleteModel(model: ModelConfig) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.providers.deleteModel(model) }
            _message.value = "Model removed."
        }
    }

    fun updateProvider(provider: ProviderConfig, name: String, baseUrl: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.providers.saveProvider(
                    provider.copy(displayName = name.trim().ifBlank { provider.displayName }, baseUrl = baseUrl.trim()),
                )
            }.onSuccess { _message.value = "Provider updated." }
                .onFailure { _message.value = "Could not update the provider: ${it.message}" }
        }
    }

    fun setDefaultProvider(providerId: String?) {
        viewModelScope.launch { container.settings.setDefaultProvider(providerId) }
    }

    fun setDefaultModel(modelId: String?) {
        viewModelScope.launch { container.settings.setDefaultModel(modelId) }
    }

    fun testModel(modelId: String) {
        viewModelScope.launch {
            val model = container.providers.model(modelId) ?: return@launch
            val provider = container.providers.snapshot().firstOrNull { it.id == model.providerId } ?: return@launch
            val key = container.providers.apiKey(provider.id)
            if (key.isBlank()) {
                _testResults.value = _testResults.value + (modelId to "Add an API key first")
                return@launch
            }
            _testResults.value = _testResults.value + (modelId to "Testing…")
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val reply = container.models.complete(
                        provider,
                        model,
                        listOf(ai.dika.dai.core.ChatMessage("user", "Reply with the single word: ready")),
                        key,
                    )
                    reply.text.trim()
                }
            }
            _testResults.value = _testResults.value + (
                modelId to result.fold(
                    onSuccess = { if (it.isBlank()) "Connected, empty reply" else "Connected: ${it.take(45)}" },
                    onFailure = { "Failed: ${NativeBridge.redact(it.message ?: "unknown error").take(90)}" },
                )
                )
        }
    }

    fun addMemory(key: String, value: String, kind: MemoryKind) {
        if (key.isBlank() || value.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.memories.save(
                    MemoryRecord(
                        id = "mem-" + UUID.randomUUID(),
                        kind = kind,
                        key = key.trim(),
                        value = value.trim(),
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis(),
                    ),
                )
            }.onSuccess { _message.value = "Memory saved." }
                .onFailure { _message.value = "Could not save the memory: ${it.message}" }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { container.memories.delete(id) } }
    }

    fun clearMemories() {
        viewModelScope.launch(Dispatchers.IO) { runCatching { container.memories.clear() } }
    }

    fun saveWorkflowFromTask(task: TaskState, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.workflows.captureFromTask(task, name) }
                .onSuccess { _message.value = "Workflow saved from that task." }
                .onFailure { _message.value = "Could not save the workflow: ${it.message}" }
        }
    }

    fun deleteWorkflow(id: String) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { container.workflows.delete(id) } }
    }

    fun markWorkflowRun(id: String) {
        viewModelScope.launch(Dispatchers.IO) { runCatching { container.workflows.markRun(id) } }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) { runCatching { container.tasks.clearHistory() } }
    }

    fun translate(text: String, target: String, modelId: String?, onResult: (String) -> Unit) {
        if (text.isBlank()) return
        viewModelScope.launch {
            _working.value = "translate"
            val result = runCatching {
                val model = (modelId?.let { container.providers.model(it) })
                    ?: container.providers.modelSnapshot().firstOrNull { it.enabled }
                    ?: error("No model is enabled. Add one in Models.")
                val provider = container.providers.snapshot().firstOrNull { it.id == model.providerId }
                    ?: error("The model's provider is missing.")
                val key = container.providers.apiKey(provider.id)
                if (key.isBlank()) error("Add an API key for ${provider.displayName} first.")
                withContext(Dispatchers.IO) {
                    translation.translate(
                        provider,
                        model,
                        key,
                        TranslationRequest(text = text, targetLanguage = target),
                    )
                }
            }
            _working.value = null
            result.onSuccess(onResult)
            result.onFailure { _message.value = NativeBridge.redact(it.message ?: "Translation failed.") }
        }
    }

    fun readScreen() {
        viewModelScope.launch {
            _screenBusy.value = true
            val observation = runCatching {
                val accessibility = ai.dika.dai.agent.AccessibilityBridge.observe()
                if (accessibility.texts.isNotEmpty()) {
                    accessibility
                } else {
                    val bitmap = ScreenCaptureService.grabFrame()
                    if (bitmap == null) {
                        accessibility.copy(
                            limitations = accessibility.limitations +
                                "Turn on the accessibility service or start screen capture to read this screen.",
                        )
                    } else {
                        try {
                            withContext(Dispatchers.Default) { ocr.read(bitmap) }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }.getOrElse {
                Observation(limitations = listOf(NativeBridge.redact(it.message ?: "The screen could not be read.")))
            }
            _screenObservation.value = observation
            _screenBusy.value = false
        }
    }

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { container.settings.setTheme(mode) }
    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch { container.settings.setReducedMotion(enabled) }
    fun setOverlay(enabled: Boolean) = viewModelScope.launch { container.settings.setOverlayEnabled(enabled) }
    fun setConfirmHighRisk(enabled: Boolean) = viewModelScope.launch { container.settings.setConfirmHighRisk(enabled) }
    fun setMaxSteps(steps: Int) = viewModelScope.launch { container.settings.setMaxSteps(steps) }
    fun setAutoRead(enabled: Boolean) = viewModelScope.launch { container.settings.setAutoReadScreen(enabled) }
    fun setTranslationTarget(code: String) = viewModelScope.launch { container.settings.setTranslationTarget(code) }
    fun setTranslationSource(code: String) = viewModelScope.launch { container.settings.setTranslationSource(code) }

    fun askQuestion(text: String) = container.agent.answer(text)

    fun deviceAction(action: ai.dika.dai.core.ActionSpec, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val result = ai.dika.dai.agent.AccessibilityBridge.execute(action)
            onResult(if (result.changed) result.detail else "Not done: ${result.detail}")
        }
    }

    fun launchApp(packageName: String, onResult: (String) -> Unit) {
        val intent = app.packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            onResult("This app has no launchable screen.")
            return
        }
        runCatching {
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            app.startActivity(intent)
        }.onSuccess { onResult("Opened $packageName") }
            .onFailure { onResult("Could not open it: ${it.message}") }
    }

    override fun onCleared() {
        ocr.close()
        super.onCleared()
    }

    companion object {
        fun factory(container: AppContainer, app: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer { AppViewModel(container, app) }
        }
    }
}
