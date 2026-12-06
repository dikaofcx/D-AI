package ai.dika.dai.agent

import android.content.Context
import ai.dika.dai.core.ActionKind
import ai.dika.dai.core.ActionResultInput
import ai.dika.dai.core.ActionSpec
import ai.dika.dai.core.AgentEvent
import ai.dika.dai.core.ChatMessage
import ai.dika.dai.core.DaiJson
import ai.dika.dai.core.ModelConfig
import ai.dika.dai.core.ModelDecision
import ai.dika.dai.core.NativeBridge
import ai.dika.dai.core.Observation
import ai.dika.dai.core.ProviderConfig
import ai.dika.dai.core.StepOutcome
import ai.dika.dai.core.TaskState
import ai.dika.dai.core.TaskStatus
import ai.dika.dai.core.TranslationRequest
import ai.dika.dai.core.Verification
import ai.dika.dai.core.label
import ai.dika.dai.core.isActive
import ai.dika.dai.data.MemoryRepository
import ai.dika.dai.data.ProviderRepository
import ai.dika.dai.data.TaskRepository
import ai.dika.dai.data.WorkflowRepository
import ai.dika.dai.data.prefs.SettingsStore
import ai.dika.dai.network.ModelException
import ai.dika.dai.network.ModelService
import ai.dika.dai.network.TranslationService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs the observe → plan → validate → confirm → act → verify loop.
 *
 * The Rust core owns every state transition; this class only gathers evidence,
 * performs platform calls and reports what actually happened. It never marks a
 * task complete on its own.
 */
