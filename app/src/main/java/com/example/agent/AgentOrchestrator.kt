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
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskCategory
import com.example.data.local.TaskHistoryEntity
import com.example.data.local.WorkflowEntity
import com.example.data.repository.DaiRepository
import com.example.providers.MultiProviderClient
import com.example.providers.ProviderRouter
import com.example.security.AppPreferencesStore
import com.example.security.SecretRedactor
import com.example.translation.TranslationEngine
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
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
import java.util.UUID

interface AgentEnvironmentDriver {
    fun currentPermissions(userConfirmedHighImpact: Boolean): PermissionSnapshot
    suspend fun observeScreen(includeScreenshot: Boolean): ScreenObservation
    suspend fun performAccessibilityTap(target: String): Result<String>
    suspend fun findAndTapTarget(target: String): Result<String> = performAccessibilityTap(target)
    suspend fun performAccessibilityDoubleTap(target: String): Result<String> = Result.failure(IllegalStateException("Double-tap unavailable"))
    suspend fun performAccessibilityLongPress(target: String): Result<String> = Result.failure(IllegalStateException("Long-press unavailable"))
    suspend fun performAccessibilityDrag(spec: String): Result<String> = Result.failure(IllegalStateException("Drag unavailable"))
    suspend fun performAccessibilityScroll(direction: String): Result<String>
    suspend fun performAccessibilitySwipe(spec: String): Result<String> = Result.failure(IllegalStateException("Swipe unavailable"))
    suspend fun performAccessibilityInput(target: String, text: String): Result<String>
    suspend fun performAccessibilityPressEnter(): Result<String> = Result.failure(IllegalStateException("IME Enter unavailable"))
    suspend fun performAccessibilityClearText(target: String): Result<String> = Result.failure(IllegalStateException("Clear text unavailable"))
    suspend fun performAccessibilityBack(): Result<String>
    suspend fun performAccessibilityHome(): Result<String> = Result.failure(IllegalStateException("Home navigation unavailable"))
    suspend fun performAccessibilityRecents(): Result<String> = Result.failure(IllegalStateException("Recents navigation unavailable"))
    suspend fun openNotificationsOrQuickSettings(mode: String): Result<String> = Result.failure(IllegalStateException("Notifications panel unavailable"))
    suspend fun performClipboardAction(action: String, text: String): Result<String> = Result.failure(IllegalStateException("Clipboard unavailable"))
    suspend fun controlDeviceVolumeOrMedia(command: String): Result<String> = Result.failure(IllegalStateException("Media/volume control unavailable"))
    suspend fun openSystemSettings(section: String): Result<String> = Result.failure(IllegalStateException("System settings unavailable"))
    suspend fun launchInstalledApp(appQuery: String): Result<String> = Result.failure(IllegalStateException("App launcher unavailable"))
    suspend fun listInstalledApps(filter: String): Result<String> = Result.failure(IllegalStateException("App inventory unavailable"))
    suspend fun openAppInfo(appQuery: String): Result<String> = Result.failure(IllegalStateException("App info unavailable"))
    suspend fun getDeviceStatus(): Result<String> = Result.failure(IllegalStateException("Device telemetry unavailable"))
    suspend fun setTimerOrAlarm(target: String, spec: String): Result<String> = Result.failure(IllegalStateException("Clock timer/alarm unavailable"))
    suspend fun createCalendarEvent(title: String, description: String): Result<String> = Result.failure(IllegalStateException("Calendar composer unavailable"))
    suspend fun openDeepLink(uriString: String): Result<String> = Result.failure(IllegalStateException("Deep link handler unavailable"))
    suspend fun playMediaSearch(query: String): Result<String> = Result.failure(IllegalStateException("Media search unavailable"))
    suspend fun performSystemGlobalAction(mode: String): Result<String> = Result.failure(IllegalStateException("System global action unavailable"))
    suspend fun shareContent(text: String): Result<String> = Result.failure(IllegalStateException("System share unavailable"))
    suspend fun openDialer(number: String): Result<String> = Result.failure(IllegalStateException("Dialer unavailable"))
    suspend fun browserOpen(url: String): Result<String>
    suspend fun browserExtract(): Result<String>
    suspend fun browserClick(selectorOrText: String): Result<String>
    suspend fun browserFill(selector: String, value: String): Result<String>
    suspend fun browserScroll(): Result<String> = Result.success("Scrolled web page")
    suspend fun browserNavigateControl(action: String): Result<String> = Result.failure(IllegalStateException("Browser control unavailable"))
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

data class ReplanDecision(
    val done: Boolean,
    val finalAnswer: String = "",
    val nextSteps: List<PlanStep> = emptyList()
)

object AgentDecisionParser {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )
    private val listAdapter = moshi.adapter<List<Map<String, Any?>>>(
        Types.newParameterizedType(
            List::class.java,
            Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        )
    )

    fun parsePlanStepsJson(raw: String, stepIdPrefix: String = "step"): List<PlanStep> {
        return runCatching {
            val start = raw.indexOf('[')
            val end = raw.lastIndexOf(']')
            if (start < 0 || end <= start) return emptyList()
            val items = listAdapter.fromJson(raw.substring(start, end + 1)).orEmpty()
            items.mapIndexedNotNull { index, obj ->
                mapToPlanStep(obj, "${stepIdPrefix}_${index + 1}")
            }
        }.getOrDefault(emptyList())
    }

