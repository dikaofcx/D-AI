package com.example.agent

import com.example.bridge.ActionRisk
import com.example.bridge.AgentCoreBridge
import com.example.bridge.AgentEvent
import com.example.bridge.BridgeEnvelope
import com.example.bridge.BridgeErrorCode
import com.example.bridge.MessageType
import com.example.bridge.PermissionSnapshot
import com.example.bridge.PlanStep
import com.example.bridge.ProtocolAgentCoreBridge
import com.example.bridge.ScreenObservation
import com.example.bridge.StepStatus
import com.example.bridge.TaskState
import com.example.bridge.TaskStatus
import com.example.bridge.ToolKind
import com.example.data.local.TaskCategory
import com.example.data.local.TaskHistoryEntity
import com.example.data.repository.DaiRepository
import com.example.providers.MultiProviderClient
import com.example.providers.ProviderRouter
import com.example.security.AppPreferencesStore
import com.example.security.SecretRedactor
import com.example.translation.TranslationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

interface AgentEnvironmentDriver {
    fun currentPermissions(userConfirmedHighImpact: Boolean): PermissionSnapshot
    suspend fun observeScreen(includeScreenshot: Boolean): ScreenObservation
    suspend fun performAccessibilityTap(target: String): Result<String>
    suspend fun performAccessibilityScroll(direction: String): Result<String>
    suspend fun performAccessibilityInput(target: String, text: String): Result<String>
    suspend fun performAccessibilityBack(): Result<String>
    suspend fun browserOpen(url: String): Result<String>
    suspend fun browserExtract(): Result<String>
    suspend fun browserClick(selectorOrText: String): Result<String>
    suspend fun browserFill(selector: String, value: String): Result<String>
}

data class AgentUiState(
    val activeTask: TaskState? = null,
    val events: List<AgentEvent> = emptyList(),
    val latestObservation: ScreenObservation? = null,
    val latestOutput: String = "",
    val pendingConfirmationStep: PlanStep? = null,
    val runtimeEngineLabel: String = "Kotlin Protocol Core",
    val activeProviderLabel: String = "No provider configured"
)