class AgentController(
    private val context: Context,
    private val settings: SettingsStore,
    private val providers: ProviderRepository,
    private val tasks: TaskRepository,
    private val memories: MemoryRepository,
    private val workflows: WorkflowRepository,
    private val models: ModelService,
) {
    val translation = TranslationService(models)

    private val overlay = OverlayController(context)
    private val ocr = OcrReader()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    data class UiState(
        val task: TaskState? = null,
        val events: List<AgentEvent> = emptyList(),
        val running: Boolean = false,
        val paused: Boolean = false,
        val question: String? = null,
        val error: String? = null,
        val notice: String? = null,
        val needsSetup: Boolean = false,
        val verification: Verification? = null,
    )

    private data class Selection(
        val provider: ProviderConfig,
        val model: ModelConfig,
        val key: String,
    )

    private class SetupNeeded(message: String) : Exception(message)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    @Volatile
    private var task: TaskState? = null

    private var job: Job? = null
    private var confirmGate: CompletableDeferred<Boolean>? = null
    private var answerGate: CompletableDeferred<String>? = null

    @Volatile
    private var paused = false

    @Volatile
    private var stopping = false

    private val recentEvents = ArrayDeque<AgentEvent>()

    init {
        overlay.onPauseToggle = { togglePause() }
        overlay.onStop = { stop() }
    }

    val busy: Boolean get() = job?.isActive == true

    fun start(instruction: String) {
        val trimmed = instruction.trim()
        if (trimmed.isEmpty() || busy) return
        stopping = false
        paused = false
        recentEvents.clear()
        confirmGate = null
        answerGate = null
        _state.value = UiState(running = true)
        job = scope.launch { runTask(trimmed) }
    }

    fun pause() {
        if (!busy || paused) return
        paused = true
        _state.value = _state.value.copy(paused = true)
        overlay.update(statusLine(), paused = true)
        scope.launch {
            val current = task ?: return@launch
            runCatching { NativeBridge.taskCommand(current, "pause", now()) }
                .onSuccess { applyAndSave(it) }
        }
    }

    fun resume() {
        if (!busy || !paused) return
        paused = false
        _state.value = _state.value.copy(paused = false)
        overlay.update(statusLine(), paused = false)
        scope.launch {
            val current = task ?: return@launch
            runCatching { NativeBridge.taskCommand(current, "resume", now()) }
                .onSuccess { applyAndSave(it) }
        }
    }

    fun togglePause() = if (paused) resume() else pause()

    fun stop() {
        stopping = true
        paused = false
        confirmGate?.complete(false)
        answerGate?.complete("")
        overlay.hide()
        job?.cancel()
        AgentForegroundService.stop(context)
    }

    fun approve(approved: Boolean) {
        confirmGate?.complete(approved)
    }

    fun answer(text: String) {
        answerGate?.complete(text.trim())
    }

    fun clearMessages() {
        _state.value = _state.value.copy(error = null, notice = null, needsSetup = false)
    }

    private fun now(): Long = System.currentTimeMillis()

    private fun statusLine(): String {
        val current = task ?: return "D.A.I"
        val objective = current.objective.ifBlank { current.instruction }
        return "${current.status.label()} · ${objective.take(70)}"
    }

    private fun apply(current: TaskState) {
        task = current
        _state.value = _state.value.copy(task = current)
    }

    private suspend fun applyAndSave(current: TaskState): TaskState {
        apply(current)
        runCatching { tasks.save(current) }
        return current
    }

    private suspend fun runTask(instruction: String) {
        var current: TaskState? = null
        try {
            val created = NativeBridge.createTask("task-" + now(), instruction, now())
            current = applyAndSave(created)
            tasks.appendMessage(created.taskId, "user", instruction)
            record("task_started", "Task accepted: ${instruction.take(160)}")
            AgentForegroundService.start(context, statusLine())
            if (settings.current().overlayEnabled) overlay.show(statusLine())

            val selection = resolveSelection()
            val maxSteps = settings.current().maxSteps.coerceIn(3, 60)
            var actions = 0

            while (true) {
                val working = task ?: break
                if (!working.status.isActive() || stopping) break
                gatePause()
                if (actions >= maxSteps) {
                    current = failWith(
                        working,
                        "I stopped after $maxSteps actions without reaching the goal. Nothing is confirmed done; try a smaller task.",
                    )
                    break
                }
                val observation = observeScreen()
                val prompt = NativeBridge.buildPlanningPrompt(
                    working,
                    observation,
                    recentEvents.takeLast(8),
                    SystemCapabilities.snapshot(context),
                    memories.hintsFor(instruction),
                )
                val decision = requestDecision(prompt, selection)
                record("plan", decision.summary ?: decision.action.type.label(), decision.action)
                current = performStep(working, decision, observation, selection)
                actions++
                overlay.update(statusLine(), paused)
                AgentForegroundService.update(context, statusLine())
            }
            settle(current)
        } catch (cancel: CancellationException) {
            withContext(NonCancellable) { finishCancelled() }
        } catch (setup: SetupNeeded) {
            _state.value = _state.value.copy(running = false, needsSetup = true, error = setup.message)
            AgentForegroundService.stop(context)
        } catch (error: Exception) {
            val message = NativeBridge.redact(error.message ?: "The run stopped unexpectedly.")
            val failed = task?.let { runCatching { failWith(it, message) }.getOrNull() }
            _state.value = _state.value.copy(running = false, error = message)
            if (failed == null) {
                _state.value = _state.value.copy(running = false)
            }
            AgentForegroundService.stop(context)
        } finally {
            overlay.hide()
            job = null
        }
    }

    private suspend fun settle(current: TaskState?) {
        val final = current ?: task
        val status = final?.status
        val message = when (status) {
            TaskStatus.Completed -> final?.resultSummary?.ifBlank { null } ?: "Task completed and verified."
            TaskStatus.Cancelled -> "Run cancelled. Nothing further was done."
            TaskStatus.Failed -> final?.lastError?.ifBlank { null } ?: "The task failed before it was verified."
            else -> "The run stopped before finishing. Nothing is confirmed done."
        }
        _state.value = _state.value.copy(
            running = false,
            paused = false,
            question = null,
            notice = message,
        )
        if (final != null) runCatching { tasks.save(final) }
        AgentForegroundService.stop(context)
    }

    private suspend fun finishCancelled() {
        val current = task
        if (current != null && current.status.isActive()) {
            val cancelled = runCatching { NativeBridge.taskCommand(current, "cancel", now()) }.getOrNull()
            if (cancelled != null) {
                apply(cancelled)
                runCatching { tasks.save(cancelled) }
            }
        }
        _state.value = _state.value.copy(
            running = false,
            paused = false,
            question = null,
            notice = if (_state.value.notice == null) "Run cancelled. Nothing further was done." else _state.value.notice,
        )
        if (job?.isActive != true) AgentForegroundService.stop(context)
    }

    private suspend fun gatePause() {
        while (paused && !stopping) delay(150)
    }

    private suspend fun record(type: String, detail: String, action: ActionSpec? = null) {
        val current = task ?: return
        val event = AgentEvent(
            eventType = type,
            taskId = current.taskId,
            timestamp = now(),
            detail = detail,
            data = action?.let { DaiJson.encodeToJsonElement(ActionSpec.serializer(), it) },
        )
        recentEvents.addLast(event)
        while (recentEvents.size > 40) recentEvents.removeFirst()
        _state.value = _state.value.copy(events = _state.value.events + event)
        runCatching { tasks.appendEvent(event) }
    }

    private suspend fun resolveSelection(): Selection {
        val appSettings = settings.current()
        val candidates = providers.modelSnapshot()
        val providerSnapshot = providers.snapshot()
        val selectable = candidates.filter { model ->
            model.enabled && providerSnapshot.any { it.id == model.providerId && it.enabled }
        }
        val preferred = appSettings.defaultModelId?.let { id -> selectable.firstOrNull { it.id == id } }
        val chosen = preferred
            ?: selectable.firstOrNull()
            ?: throw SetupNeeded("No model is enabled. Open Providers, add an API key and enable a model.")
        val provider = providerSnapshot.firstOrNull { it.id == chosen.providerId }
            ?: throw SetupNeeded("The selected model's provider no longer exists. Pick another model.")
        val key = providers.apiKey(provider.id).orEmpty()
        if (key.isBlank()) {
            throw SetupNeeded("No API key saved for ${provider.displayName}. Add one in Providers, then try again.")
        }
        return Selection(provider, chosen, key)
    }

    private suspend fun observeScreen(): Observation {
        val accessibility = AccessibilityBridge.observe()
        if (accessibility.texts.isNotEmpty()) return accessibility
        if (!settings.current().autoReadScreen || !ScreenCaptureService.isActive) {
            return accessibility.copy(
                limitations = accessibility.limitations +
                    "No readable screen content. Enable accessibility or screen capture on the Screen Vision page.",
            )
        }
        val bitmap = ScreenCaptureService.grabFrame()
            ?: return accessibility.copy(limitations = accessibility.limitations + "The screen could not be captured.")
        return try {
            ocr.read(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun failWith(current: TaskState, message: String): TaskState {
        val decision = ModelDecision(
            action = ActionSpec(type = ActionKind.Fail, reason = message),
            summary = "Stop and report the failure honestly",
        )
        val outcome = NativeBridge.applyStepResult(
            current,
            decision,
            ActionResultInput("failed", message),
            Observation(),
            now(),
        )
        publishOutcome(outcome)
        applyAndSave(outcome.task)
        record("run_failed", message)
        return outcome.task
    }

    private suspend fun performStep(
        working: TaskState,
        decision: ModelDecision,
        observation: Observation,
        selection: Selection,
    ): TaskState {
        val action = decision.action
        var current = working

        if (action.type == ActionKind.AskUser) {
            val question = action.reason?.ifBlank { null }
                ?: action.text?.ifBlank { null }
                ?: "The agent needs more information before it continues."
            _state.value = _state.value.copy(question = question, notice = null)
            AgentForegroundService.update(context, "Waiting for your answer")
            overlay.update("Waiting for your answer")
            val answer = awaitAnswer()
            _state.value = _state.value.copy(question = null)
            if (answer.isBlank()) {
                val cancelled = runCatching { NativeBridge.taskCommand(current, "cancel", now()) }.getOrNull()
                if (cancelled != null) {
                    applyAndSave(cancelled)
                    record("answered", "No answer was given, so the run was cancelled.")
                    return cancelled
                }
                return current
            }
            runCatching { tasks.appendMessage(current.taskId, "user", answer) }
            val after = observeScreen()
            val outcome = NativeBridge.applyStepResult(
                current,
                decision,
                ActionResultInput("success", "The user answered: $answer", changed = true),
                after,
                now(),
            )
            publishOutcome(outcome)
            val resumed = runCatching { NativeBridge.taskCommand(outcome.task, "resume", now()) }.getOrNull()
            return applyAndSave(resumed ?: outcome.task)
        }

        val capabilities = SystemCapabilities.snapshot(context)
        val validation = NativeBridge.validateAction(action, capabilities)
        if (!validation.allowed) {
            record("action_blocked", validation.reason, action)
            val outcome = NativeBridge.applyStepResult(
                current,
                decision,
                ActionResultInput("failed", validation.reason),
                observation,
                now(),
            )
            publishOutcome(outcome)
            return applyAndSave(outcome.task)
        }

        val gateEnabled = settings.current().requireConfirmationForHighRisk
        if (validation.requiresConfirmation && gateEnabled) {
            current = applyAndSave(NativeBridge.requestConfirmation(current, action, now()))
            record("confirmation_requested", "Waiting for approval: ${describe(action)}", action)
            AgentForegroundService.update(context, "Waiting for your approval")
            overlay.update("Waiting for approval")
            val approved = awaitConfirmation()
            if (!approved) {
                val rejected = runCatching { NativeBridge.taskCommand(current, "reject", now()) }.getOrNull()
                _state.value = _state.value.copy(notice = "You did not approve that action, so the run stopped.")
                if (rejected != null) {
                    applyAndSave(rejected)
                    record("confirmation_rejected", "Action rejected: ${describe(action)}", action)
                    return rejected
                }
                return current
            }
            current = applyAndSave(NativeBridge.taskCommand(current, "confirm", now()))
            record("confirmation_approved", "Approved: ${describe(action)}", action)
        } else if (validation.requiresConfirmation) {
            record("confirmation_skipped", "Allowed by your settings: ${describe(action)}", action)
        }

        val result = execute(action, selection)
        val after = observeScreen()
        val outcome = NativeBridge.applyStepResult(current, decision, result, after, now())
        publishOutcome(outcome)
        return applyAndSave(outcome.task)
    }

    private suspend fun requestDecision(prompt: ai.dika.dai.core.PlanningPrompt, selection: Selection): ModelDecision {
        val base = listOf(
            ChatMessage("system", prompt.system),
            ChatMessage("user", prompt.user + "\n\n" + prompt.outputFormat),
        )
        var lastError: String? = null
        for (attempt in 0 until 2) {
            val messages = if (attempt == 0) base else base + ChatMessage(
                "user",
                "Your previous reply could not be read as an action. Reply with exactly one JSON object " +
                    "using the schema above and nothing else.",
            )
            val text = try {
                models.complete(selection.provider, selection.model, messages, selection.key).text
            } catch (modelError: ModelException) {
                if (attempt == 1) throw modelError
                delay(900)
                continue
            }
            try {
                return NativeBridge.parseDecision(text)
            } catch (parseError: Exception) {
                lastError = parseError.message
            }
        }
        throw SetupNeeded(
            "The model did not return a usable action" +
                (lastError?.let { ": ${NativeBridge.redact(it).take(160)}" } ?: ".") +
                " Try a different model or rephrase the task.",
        )
    }

    private suspend fun execute(action: ActionSpec, selection: Selection): ActionResultInput = when (action.type) {
        ActionKind.Finish, ActionKind.Fail ->
            ActionResultInput("success", "No device action was needed for this step.", changed = false)

        ActionKind.Observe -> ActionResultInput("success", "Screen observed.", changed = false)

        ActionKind.Translate -> {
            val text = action.text?.ifBlank { null } ?: action.target?.ifBlank { null }
            if (text == null) {
                ActionResultInput("failed", "There was no text to translate.")
            } else {
                val target = action.language?.ifBlank { null } ?: settings.current().translationTarget
                runCatching {
                    translation.translate(
                        selection.provider,
                        selection.model,
                        selection.key,
                        TranslationRequest(text = text, targetLanguage = target),
                    )
                }.fold(
                    onSuccess = { ActionResultInput("success", it, changed = true) },
                    onFailure = { ActionResultInput("failed", NativeBridge.redact(it.message ?: "Translation failed.")) },
                )
            }
        }

        else -> AccessibilityBridge.execute(action)
    }

    private suspend fun publishOutcome(outcome: StepOutcome) {
        apply(outcome.task)
        runCatching { tasks.save(outcome.task) }
        _state.value = _state.value.copy(verification = outcome.verification)
        outcome.events.forEach { event ->
            recentEvents.addLast(event)
            while (recentEvents.size > 40) recentEvents.removeFirst()
            runCatching { tasks.appendEvent(event) }
        }
        _state.value = _state.value.copy(
            events = (_state.value.events + outcome.events).takeLast(200),
        )
    }

    private suspend fun awaitConfirmation(): Boolean {
        val gate = CompletableDeferred<Boolean>()
        confirmGate = gate
        return try {
            withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { gate.await() } ?: false
        } finally {
            confirmGate = null
        }
    }

    private suspend fun awaitAnswer(): String {
        val gate = CompletableDeferred<String>()
        answerGate = gate
        return try {
            withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { gate.await() } ?: ""
        } finally {
            answerGate = null
        }
    }

    private fun describe(action: ActionSpec): String {
        val label = action.type.label()
        val target = action.text ?: action.target ?: action.url ?: action.packageName
        return if (target.isNullOrBlank()) label else "$label · ${target.take(60)}"
    }

    private companion object {
        const val CONFIRM_TIMEOUT_MS = 5 * 60_000L
    }
}