    fun parseReplanDecision(raw: String, stepIdPrefix: String = "replan"): ReplanDecision? {
        val objStart = raw.indexOf('{')
        val objEnd = raw.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            val parsedObj = runCatching { mapAdapter.fromJson(raw.substring(objStart, objEnd + 1)) }.getOrNull()
            if (parsedObj != null && (parsedObj.containsKey("done") || parsedObj.containsKey("steps") || parsedObj.containsKey("finalAnswer"))) {
                val done = parsedObj["done"] as? Boolean ?: false
                val finalAnswer = (parsedObj["finalAnswer"] as? String).orEmpty().trim()
                val rawSteps = parsedObj["steps"] as? List<*>
                val parsedSteps = rawSteps.orEmpty().mapIndexedNotNull { idx, item ->
                    @Suppress("UNCHECKED_CAST")
                    (item as? Map<String, Any?>)?.let { mapToPlanStep(it, "${stepIdPrefix}_${idx + 1}") }
                }
                return ReplanDecision(done = done, finalAnswer = finalAnswer, nextSteps = parsedSteps)
            }
        }
        val arraySteps = parsePlanStepsJson(raw, stepIdPrefix)
        return if (arraySteps.isNotEmpty()) {
            ReplanDecision(done = false, nextSteps = arraySteps)
        } else {
            null
        }
    }

    fun extractParam(parametersJson: String, key: String): String {
        if (parametersJson.isBlank() || parametersJson == "{}") return ""
        return runCatching {
            val map = mapAdapter.fromJson(parametersJson)
            (map?.get(key) as? String).orEmpty()
        }.getOrDefault("")
    }

    private fun resolveToolKind(rawTool: String?): ToolKind {
        val normalized = rawTool?.trim()?.uppercase()?.replace('-', '_')?.replace(' ', '_') ?: return ToolKind.SUMMARIZE_CONTEXT
        return when (normalized) {
            "TAP", "CLICK", "TAP_ELEMENT" -> ToolKind.ACCESSIBILITY_TAP
            "FIND_TAP", "SCROLL_AND_TAP", "SEARCH_AND_TAP" -> ToolKind.FIND_AND_TAP
            "DOUBLE_TAP", "DOUBLE_CLICK" -> ToolKind.ACCESSIBILITY_DOUBLE_TAP
            "LONG_PRESS", "HOLD" -> ToolKind.ACCESSIBILITY_LONG_PRESS
            "DRAG", "DRAG_AND_DROP" -> ToolKind.ACCESSIBILITY_DRAG
            "SCROLL" -> ToolKind.ACCESSIBILITY_SCROLL
            "SWIPE" -> ToolKind.ACCESSIBILITY_SWIPE
            "INPUT", "TYPE", "TYPE_TEXT", "FILL_FIELD" -> ToolKind.ACCESSIBILITY_INPUT
            "ENTER", "PRESS_ENTER", "SUBMIT" -> ToolKind.ACCESSIBILITY_PRESS_ENTER
            "CLEAR", "CLEAR_TEXT", "CLEAR_INPUT" -> ToolKind.ACCESSIBILITY_CLEAR_TEXT
            "BACK", "GO_BACK" -> ToolKind.ACCESSIBILITY_BACK
            "HOME", "GO_HOME" -> ToolKind.ACCESSIBILITY_HOME
            "RECENTS", "RECENT_APPS" -> ToolKind.ACCESSIBILITY_RECENTS
            "NOTIFICATIONS", "QUICK_SETTINGS" -> ToolKind.OPEN_NOTIFICATIONS
            "CLIPBOARD", "COPY", "READ_CLIPBOARD" -> ToolKind.CLIPBOARD_ACTION
            "VOLUME", "MEDIA_VOLUME", "VOLUME_MEDIA" -> ToolKind.DEVICE_VOLUME_MEDIA
            "SETTINGS", "SYSTEM_SETTINGS", "OPEN_SETTINGS" -> ToolKind.OPEN_SYSTEM_SETTINGS
            "LAUNCH_APP", "LAUNCH" -> ToolKind.OPEN_APP
            "LIST_APPS", "INSTALLED_APPS" -> ToolKind.LIST_INSTALLED_APPS
            "APP_INFO" -> ToolKind.OPEN_APP_INFO
            "DEVICE_STATUS", "BATTERY_STATUS" -> ToolKind.GET_DEVICE_STATUS
            "TIMER", "ALARM", "SET_TIMER", "SET_ALARM" -> ToolKind.SET_TIMER_ALARM
            "CALENDAR", "CALENDAR_EVENT", "SCHEDULE_EVENT" -> ToolKind.CREATE_CALENDAR_EVENT
            "DEEP_LINK", "OPEN_URI" -> ToolKind.OPEN_DEEP_LINK
            "PLAY_MEDIA", "PLAY_SONG" -> ToolKind.MEDIA_PLAY_SEARCH
            "GLOBAL_ACTION" -> ToolKind.SYSTEM_GLOBAL_ACTION
            "SHARE" -> ToolKind.SYSTEM_SHARE
            "DIALER", "CALL" -> ToolKind.OPEN_DIALER
            "TRANSLATE" -> ToolKind.TRANSLATE_SCREEN
            "SUMMARIZE", "ANSWER" -> ToolKind.SUMMARIZE_CONTEXT
            "WAIT", "DELAY" -> ToolKind.WAIT_DELAY
            "OBSERVE", "SCAN_SCREEN" -> ToolKind.OBSERVE_SCREEN
            else -> runCatching { ToolKind.valueOf(normalized) }.getOrDefault(ToolKind.SUMMARIZE_CONTEXT)
        }
    }

    private fun mapToPlanStep(obj: Map<String, Any?>, stepId: String): PlanStep? {
        val tool = resolveToolKind(obj["tool"] as? String)
        val riskStr = (obj["risk"] as? String)?.trim()?.uppercase() ?: "LOW"
        val risk = runCatching { ActionRisk.valueOf(riskStr) }.getOrDefault(ActionRisk.LOW)

        val paramMap = linkedMapOf<String, Any?>()
        @Suppress("UNCHECKED_CAST")
        (obj["parameters"] as? Map<String, Any?>)?.let { paramMap.putAll(it) }
        (obj["parametersJson"] as? String)?.takeIf { it.isNotBlank() }?.let { rawParamStr ->
            runCatching { mapAdapter.fromJson(rawParamStr) }.getOrNull()?.let { paramMap.putAll(it) }
        }
        listOf("text", "value", "spec", "title", "description", "query").forEach { key ->
            (obj[key] as? String)?.takeIf { it.isNotBlank() }?.let { paramMap.putIfAbsent(key, it) }
        }

        val candidateTarget = listOf(
            obj["target"] as? String,
            obj["label"] as? String,
            obj["query"] as? String,
            obj["url"] as? String,
            obj["app"] as? String,
            obj["selector"] as? String,
            obj["command"] as? String,
            obj["uri"] as? String,
            obj["action"] as? String,
            paramMap["target"] as? String
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

        val target = candidateTarget.ifBlank {
            when (tool) {
                ToolKind.COMPLETE_TASK -> "task"
                ToolKind.OBSERVE_SCREEN -> "active_window"
                ToolKind.GET_DEVICE_STATUS -> "all"
                ToolKind.LIST_INSTALLED_APPS -> "all"
                ToolKind.ACCESSIBILITY_BACK -> "system_back"
                ToolKind.ACCESSIBILITY_HOME -> "system_home"
                ToolKind.ACCESSIBILITY_RECENTS -> "system_recents"
                ToolKind.ACCESSIBILITY_PRESS_ENTER -> "active_field"
                ToolKind.BROWSER_EXTRACT -> "document_body"
                ToolKind.TRANSLATE_SCREEN -> "visible_text"
                else -> "observation"
            }
        }
        val title = ((obj["title"] as? String).orEmpty()).ifBlank { tool.label }
        val expectedOutcome = ((obj["expectedOutcome"] as? String).orEmpty()).ifBlank { "${tool.label} verified" }

        return PlanStep(
            stepId = stepId,
            title = title,
            tool = tool,
            target = target,
            parametersJson = if (paramMap.isEmpty()) "{}" else mapAdapter.toJson(paramMap),
            expectedOutcome = expectedOutcome,
            risk = risk
        )
    }
}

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
            runAgentLoop(taskId, clean, presetSteps = null)
        }
    }

    fun startWorkflow(workflow: WorkflowEntity) {
        activeJob?.cancel()
        pausedFlag = false
        cancelledFlag = false
        highImpactApprovedForTask = false
        confirmationResolved = false

        val taskId = "wf_${UUID.randomUUID().toString().take(8)}"
        val instruction = "${workflow.name}: ${workflow.description}".trim()
        val parsedSteps = parseWorkflowSteps(workflow.stepsJson, workflow.description)

        bridge.dispatchEnvelope(
            BridgeEnvelope(
                requestId = "req_${UUID.randomUUID().toString().take(8)}",
                taskId = taskId,
                messageType = MessageType.VALIDATE_WORKFLOW,
                payload = workflow.id
            )
        )

        activeJob = scope.launch {
            runAgentLoop(taskId, instruction, presetSteps = parsedSteps)
        }
    }

    private fun parseWorkflowSteps(stepsJson: String, description: String): List<PlanStep> {
        return runCatching {
            val moshi = Moshi.Builder().build()
            val adapter = moshi.adapter<List<String>>(Types.newParameterizedType(List::class.java, String::class.java))
            val items = adapter.fromJson(stepsJson).orEmpty()
            items.mapIndexedNotNull { index, rawItem ->
                val raw = rawItem.trim()
                if (raw.isEmpty()) return@mapIndexedNotNull null
                val tool = runCatching { ToolKind.valueOf(raw.uppercase()) }.getOrDefault(ToolKind.SUMMARIZE_CONTEXT)
                PlanStep(
                    stepId = "wf_step_${index + 1}",
                    title = tool.label,
                    tool = tool,
                    target = when (tool) {
                        ToolKind.BROWSER_OPEN -> description.ifBlank { "https://en.wikipedia.org" }
                        ToolKind.SAVE_MEMORY -> description.ifBlank { "Workflow result" }
                        else -> "active_context"
                    },
                    expectedOutcome = "${tool.label} verified",
                    risk = if (tool == ToolKind.ACCESSIBILITY_INPUT || tool == ToolKind.BROWSER_FILL) {
                        ActionRisk.HIGH_IMPACT
                    } else {
                        ActionRisk.LOW
                    }
                )
            }
        }.getOrDefault(emptyList())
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

    private suspend fun runAgentLoop(
        taskId: String,
        instruction: String,
        presetSteps: List<PlanStep>? = null
    ) {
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
        val recentMemory = repository.getRecentMemoryOnce(8)
        val memoryContext = formatMemoryContext(recentMemory)

        var latestObs = driver.observeScreen(includeScreenshot = prefs.sendScreenshotsToVisionModels)
        _state.update { it.copy(latestObservation = latestObs) }
        emitEvent(AgentEvent.ObservationReady(taskId, latestObs.observationId))

        val isDeterministicWorkflow = !presetSteps.isNullOrEmpty()
        val (planSteps, providerLabel, modelLabel) = if (!presetSteps.isNullOrEmpty()) {
            Triple(presetSteps, "Saved Workflow", "Deterministic Sequence")
        } else {
            generatePlan(instruction, latestObs, memoryContext, prefs.sendScreenshotsToVisionModels)
        }
        _state.update { it.copy(activeProviderLabel = providerLabel) }
        currentTask = currentTask.copy(
            planSteps = planSteps,
            observationReference = latestObs.observationId,
            status = TaskStatus.EXECUTING,
            updatedAt = System.currentTimeMillis()
        )
        updateTask(currentTask)
        emitEvent(AgentEvent.PlanUpdated(taskId, planSteps.size, 0))

        var latestSynthesis = ""
        val mutableSteps = planSteps.toMutableList()
        val stepTranscript = mutableListOf<String>()
        val recoveryUsedForStep = mutableSetOf<String>()
        val isActionIntent = (bridge as? ProtocolAgentCoreBridge)?.isActionGoal(instruction) == true
        var previousUiMutatingSignature = ""
        var unchangedScreenStreak = 0
        var explicitCompleted = false
        var replanCount = 0
        val maxReplans = 5
        val maxTotalSteps = 16
        var index = 0

        while (index < mutableSteps.size) {
            waitIfPaused()
            if (cancelledFlag) return

            val step = mutableSteps[index]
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

            val obsBeforeStep = latestObs
            val execResult = executeSingleStep(
                step = step,
                instruction = instruction,
                initialObs = latestObs,
                memoryContext = memoryContext,
                stepTranscript = stepTranscript,
                latestSynthesis = latestSynthesis,
                sendScreenshot = prefs.sendScreenshotsToVisionModels
            ) { refreshedObs ->
                latestObs = refreshedObs
            }

            if (execResult.isSuccess) {
                val evidence = execResult.getOrDefault("Verified")
                val obsAfterStep = latestObs
                val diffSummary = obsAfterStep.diffSummaryFrom(obsBeforeStep)
                stepTranscript += "${step.stepId} [${step.tool.name}] target=\"${step.target}\" -> OK: ${evidence.take(450)} $diffSummary"

                if (step.tool in setOf(
                        ToolKind.ACCESSIBILITY_TAP,
                        ToolKind.FIND_AND_TAP,
                        ToolKind.ACCESSIBILITY_DOUBLE_TAP,
                        ToolKind.ACCESSIBILITY_LONG_PRESS,
                        ToolKind.ACCESSIBILITY_DRAG,
                        ToolKind.ACCESSIBILITY_SCROLL,
                        ToolKind.ACCESSIBILITY_SWIPE,
                        ToolKind.OPEN_APP
                    )
                ) {
                    val changed = obsBeforeStep.uiFingerprint() != obsAfterStep.uiFingerprint()
                    val sig = "${step.tool.name}:${step.target}"
                    if (!changed) {
                        unchangedScreenStreak = if (sig == previousUiMutatingSignature) unchangedScreenStreak + 1 else 1
                        previousUiMutatingSignature = sig
                        if (unchangedScreenStreak >= 2) {
                            stepTranscript += "[STUCK_ALERT: Repeated ${step.tool.name}(\"${step.target}\") left the screen unchanged. Switch strategy, scroll another direction, try FIND_AND_TAP or LIST_INSTALLED_APPS, or finish if goal is satisfied.]"
                        }
                    } else {
                        unchangedScreenStreak = 0
                        previousUiMutatingSignature = sig
                    }
                }

                if (step.tool == ToolKind.SUMMARIZE_CONTEXT ||
                    step.tool == ToolKind.TRANSLATE_SCREEN ||
                    step.tool == ToolKind.BROWSER_EXTRACT ||
                    step.tool == ToolKind.SAVE_MEMORY ||
                    step.tool == ToolKind.LIST_INSTALLED_APPS ||
                    step.tool == ToolKind.GET_DEVICE_STATUS ||
                    step.tool == ToolKind.SEARCH_MEMORY ||
                    (step.tool == ToolKind.BROWSER_NAVIGATE_CONTROL && step.target.equals("extract_links", ignoreCase = true)) ||
                    (step.tool == ToolKind.CLIPBOARD_ACTION && step.target.equals("read", ignoreCase = true))
                ) {
                    latestSynthesis = evidence
                }
                mutableSteps[index] = step.copy(status = StepStatus.VERIFIED, evidence = evidence)
                currentTask = currentTask.copy(
                    planSteps = mutableSteps.toList(),
                    observationReference = latestObs.observationId,
                    updatedAt = System.currentTimeMillis()
                )
                updateTask(currentTask)
                emitEvent(AgentEvent.ActionFinished(taskId, step.stepId, evidence))

                if (step.tool == ToolKind.COMPLETE_TASK) {
                    explicitCompleted = true
                    break
                }
            } else {
                val reason = execResult.exceptionOrNull()?.message ?: "Step execution failed"
                stepTranscript += "${step.stepId} [${step.tool.name}] target=\"${step.target}\" -> FAILED: $reason"
                val isRecoverableLocatorError = step.tool in setOf(
                    ToolKind.ACCESSIBILITY_TAP,
                    ToolKind.ACCESSIBILITY_LONG_PRESS,
                    ToolKind.ACCESSIBILITY_INPUT,
                    ToolKind.BROWSER_CLICK
                ) && currentTask.retryCount < currentTask.maxRetries &&
                    !recoveryUsedForStep.contains(step.target) &&
                    mutableSteps.size + 3 <= maxTotalSteps

                if (isRecoverableLocatorError) {
                    recoveryUsedForStep += step.target
                    mutableSteps[index] = step.copy(status = StepStatus.FAILED, evidence = "$reason (adapting & retrying)")
                    emitEvent(AgentEvent.ActionFailed(taskId, step.stepId, reason, recoverable = true))

                    val recoverySteps = if (step.tool == ToolKind.BROWSER_CLICK) {
                        listOf(
                            PlanStep(
                                stepId = "rec_scroll_${currentTask.retryCount + 1}",
                                title = "Scroll web view to locate \"${step.target}\"",
                                tool = ToolKind.ACCESSIBILITY_SCROLL,
                                target = "browser_down",
                                expectedOutcome = "Additional web elements revealed"
                            ),
                            step.copy(
                                stepId = "rec_retry_${currentTask.retryCount + 1}",
                                status = StepStatus.PENDING,
                                evidence = ""
                            )
                        )
                    } else {
                        listOf(
                            PlanStep(
                                stepId = "rec_scroll_${currentTask.retryCount + 1}",
                                title = "Scroll container to reveal \"${step.target}\"",
                                tool = ToolKind.ACCESSIBILITY_SCROLL,
                                target = "forward",
                                expectedOutcome = "Viewport advanced"
                            ),
                            PlanStep(
                                stepId = "rec_obs_${currentTask.retryCount + 1}",
                                title = "Re-observe updated UI tree",
                                tool = ToolKind.OBSERVE_SCREEN,
                                target = "active_window",
                                expectedOutcome = "Refreshed accessibility hierarchy captured"
                            ),
                            step.copy(
                                stepId = "rec_retry_${currentTask.retryCount + 1}",
                                status = StepStatus.PENDING,
                                evidence = ""
                            )
                        )
                    }
                    mutableSteps.addAll(index + 1, recoverySteps)
                    currentTask = currentTask.copy(
                        planSteps = mutableSteps.toList(),
                        retryCount = currentTask.retryCount + 1,
                        updatedAt = System.currentTimeMillis()
                    )
                    updateTask(currentTask)
                    emitEvent(AgentEvent.PlanUpdated(taskId, mutableSteps.size, index + 1))
                } else if (!isDeterministicWorkflow && replanCount < maxReplans && mutableSteps.size < maxTotalSteps) {
                    mutableSteps[index] = step.copy(status = StepStatus.FAILED, evidence = reason)
                    emitEvent(AgentEvent.ActionFailed(taskId, step.stepId, reason, recoverable = true))

                    val decision = decideNextStepsOrFinish(
                        instruction = instruction,
                        memoryContext = memoryContext,
                        stepTranscript = stepTranscript,
                        observation = latestObs,
                        sendScreenshot = prefs.sendScreenshotsToVisionModels,
                        replanIndex = replanCount + 1
                    )
                    if (decision != null && !decision.done && decision.nextSteps.isNotEmpty()) {
                        replanCount++
                        val allowedExtra = decision.nextSteps.take((maxTotalSteps - mutableSteps.size).coerceAtLeast(1))
                        mutableSteps.addAll(index + 1, allowedExtra)
                        currentTask = currentTask.copy(
                            planSteps = mutableSteps.toList(),
                            updatedAt = System.currentTimeMillis()
                        )
                        updateTask(currentTask)
                        emitEvent(AgentEvent.PlanUpdated(taskId, mutableSteps.size, index + 1))
                    } else {
                        currentTask = currentTask.copy(
                            planSteps = mutableSteps.toList(),
                            status = TaskStatus.FAILED,
                            updatedAt = System.currentTimeMillis()
                        )
                        updateTask(currentTask)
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
                } else {
                    mutableSteps[index] = step.copy(status = StepStatus.FAILED, evidence = reason)
                    currentTask = currentTask.copy(
                        planSteps = mutableSteps.toList(),
                        status = TaskStatus.FAILED,
                        updatedAt = System.currentTimeMillis()
                    )
                    updateTask(currentTask)
                    emitEvent(AgentEvent.ActionFailed(taskId, step.stepId, reason, recoverable = false))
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

            // Autonomous multi-turn ReAct verification at end of queued steps
            val atQueueEnd = index == mutableSteps.lastIndex
            val hasNonObserveWork = mutableSteps.any {
                it.status == StepStatus.VERIFIED && it.tool != ToolKind.OBSERVE_SCREEN
            }
            val hasTerminalSynthesis = explicitCompleted || (
                latestSynthesis.isNotBlank() &&
                    (!isActionIntent || hasNonObserveWork) &&
                    mutableSteps.any {
                        it.status == StepStatus.VERIFIED && it.tool in setOf(
                            ToolKind.SUMMARIZE_CONTEXT,
                            ToolKind.TRANSLATE_SCREEN,
                            ToolKind.SAVE_MEMORY,
                            ToolKind.COMPLETE_TASK
                        )
                    }
                )
            if (atQueueEnd && !isDeterministicWorkflow && !hasTerminalSynthesis && replanCount < maxReplans && mutableSteps.size < maxTotalSteps) {
                val freshObs = driver.observeScreen(prefs.sendScreenshotsToVisionModels)
                latestObs = freshObs
                val decision = decideNextStepsOrFinish(
                    instruction = instruction,
                    memoryContext = memoryContext,
                    stepTranscript = stepTranscript,
                    observation = freshObs,
                    sendScreenshot = prefs.sendScreenshotsToVisionModels,
                    replanIndex = replanCount + 1
                )
                if (decision != null) {
                    if (decision.done) {
                        explicitCompleted = true
                        if (decision.finalAnswer.isNotBlank()) {
                            latestSynthesis = decision.finalAnswer
                        }
                    } else if (decision.nextSteps.isNotEmpty()) {
                        replanCount++
                        val allowedExtra = decision.nextSteps.take(maxTotalSteps - mutableSteps.size)
                        if (allowedExtra.isNotEmpty()) {
                            mutableSteps.addAll(allowedExtra)
                            currentTask = currentTask.copy(
                                planSteps = mutableSteps.toList(),
                                updatedAt = System.currentTimeMillis()
                            )
                            updateTask(currentTask)
                            emitEvent(AgentEvent.PlanUpdated(taskId, mutableSteps.size, index + 1))
                        }
                    }
                }
            }

            index++
        }

        val finalSummary = latestSynthesis.ifBlank {
            if (stepTranscript.isNotEmpty()) {
                stepTranscript.joinToString("\n")
            } else {
                "Completed ${mutableSteps.size} verified steps for \"$instruction\"."
            }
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

    private suspend fun waitIfPaused() {
        while (pausedFlag && !cancelledFlag) {
            delay(150)
        }
    }

    private fun formatMemoryContext(entries: List<MemoryEntity>): String {
        if (entries.isEmpty()) return ""
        return entries.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content.take(180)}" }
    }

    private suspend fun generatePlan(
        instruction: String,
        observation: ScreenObservation,
        memoryContext: String,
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
            You are D.A.I (Dika Artificial Intelligence), a fully autonomous Android & Browser AI agent — NEVER a passive chatbot.
            ALL 40 Android, Accessibility, System, Telemetry, Memory, Translation, and Browser tools are EXCLUSIVELY for YOU to execute automatically.
            NEVER instruct the user to tap, scroll, open apps, check battery/network, copy text, or toggle settings manually — YOU must select and invoke the tools directly.
            Prefer FIND_AND_TAP when a UI element might need scrolling to reach. Use LIST_INSTALLED_APPS before OPEN_APP if unsure of exact app names. Chain outputs via "@last_output", "@screen_text", or "@clipboard".
            Produce a concise JSON array of 1 to 7 steps. Each item MUST have:
            "title", "tool", "target", optional "parameters", "expectedOutcome", "risk" (LOW, MEDIUM, HIGH_IMPACT).
            $AUTONOMOUS_TOOLS_SPEC
            Never bypass logins, CAPTCHAs, or payments. Return ONLY JSON array.
        """.trimIndent()
        val userPrompt = buildString {
            appendLine("Instruction: $instruction")
            if (memoryContext.isNotBlank()) {
                appendLine("\nRelevant Memory:\n$memoryContext")
            }
            appendLine("\n${observation.toCompactPromptContext(sendScreenshot)}")
        }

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

        val parsed = AgentDecisionParser.parsePlanStepsJson(completion.text)
        val actionGoal = (bridge as? ProtocolAgentCoreBridge)?.isActionGoal(instruction) == true
        val onlyPassiveSteps = parsed.isNotEmpty() && parsed.all {
            it.tool == ToolKind.OBSERVE_SCREEN || it.tool == ToolKind.SUMMARIZE_CONTEXT
        }
        return if (parsed.isNotEmpty() && !(actionGoal && onlyPassiveSteps)) {
            Triple(parsed, provider.displayName, model.displayName)
        } else {
            Triple(bridge.buildInitialPlan(instruction), provider.displayName, model.displayName)
        }
    }

    private suspend fun decideNextStepsOrFinish(
        instruction: String,
        memoryContext: String,
        stepTranscript: List<String>,
        observation: ScreenObservation,
        sendScreenshot: Boolean,
        replanIndex: Int
    ): ReplanDecision? {
        val providers = repository.getAllProvidersOnce()
        val models = repository.getAllModelsOnce()
        val useVision = sendScreenshot && observation.screenshotBase64 != null
        val route = providerRouter.selectRoute(
            category = if (useVision) TaskCategory.VISION_ANALYSIS else TaskCategory.COMPLEX_PLANNING,
            providers = providers,
            models = models,
            hasApiKey = { repository.getDecryptedApiKey(it.secretRef).isNotBlank() },
            requireVision = useVision
        ) ?: return null

        val (provider, model) = route
        val apiKey = repository.getDecryptedApiKey(provider.secretRef)
        val systemPrompt = """
            You are D.A.I's autonomous ReAct loop controller. ALL tools are for YOU to operate autonomously — never ask the user to perform device actions manually.
            Review the goal, executed step outcomes, [Screen changed: ...] signals, [STUCK_ALERT] warnings, and latest screen observation.
            If a [STUCK_ALERT] occurred or a tap/app-launch failed, switch strategy (e.g., FIND_AND_TAP, LIST_INSTALLED_APPS, OPEN_DEEP_LINK, scroll opposite direction, or ACCESSIBILITY_BACK).
            Only return "done": true once the goal is genuinely verified on screen or impossible without user confirmation/intervention.
            Respond with ONLY JSON:
            - If achieved or complete: {"done": true, "finalAnswer": "<concise grounded answer>"}
            - If additional actions or recovery steps are needed: {"done": false, "steps": [{"title": "...", "tool": "...", "target": "...", "parameters": {}, "expectedOutcome": "...", "risk": "LOW|MEDIUM|HIGH_IMPACT"}]}
            $AUTONOMOUS_TOOLS_SPEC
        """.trimIndent()
        val userPrompt = buildString {
            appendLine("Goal: $instruction")
            if (memoryContext.isNotBlank()) appendLine("\nMemory:\n$memoryContext")
            appendLine("\nExecuted Steps:")
            stepTranscript.forEach { appendLine("- $it") }
            appendLine("\nLatest Observation:\n${observation.toCompactPromptContext(sendScreenshot)}")
        }

        val completion = providerClient.complete(
            provider = provider,
            apiKey = apiKey,
            modelName = model.modelName,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            imageBase64 = if (sendScreenshot && model.supportsVision) observation.screenshotBase64 else null
        )
        if (!completion.success) return null
        return AgentDecisionParser.parseReplanDecision(completion.text, stepIdPrefix = "replan_${replanIndex}")
    }

    private suspend fun resolveDynamicToken(
        rawValue: String,
        latestSynthesis: String,
        latestObs: ScreenObservation
    ): String {
        val trimmed = rawValue.trim()
        if (trimmed.isBlank()) return ""
        return when (trimmed.lowercase()) {
            "@last_output", "last_output", "@summary", "@result" -> {
                latestSynthesis.ifBlank { latestObs.ocrFullText.take(1000) }
                    .ifBlank {
                        latestObs.visibleItems
                            .filter { !it.isPassword }
                            .mapNotNull { it.text.ifBlank { it.contentDescription }.takeIf(String::isNotBlank) }
                            .take(15)
                            .joinToString("\n")
                    }
            }
            "@screen_text", "screen_text", "@observation" -> {
                latestObs.ocrFullText.ifBlank {
                    latestObs.visibleItems
                        .filter { !it.isPassword }
                        .mapNotNull { it.text.ifBlank { it.contentDescription }.takeIf(String::isNotBlank) }
                        .take(25)
                        .joinToString("\n")
                }
            }
            "@clipboard", "clipboard_text" -> {
                val clipRes = driver.performClipboardAction("read", "").getOrDefault("")
                val stripped = clipRes.removePrefix("Clipboard text: ")
                if (stripped == "Clipboard is empty") "" else stripped
            }
            else -> rawValue
        }
    }

    private suspend fun executeSingleStep(
        step: PlanStep,
        instruction: String,
        initialObs: ScreenObservation,
        memoryContext: String,
        stepTranscript: List<String>,
        latestSynthesis: String,
        sendScreenshot: Boolean,
        onObservationUpdated: (ScreenObservation) -> Unit
    ): Result<String> {
        return when (step.tool) {
            ToolKind.OBSERVE_SCREEN -> {
                val obs = driver.observeScreen(sendScreenshot)
                _state.update { it.copy(latestObservation = obs) }
                onObservationUpdated(obs)
                Result.success("Observed ${obs.visibleItems.size} UI nodes (${obs.sourceTypes.joinToString(", ")})")
            }
            ToolKind.ACCESSIBILITY_TAP -> driver.performAccessibilityTap(step.target).also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.FIND_AND_TAP -> {
                val resolvedTarget = resolveDynamicToken(step.target, latestSynthesis, initialObs)
                driver.findAndTapTarget(resolvedTarget).also { res ->
                    if (res.isSuccess) {
                        delay(250)
                        val refreshed = driver.observeScreen(sendScreenshot)
                        _state.update { it.copy(latestObservation = refreshed) }
                        onObservationUpdated(refreshed)
                    }
                }
            }
            ToolKind.ACCESSIBILITY_DOUBLE_TAP -> driver.performAccessibilityDoubleTap(step.target).also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_LONG_PRESS -> driver.performAccessibilityLongPress(step.target).also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_DRAG -> driver.performAccessibilityDrag(step.target).also { res ->
                if (res.isSuccess) {
                    delay(280)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_SWIPE -> driver.performAccessibilitySwipe(step.target).also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_SCROLL -> {
                if (step.target == "browser_down") {
                    driver.browserScroll()
                } else {
                    driver.performAccessibilityScroll(step.target).also { res ->
                        if (res.isSuccess) {
                            delay(200)
                            val refreshed = driver.observeScreen(sendScreenshot)
                            _state.update { it.copy(latestObservation = refreshed) }
                            onObservationUpdated(refreshed)
                        }
                    }
                }
            }
            ToolKind.ACCESSIBILITY_INPUT -> {
                val rawValue = AgentDecisionParser.extractParam(step.parametersJson, "text")
                val value = resolveDynamicToken(rawValue, latestSynthesis, initialObs)
                driver.performAccessibilityInput(step.target, value).also { res ->
                    if (res.isSuccess) {
                        delay(200)
                        val refreshed = driver.observeScreen(sendScreenshot)
                        _state.update { it.copy(latestObservation = refreshed) }
                        onObservationUpdated(refreshed)
                    }
                }
            }
            ToolKind.ACCESSIBILITY_PRESS_ENTER -> driver.performAccessibilityPressEnter().also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_CLEAR_TEXT -> driver.performAccessibilityClearText(step.target).also { res ->
                if (res.isSuccess) {
                    delay(180)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_BACK -> driver.performAccessibilityBack().also { res ->
                if (res.isSuccess) {
                    delay(200)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_HOME -> driver.performAccessibilityHome().also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.ACCESSIBILITY_RECENTS -> driver.performAccessibilityRecents().also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.OPEN_NOTIFICATIONS -> driver.openNotificationsOrQuickSettings(step.target).also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.CLIPBOARD_ACTION -> {
                val rawClip = AgentDecisionParser.extractParam(step.parametersJson, "text")
                    .ifBlank { if (step.target.equals("read", true) || step.target.equals("copy", true)) "" else step.target }
                val clipText = resolveDynamicToken(rawClip, latestSynthesis, initialObs)
                val action = if (step.target.equals("read", true)) "read" else if (clipText.isNotBlank()) "copy" else "read"
                driver.performClipboardAction(action, clipText)
            }
            ToolKind.DEVICE_VOLUME_MEDIA -> driver.controlDeviceVolumeOrMedia(step.target)
            ToolKind.OPEN_SYSTEM_SETTINGS -> driver.openSystemSettings(step.target).also { res ->
                if (res.isSuccess) {
                    delay(300)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.OPEN_APP -> driver.launchInstalledApp(step.target).also { res ->
                if (res.isSuccess) {
                    delay(300)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.LIST_INSTALLED_APPS -> driver.listInstalledApps(step.target)
            ToolKind.OPEN_APP_INFO -> driver.openAppInfo(step.target).also { res ->
                if (res.isSuccess) {
                    delay(300)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.GET_DEVICE_STATUS -> driver.getDeviceStatus()
            ToolKind.SET_TIMER_ALARM -> {
                val spec = AgentDecisionParser.extractParam(step.parametersJson, "spec")
                driver.setTimerOrAlarm(step.target, spec)
            }
            ToolKind.CREATE_CALENDAR_EVENT -> {
                val rawTitle = AgentDecisionParser.extractParam(step.parametersJson, "title").ifBlank { step.target }
                val rawDesc = AgentDecisionParser.extractParam(step.parametersJson, "description")
                val desc = resolveDynamicToken(rawDesc, latestSynthesis, initialObs)
                driver.createCalendarEvent(rawTitle, desc)
            }
            ToolKind.OPEN_DEEP_LINK -> {
                val resolvedUri = resolveDynamicToken(step.target, latestSynthesis, initialObs)
                driver.openDeepLink(resolvedUri).also { res ->
                    if (res.isSuccess) {
                        delay(300)
                        val refreshed = driver.observeScreen(sendScreenshot)
                        _state.update { it.copy(latestObservation = refreshed) }
                        onObservationUpdated(refreshed)
                    }
                }
            }
            ToolKind.MEDIA_PLAY_SEARCH -> {
                val resolvedQuery = resolveDynamicToken(step.target, latestSynthesis, initialObs)
                driver.playMediaSearch(resolvedQuery)
            }
            ToolKind.SYSTEM_GLOBAL_ACTION -> driver.performSystemGlobalAction(step.target).also { res ->
                if (res.isSuccess) {
                    delay(250)
                    val refreshed = driver.observeScreen(sendScreenshot)
                    _state.update { it.copy(latestObservation = refreshed) }
                    onObservationUpdated(refreshed)
                }
            }
            ToolKind.SYSTEM_SHARE -> {
                val rawShare = AgentDecisionParser.extractParam(step.parametersJson, "text")
                    .ifBlank { step.target }
                val shareText = resolveDynamicToken(rawShare, latestSynthesis, initialObs)
                driver.shareContent(shareText)
            }
            ToolKind.OPEN_DIALER -> driver.openDialer(step.target)
            ToolKind.BROWSER_OPEN -> driver.browserOpen(step.target)
            ToolKind.BROWSER_EXTRACT -> driver.browserExtract()
            ToolKind.BROWSER_CLICK -> driver.browserClick(step.target)
            ToolKind.BROWSER_FILL -> {
                val rawValue = AgentDecisionParser.extractParam(step.parametersJson, "value")
                    .ifBlank { AgentDecisionParser.extractParam(step.parametersJson, "text") }
                val value = resolveDynamicToken(rawValue, latestSynthesis, initialObs)
                driver.browserFill(step.target, value)
            }
            ToolKind.BROWSER_NAVIGATE_CONTROL -> driver.browserNavigateControl(step.target)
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
                _state.update { it.copy(latestObservation = freshObs) }
                onObservationUpdated(freshObs)
                val providers = repository.getAllProvidersOnce()
                val models = repository.getAllModelsOnce()
                val route = providerRouter.selectRoute(
                    category = TaskCategory.GENERAL_REASONING,
                    providers = providers,
                    models = models,
                    hasApiKey = { repository.getDecryptedApiKey(it.secretRef).isNotBlank() }
                )
                if (route == null) {
                    val traceSummary = if (stepTranscript.isNotEmpty()) "\nExecuted:\n" + stepTranscript.joinToString("\n") else ""
                    val previewText = freshObs.ocrFullText.take(400).ifBlank {
                        freshObs.visibleItems.take(6).joinToString(" | ") { it.text.ifBlank { it.contentDescription } }
                    }
                    Result.success(
                        "Local observation grounded (${freshObs.visibleItems.size} elements, ${freshObs.ocrFullText.length} OCR chars). " +
                            "Configure a provider API key in Providers to enable cloud LLM reasoning.$traceSummary" +
                            if (previewText.isNotBlank()) "\nObserved preview: $previewText" else ""
                    )
                } else {
                    val (provider, model) = route
                    val apiKey = repository.getDecryptedApiKey(provider.secretRef)
                    val userPrompt = buildString {
                        appendLine("Task: $instruction")
                        if (memoryContext.isNotBlank()) appendLine("\nRelevant Memory:\n$memoryContext")
                        if (stepTranscript.isNotEmpty()) {
                            appendLine("\nTool Execution Log:")
                            stepTranscript.forEach { appendLine("- $it") }
                        }
                        appendLine("\n${freshObs.toCompactPromptContext(sendScreenshot)}")
                    }
                    val completion = providerClient.complete(
                        provider = provider,
                        apiKey = apiKey,
                        modelName = model.modelName,
                        systemPrompt = "You are D.A.I. Answer concisely and truthfully based strictly on the executed tool outputs and provided screen/browser observation. Never invent actions you did not observe.",
                        userPrompt = userPrompt,
                        imageBase64 = if (sendScreenshot && model.supportsVision) freshObs.screenshotBase64 else null
                    )
                    if (completion.success) {
                        Result.success(completion.text)
                    } else {
                        Result.failure(IllegalStateException(completion.errorMessage))
                    }
                }
            }
            ToolKind.SEARCH_MEMORY -> {
                val matches = repository.searchMemoryOnce(step.target, limit = 6)
                if (matches.isEmpty()) {
                    Result.success("No saved memory entries matched \"${step.target}\".")
                } else {
                    val formatted = matches.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
                    Result.success("Recalled ${matches.size} memory entries:\n$formatted")
                }
            }
            ToolKind.SAVE_MEMORY -> {
                val resolvedContent = resolveDynamicToken(step.target, latestSynthesis, initialObs)
                    .ifBlank { step.target }
                repository.addMemory("TASK_SUMMARY", instruction.take(60), resolvedContent, sourceTaskId = _state.value.activeTask?.taskId.orEmpty())
                Result.success("Saved verified summary to Memory")
            }
            ToolKind.WAIT_DELAY -> {
                val ms = step.target.filter { it.isDigit() }.toLongOrNull()?.coerceIn(250L, 5000L) ?: 1000L
                delay(ms)
                val refreshed = driver.observeScreen(sendScreenshot)
                _state.update { it.copy(latestObservation = refreshed) }
                onObservationUpdated(refreshed)
                Result.success("Waited ${ms}ms and refreshed observation")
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

    companion object {
        internal const val AUTONOMOUS_TOOLS_SPEC: String = """
            Allowed tools & targets:
            - OBSERVE_SCREEN ("active_window")
            - ACCESSIBILITY_TAP / FIND_AND_TAP / ACCESSIBILITY_DOUBLE_TAP / ACCESSIBILITY_LONG_PRESS (target: label, resource id, or "x,y")
            - ACCESSIBILITY_DRAG (target: "source -> destination" or "x1,y1->x2,y2")
            - ACCESSIBILITY_SCROLL (target: down|up|left|right|forward|browser_down)
            - ACCESSIBILITY_SWIPE (target: up|down|left|right or "x1,y1->x2,y2")
            - ACCESSIBILITY_INPUT (target: field label/id, parameters: {"text": "..."} — supports "@last_output", "@screen_text", "@clipboard")
            - ACCESSIBILITY_PRESS_ENTER ("active_field"), ACCESSIBILITY_CLEAR_TEXT (target: field label)
            - ACCESSIBILITY_BACK ("system_back"), ACCESSIBILITY_HOME ("system_home"), ACCESSIBILITY_RECENTS ("system_recents")
            - OPEN_NOTIFICATIONS (target: notifications|quick_settings)
            - CLIPBOARD_ACTION (target: read|copy, parameters: {"text": "..."})
            - DEVICE_VOLUME_MEDIA (target: volume_up|volume_down|mute|unmute|media_play_pause|media_next|media_previous)
            - OPEN_SYSTEM_SETTINGS (target: main|wifi|bluetooth|display|sound|battery|location|apps|security|developer|accessibility)
            - OPEN_APP / OPEN_APP_INFO (target: app name or package), LIST_INSTALLED_APPS (target: keyword or "all")
            - GET_DEVICE_STATUS ("all"), SET_TIMER_ALARM (target: "timer:5 minutes" or "alarm:07:30", parameters: {"spec": "..."})
            - CREATE_CALENDAR_EVENT (target: title, parameters: {"title": "...", "description": "..."})
            - OPEN_DEEP_LINK (target: geo:/mailto:/smsto:/https: URI), MEDIA_PLAY_SEARCH (target: song or artist query)
            - SYSTEM_GLOBAL_ACTION (target: screenshot|split_screen|power_dialog|lock_screen|dismiss_notifications)
            - SYSTEM_SHARE (target: text or "@last_output", parameters: {"text": "..."}), OPEN_DIALER (target: phone number or "open")
            - BROWSER_OPEN (url), BROWSER_EXTRACT ("document_body"), BROWSER_CLICK (selector/text), BROWSER_FILL (selector, parameters: {"value": "..."}), BROWSER_NAVIGATE_CONTROL (back|forward|reload|scroll_up|scroll_down|extract_links|clear_session)
            - TRANSLATE_SCREEN ("visible_text"), SUMMARIZE_CONTEXT ("observation"), SEARCH_MEMORY (query), SAVE_MEMORY (text or "@last_output"), WAIT_DELAY (ms), COMPLETE_TASK ("task")
        """
    }
}