class AgentOrchestrator(
    private val repository: DaiRepository,
    private val preferencesStore: AppPreferencesStore,
    private val providerClient: MultiProviderClient,
    private val translationEngine: TranslationEngine,
    private val driver: AgentEnvironmentDriver,
    private val bridge: AgentCoreBridge = ProtocolAgentCoreBridge(),
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {
    private val providerRouter = ProviderRouter()
    private val _state = MutableStateFlow(AgentUiState(runtimeEngineLabel = bridge.runtimeKind))
    val state: StateFlow<AgentUiState> = _state.asStateFlow()

    private var activeJob: Job? = null
    @Volatile
    private var pausedFlag: Boolean = false
    @Volatile
    private var cancelledFlag: Boolean = false
    @Volatile
    private var highImpactApprovedForTask: Boolean = false
    @Volatile
    private var confirmationResolved: Boolean = false

    fun startInstruction(instruction: String) {
        val clean = instruction.trim()
        if (clean.isEmpty()) return

        activeJob?.cancel()
        pausedFlag = false
        cancelledFlag = false
        highImpactApprovedForTask = false
        confirmationResolved = false

        val taskId = "task_${UUID.randomUUID().toString().take(8)}"
        bridge.dispatchEnvelope(
            BridgeEnvelope(
                requestId = "req_${UUID.randomUUID().toString().take(8)}",
                taskId = taskId,
                messageType = MessageType.START_TASK,
                payload = clean
            )
        )

        activeJob = scope.launch {
            runAgentLoop(taskId, clean)
        }
    }

    fun pauseTask(reason: String = "Paused by user") {
        val task = _state.value.activeTask ?: return
        if (task.status in setOf(TaskStatus.PLANNING, TaskStatus.OBSERVING, TaskStatus.EXECUTING)) {
            pausedFlag = true
            updateTask(task.copy(status = TaskStatus.PAUSED, updatedAt = System.currentTimeMillis()))
            emitEvent(AgentEvent.TaskPaused(task.taskId, reason))
        }
    }

    fun resumeTask() {
        val task = _state.value.activeTask ?: return
        if (!task.cancelled && task.status == TaskStatus.PAUSED) {
            pausedFlag = false
            updateTask(task.copy(status = TaskStatus.EXECUTING, updatedAt = System.currentTimeMillis()))
            emitEvent(AgentEvent.TaskResumed(task.taskId))
        }
    }

    fun cancelTask(emergency: Boolean = false) {
        cancelledFlag = true
        pausedFlag = false
        confirmationResolved = true
        highImpactApprovedForTask = false
        activeJob?.cancel()

        val task = _state.value.activeTask ?: return
        val updated = task.copy(
            status = TaskStatus.CANCELLED,
            cancelled = true,
            updatedAt = System.currentTimeMillis()
        )
        updateTask(updated)
        _state.update { it.copy(pendingConfirmationStep = null) }
        emitEvent(AgentEvent.TaskCancelled(task.taskId, emergency))

        scope.launch {
            repository.recordHistory(
                TaskHistoryEntity(
                    id = task.taskId,
                    instruction = task.originalInstruction,
                    objective = task.currentObjective,
                    status = if (emergency) "EMERGENCY_STOPPED" else "CANCELLED",
                    providerName = _state.value.activeProviderLabel,
                    modelName = "-",
                    actionSummary = if (emergency) "Emergency stop triggered by user" else "Cancelled by user",
                    durationMs = System.currentTimeMillis() - task.createdAt
                )
            )
        }
    }

    fun confirmPendingHighImpact(approved: Boolean) {
        highImpactApprovedForTask = approved
        confirmationResolved = true
        _state.update { it.copy(pendingConfirmationStep = null) }
    }

    private suspend fun runAgentLoop(taskId: String, instruction: String) {
        val startMs = System.currentTimeMillis()
        var currentTask = TaskState(
            taskId = taskId,
            originalInstruction = instruction,
            currentObjective = instruction,
            planSteps = emptyList(),
            status = TaskStatus.PLANNING,
            createdAt = startMs,
            updatedAt = startMs
        )
        updateTask(currentTask)
        emitEvent(AgentEvent.AgentStarted(taskId, instruction))

        val prefs = preferencesStore.preferences.first()
        val observation = driver.observeScreen(includeScreenshot = prefs.sendScreenshotsToVisionModels)
        _state.update { it.copy(latestObservation = observation) }
        emitEvent(AgentEvent.ObservationReady(taskId, observation.observationId))

        val (planSteps, providerLabel, modelLabel) = generatePlan(instruction, observation, prefs.sendScreenshotsToVisionModels)
        _state.update { it.copy(activeProviderLabel = providerLabel) }
        currentTask = currentTask.copy(
            planSteps = planSteps,
            observationReference = observation.observationId,
            status = TaskStatus.EXECUTING,
            updatedAt = System.currentTimeMillis()
        )
        updateTask(currentTask)
        emitEvent(AgentEvent.PlanUpdated(taskId, planSteps.size, 0))

        var latestSynthesis = ""
        val mutableSteps = planSteps.toMutableList()

        for (index in mutableSteps.indices) {
            waitIfPaused(currentTask)
            if (cancelledFlag) return

            var step = mutableSteps[index]
            currentTask = currentTask.copy(
                currentStepIndex = index,
                status = TaskStatus.EXECUTING,
                updatedAt = System.currentTimeMillis()
            )
            updateTask(currentTask)

            val perms = driver.currentPermissions(highImpactApprovedForTask)
            val effectiveStep = if (prefs.confirmHighImpactActions) step else step.copy(risk = ActionRisk.LOW)
            var validation = bridge.validateStep(effectiveStep, perms)

            if (!validation.allowed && validation.errorCode == BridgeErrorCode.HIGH_IMPACT_CONFIRMATION_REQUIRED) {
                mutableSteps[index] = step.copy(status = StepStatus.AWAITING_CONFIRMATION)
                currentTask = currentTask.copy(
                    planSteps = mutableSteps.toList(),
                    status = TaskStatus.AWAITING_CONFIRMATION,
                    updatedAt = System.currentTimeMillis()
                )
                updateTask(currentTask)
                _state.update { it.copy(pendingConfirmationStep = step) }

                confirmationResolved = false
                while (!confirmationResolved && !cancelledFlag) {
                    delay(120)
                }
                if (cancelledFlag) return

                if (!highImpactApprovedForTask) {
                    mutableSteps[index] = step.copy(status = StepStatus.FAILED, evidence = "Declined by user confirmation gate")
                    val failedTask = currentTask.copy(
                        planSteps = mutableSteps.toList(),
                        status = TaskStatus.CANCELLED,
                        cancelled = true,
                        updatedAt = System.currentTimeMillis()
                    )
                    updateTask(failedTask)
                    emitEvent(AgentEvent.ActionFailed(taskId, step.stepId, "High-impact action declined by user", recoverable = false))
                    repository.recordHistory(
                        TaskHistoryEntity(
                            id = taskId,
                            instruction = instruction,
                            objective = currentTask.currentObjective,
                            status = "DECLINED_AT_GATE",
                            providerName = providerLabel,
                            modelName = modelLabel,
                            actionSummary = "User declined high-impact step: ${step.title}",
                            durationMs = System.currentTimeMillis() - startMs
                        )
                    )
                    return
                }
                validation = bridge.validateStep(effectiveStep, driver.currentPermissions(true))
            }

            if (!validation.allowed) {
                val errCode = validation.errorCode ?: BridgeErrorCode.ACTION_BLOCKED
                mutableSteps[index] = step.copy(status = StepStatus.FAILED, evidence = validation.reason)
                currentTask = currentTask.copy(
                    planSteps = mutableSteps.toList(),
                    status = if (errCode == BridgeErrorCode.PERMISSION_MISSING) TaskStatus.PAUSED else TaskStatus.FAILED,
                    updatedAt = System.currentTimeMillis()
                )
                updateTask(currentTask)
                emitEvent(AgentEvent.AgentError(taskId, errCode, validation.reason))
                repository.recordHistory(
                    TaskHistoryEntity(
                        id = taskId,
                        instruction = instruction,
                        objective = currentTask.currentObjective,
                        status = "BLOCKED",
                        providerName = providerLabel,
                        modelName = modelLabel,
                        actionSummary = validation.reason,
                        errorCode = errCode.name,
                        durationMs = System.currentTimeMillis() - startMs
                    )
                )
                return
            }

            mutableSteps[index] = step.copy(status = StepStatus.RUNNING)
            currentTask = currentTask.copy(planSteps = mutableSteps.toList(), updatedAt = System.currentTimeMillis())
            updateTask(currentTask)
            emitEvent(AgentEvent.ActionStarted(taskId, step.stepId, step.tool.label))

            val execResult = executeSingleStep(step, instruction, observation, prefs.sendScreenshotsToVisionModels)
            if (execResult.isSuccess) {
                val evidence = execResult.getOrDefault("Verified")
                if (step.tool == ToolKind.SUMMARIZE_CONTEXT || step.tool == ToolKind.TRANSLATE_SCREEN || step.tool == ToolKind.BROWSER_EXTRACT) {
                    latestSynthesis = evidence
                }
                mutableSteps[index] = step.copy(status = StepStatus.VERIFIED, evidence = evidence)
                currentTask = currentTask.copy(planSteps = mutableSteps.toList(), updatedAt = System.currentTimeMillis())
                updateTask(currentTask)
                emitEvent(AgentEvent.ActionFinished(taskId, step.stepId, evidence))
            } else {
                val reason = execResult.exceptionOrNull()?.message ?: "Step execution failed"
                mutableSteps[index] = step.copy(status = StepStatus.FAILED, evidence = reason)
                currentTask = currentTask.copy(
                    planSteps = mutableSteps.toList(),
                    status = TaskStatus.FAILED,
                    updatedAt = System.currentTimeMillis()
                )
                updateTask(currentTask)
                emitEvent(AgentEvent.ActionFailed(taskId, step.stepId, reason, recoverable = true))
                repository.recordHistory(
                    TaskHistoryEntity(
                        id = taskId,
                        instruction = instruction,
                        objective = currentTask.currentObjective,
                        status = "FAILED",
                        providerName = providerLabel,
                        modelName = modelLabel,
                        actionSummary = reason,
                        errorCode = "STEP_FAILED",
                        durationMs = System.currentTimeMillis() - startMs
                    )
                )
                return
            }
        }

        val finalSummary = latestSynthesis.ifBlank {
            "Completed ${mutableSteps.size} verified steps for \"$instruction\"."
        }
        val completedTask = currentTask.copy(
            status = TaskStatus.COMPLETED,
            updatedAt = System.currentTimeMillis()
        )
        updateTask(completedTask)
        _state.update { it.copy(latestOutput = finalSummary) }
        emitEvent(AgentEvent.TaskCompleted(taskId, finalSummary))

        repository.recordHistory(
            TaskHistoryEntity(
                id = taskId,
                instruction = instruction,
                objective = completedTask.currentObjective,
                status = "COMPLETED",
                providerName = providerLabel,
                modelName = modelLabel,
                actionSummary = finalSummary.take(280),
                durationMs = System.currentTimeMillis() - startMs
            )
        )
    }

    private suspend fun waitIfPaused(task: TaskState) {
        while (pausedFlag && !cancelledFlag) {
            delay(150)
        }
    }

    private suspend fun generatePlan(
        instruction: String,
        observation: ScreenObservation,
        sendScreenshot: Boolean
    ): Triple<List<PlanStep>, String, String> {
        val providers = repository.getAllProvidersOnce()
        val models = repository.getAllModelsOnce()
        val route = providerRouter.selectRoute(
            category = if (sendScreenshot) TaskCategory.VISION_ANALYSIS else TaskCategory.COMPLEX_PLANNING,
            providers = providers,
            models = models,
            hasApiKey = { repository.getDecryptedApiKey(it.secretRef).isNotBlank() },
            requireVision = sendScreenshot && observation.screenshotBase64 != null
        )

        if (route == null) {
            return Triple(bridge.buildInitialPlan(instruction), "Local Heuristic Planner", "Offline Rules")
        }

        val (provider, model) = route
        val apiKey = repository.getDecryptedApiKey(provider.secretRef)
        val systemPrompt = """
            You are D.A.I (Dika Artificial Intelligence) task planner.
            Produce a concise JSON array of 2 to 4 steps. Each item MUST have:
            "title", "tool" (one of OBSERVE_SCREEN, ACCESSIBILITY_TAP, ACCESSIBILITY_SCROLL, ACCESSIBILITY_INPUT, ACCESSIBILITY_BACK, BROWSER_OPEN, BROWSER_EXTRACT, TRANSLATE_SCREEN, SUMMARIZE_CONTEXT), "target", "expectedOutcome", "risk" (LOW, MEDIUM, HIGH_IMPACT).
            Never bypass logins, CAPTCHAs, or payments. Return ONLY JSON array.
        """.trimIndent()
        val userPrompt = "Instruction: $instruction\n\n${observation.toCompactPromptContext(sendScreenshot)}"

        val completion = providerClient.complete(
            provider = provider,
            apiKey = apiKey,
            modelName = model.modelName,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            imageBase64 = if (sendScreenshot && model.supportsVision) observation.screenshotBase64 else null
        )

        if (!completion.success) {
            return Triple(bridge.buildInitialPlan(instruction), "${provider.displayName} (fallback plan)", model.displayName)
        }

        val parsed = parsePlanStepsJson(completion.text)
        return if (parsed.isNotEmpty()) {
            Triple(parsed, provider.displayName, model.displayName)
        } else {
            Triple(bridge.buildInitialPlan(instruction), provider.displayName, model.displayName)
        }
    }

    private fun parsePlanStepsJson(raw: String): List<PlanStep> {
        return runCatching {
            val start = raw.indexOf('[')
            val end = raw.lastIndexOf(']')
            if (start < 0 || end <= start) return emptyList()
            val arr = JSONArray(raw.substring(start, end + 1))
            val list = mutableListOf<PlanStep>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val toolStr = obj.optString("tool", "SUMMARIZE_CONTEXT")
                val tool = runCatching { ToolKind.valueOf(toolStr) }.getOrDefault(ToolKind.SUMMARIZE_CONTEXT)
                val riskStr = obj.optString("risk", "LOW")
                val risk = runCatching { ActionRisk.valueOf(riskStr) }.getOrDefault(ActionRisk.LOW)
                list += PlanStep(
                    stepId = "step_${i + 1}",
                    title = obj.optString("title", "Execute step ${i + 1}"),
                    tool = tool,
                    target = obj.optString("target", "observation").ifBlank { "observation" },
                    expectedOutcome = obj.optString("expectedOutcome", "Step verified"),
                    risk = risk
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private suspend fun executeSingleStep(
        step: PlanStep,
        instruction: String,
        initialObs: ScreenObservation,
        sendScreenshot: Boolean
    ): Result<String> {
        return when (step.tool) {
            ToolKind.OBSERVE_SCREEN -> {
                val obs = driver.observeScreen(sendScreenshot)
                _state.update { it.copy(latestObservation = obs) }
                Result.success("Observed ${obs.visibleItems.size} UI nodes (${obs.sourceTypes.joinToString(", ")})")
            }
            ToolKind.ACCESSIBILITY_TAP -> driver.performAccessibilityTap(step.target)
            ToolKind.ACCESSIBILITY_SCROLL -> driver.performAccessibilityScroll(step.target)
            ToolKind.ACCESSIBILITY_INPUT -> {
                val value = runCatching { JSONObject(step.parametersJson).optString("text", "") }.getOrDefault("")
                driver.performAccessibilityInput(step.target, value)
            }
            ToolKind.ACCESSIBILITY_BACK -> driver.performAccessibilityBack()
            ToolKind.BROWSER_OPEN -> driver.browserOpen(step.target)
            ToolKind.BROWSER_EXTRACT -> driver.browserExtract()
            ToolKind.BROWSER_CLICK -> driver.browserClick(step.target)
            ToolKind.BROWSER_FILL -> {
                val value = runCatching { JSONObject(step.parametersJson).optString("value", "") }.getOrDefault("")
                driver.browserFill(step.target, value)
            }
            ToolKind.TRANSLATE_SCREEN -> {
                val prefs = preferencesStore.preferences.first()
                val segments = initialObs.visibleItems.mapNotNull {
                    it.text.ifBlank { it.contentDescription }.takeIf { t -> t.isNotBlank() && !it.isPassword }
                }.ifEmpty { listOf(instruction) }
                translationEngine.translateSegments(
                    rawSegments = segments,
                    sourceLangPreference = prefs.translationSourceLang,
                    targetLang = prefs.translationTargetLang
                ).map { translated ->
                    translated.joinToString("\n") { "${it.originalText} → ${it.translatedText}" }
                }
            }
            ToolKind.SUMMARIZE_CONTEXT -> {
                val freshObs = driver.observeScreen(sendScreenshot)
                val providers = repository.getAllProvidersOnce()
                val models = repository.getAllModelsOnce()
                val route = providerRouter.selectRoute(
                    category = TaskCategory.GENERAL_REASONING,
                    providers = providers,
                    models = models,
                    hasApiKey = { repository.getDecryptedApiKey(it.secretRef).isNotBlank() }
                )
                if (route == null) {
                    Result.success(
                        "Local observation grounded (${freshObs.visibleItems.size} elements, ${freshObs.ocrFullText.length} OCR chars). " +
                            "Configure a provider API key in Providers to enable cloud LLM reasoning."
                    )
                } else {
                    val (provider, model) = route
                    val apiKey = repository.getDecryptedApiKey(provider.secretRef)
                    val completion = providerClient.complete(
                        provider = provider,
                        apiKey = apiKey,
                        modelName = model.modelName,
                        systemPrompt = "You are D.A.I. Answer concisely and truthfully based strictly on the provided screen/browser observation. Never invent actions you did not observe.",
                        userPrompt = "Task: $instruction\n\n${freshObs.toCompactPromptContext(sendScreenshot)}",
                        imageBase64 = if (sendScreenshot && model.supportsVision) freshObs.screenshotBase64 else null
                    )
                    if (completion.success) {
                        Result.success(completion.text)
                    } else {
                        Result.failure(IllegalStateException(completion.errorMessage))
                    }
                }
            }
            ToolKind.SAVE_MEMORY -> {
                repository.addMemory("TASK_SUMMARY", instruction.take(60), step.target)
                Result.success("Saved verified summary to Memory")
            }
            ToolKind.COMPLETE_TASK -> Result.success("Task marked complete")
        }
    }

    private fun updateTask(task: TaskState) {
        _state.update { it.copy(activeTask = task) }
    }

    private fun emitEvent(event: AgentEvent) {
        _state.update { current ->
            current.copy(events = (current.events + event).takeLast(60))
        }
        scope.launch {
            val detail = when (event) {
                is AgentEvent.AgentStarted -> event.objective
                is AgentEvent.ObservationReady -> "Observation ${event.observationId}"
                is AgentEvent.PlanUpdated -> "${event.stepCount} steps planned"
                is AgentEvent.ActionStarted -> "${event.stepId}: ${event.tool}"
                is AgentEvent.ActionFinished -> "${event.stepId}: ${event.evidence.take(120)}"
                is AgentEvent.ActionFailed -> "${event.stepId}: ${event.reason}"
                is AgentEvent.TaskPaused -> event.reason
                is AgentEvent.TaskResumed -> "Task resumed"
                is AgentEvent.TaskCancelled -> if (event.emergency) "Emergency stop" else "Cancelled"
                is AgentEvent.TaskCompleted -> event.summary.take(160)
                is AgentEvent.AgentError -> "${event.code}: ${event.message}"
            }
            repository.logEvent(event.taskId, event::class.simpleName ?: "Event", SecretRedactor.redact(detail))
        }
    }
}
