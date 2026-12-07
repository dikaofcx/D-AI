package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.agent.AgentUiState
import com.example.bridge.AgentEvent
import com.example.bridge.StepStatus
import com.example.bridge.TaskStatus
import com.example.data.local.ModelEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.TaskHistoryEntity
import com.example.navigation.DaiRoutes
import com.example.ui.components.DAIButton
import com.example.ui.components.DAICard
import com.example.ui.components.DAIFloatingPanel
import com.example.ui.components.DAIModal
import com.example.ui.components.DAIProgressIndicator
import com.example.ui.components.DAIStatusIndicator
import com.example.ui.components.DAITaskCard
import com.example.ui.components.DAITextField
import com.example.ui.components.DaiButtonStyle
import com.example.ui.theme.DaiAmber
import com.example.ui.theme.DaiCoralRed
import com.example.ui.theme.DaiEmerald

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    agentState: AgentUiState,
    providers: List<ProviderEntity>,
    models: List<ModelEntity>,
    recentHistory: List<TaskHistoryEntity>,
    overlayRunning: Boolean,
    reducedMotion: Boolean,
    onRunInstruction: (String) -> Unit,
    onToggleOverlay: () -> Unit,
    onNavigate: (String) -> Unit,
    onPauseResume: () -> Unit,
    onEmergencyStop: () -> Unit
) {
    var commandText by remember { mutableStateOf("") }
    val activeModel = models.firstOrNull { it.isActiveForCategory } ?: models.firstOrNull()
    val enabledProviderCount = providers.count { it.enabled }
    val taskStatus = agentState.activeTask?.status ?: TaskStatus.IDLE

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            // Hero Banner Card with generated neural backdrop
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_hero_neural_backdrop),
                    contentDescription = "D.A.I neural backdrop",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xBB070B14), Color(0xE8070B14))
                            )
                        )
                )
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "D.A.I",
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Text(
                                "Dika Artificial Intelligence",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB6C6DC)
                            )
                        }
                        DAIStatusIndicator(
                            label = taskStatus.name,
                            status = taskStatus,
                            reducedMotion = reducedMotion
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x3338BDF8)
                        ) {
                            Text(
                                text = activeModel?.displayName ?: "No Active Model",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFBAE6FD),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0x22FFFFFF)
                        ) {
                            Text(
                                text = "$enabledProviderCount provider(s) active",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFE2E8F0),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            // Command Composer
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Command D.A.I", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                DAITextField(
                    value = commandText,
                    onValueChange = { commandText = it },
                    label = "Natural language instruction",
                    placeholder = "e.g., Open wikipedia.org and summarize AI safety",
                    singleLine = false,
                    maxLines = 3,
                    testTag = "home_command_input"
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DAIButton(
                        text = "Run Task",
                        onClick = {
                            if (commandText.isNotBlank()) {
                                onRunInstruction(commandText)
                                commandText = ""
                                onNavigate(DaiRoutes.AGENT)
                            }
                        },
                        icon = Icons.AutoMirrored.Rounded.Send,
                        enabled = commandText.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        testTag = "home_run_button"
                    )
                    DAIButton(
                        text = if (overlayRunning) "Hide Orb" else "Float Orb",
                        onClick = onToggleOverlay,
                        style = DaiButtonStyle.TONAL,
                        icon = Icons.Rounded.Layers,
                        testTag = "home_overlay_toggle_button"
                    )
                }
            }
        }

        if (agentState.activeTask != null) {
            item {
                DAIFloatingPanel(
                    status = agentState.activeTask.status,
                    subtitle = agentState.activeTask.originalInstruction,
                    isPaused = agentState.activeTask.status == TaskStatus.PAUSED,
                    onPauseResume = onPauseResume,
                    onEmergencyStop = onEmergencyStop,
                    onOpenSystemOverlay = { onNavigate(DaiRoutes.AUTOMATION) }
                )
            }
        }

        item {
            Text("Quick Modules", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { onNavigate(DaiRoutes.SCREEN_VISION) },
                    label = { Text("Screen Vision & OCR") },
                    leadingIcon = { Icon(Icons.Rounded.RemoveRedEye, null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("quick_vision_chip")
                )
                AssistChip(
                    onClick = { onNavigate(DaiRoutes.BROWSER) },
                    label = { Text("Browser Agent") },
                    leadingIcon = { Icon(Icons.Rounded.Public, null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("quick_browser_chip")
                )
                AssistChip(
                    onClick = { onNavigate(DaiRoutes.TRANSLATION) },
                    label = { Text("Live Translation") },
                    leadingIcon = { Icon(Icons.Rounded.Language, null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("quick_translation_chip")
                )
                AssistChip(
                    onClick = { onNavigate(DaiRoutes.PROVIDERS) },
                    label = { Text("Providers") },
                    leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("quick_providers_chip")
                )
                AssistChip(
                    onClick = { onNavigate(DaiRoutes.WORKFLOWS) },
                    label = { Text("Workflows") },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("quick_workflows_chip")
                )
                AssistChip(
                    onClick = { onNavigate(DaiRoutes.MEMORY) },
                    label = { Text("Memory") },
                    leadingIcon = { Icon(Icons.Rounded.Memory, null, Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("quick_memory_chip")
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Tasks", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                DAIButton(
                    text = "All History",
                    onClick = { onNavigate(DaiRoutes.HISTORY) },
                    style = DaiButtonStyle.OUTLINE
                )
            }
        }

        if (recentHistory.isEmpty()) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("No tasks executed yet", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Enter a natural-language task above or trigger a saved Workflow to see verified execution summaries here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(recentHistory.take(4), key = { it.id }) { historyItem ->
                DAITaskCard(
                    item = historyItem,
                    onRerun = {
                        onRunInstruction(historyItem.instruction)
                        onNavigate(DaiRoutes.AGENT)
                    }
                )
            }
        }
    }
}

@Composable
fun AgentWorkspaceScreen(
    agentState: AgentUiState,
    reducedMotion: Boolean,
    onRunInstruction: (String) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onEmergencyStop: () -> Unit,
    onConfirmHighImpact: (Boolean) -> Unit
) {
    var prompt by remember { mutableStateOf("") }
    val task = agentState.activeTask

    if (agentState.pendingConfirmationStep != null) {
        val pending = agentState.pendingConfirmationStep
        DAIModal(
            title = "High-Impact Action Gate",
            body = "D.A.I paused before executing: \"${pending.title}\" on target \"${pending.target}\". Approve this step?",
            confirmLabel = "Approve Step",
            dismissLabel = "Decline & Stop",
            onConfirm = { onConfirmHighImpact(true) },
            onDismiss = { onConfirmHighImpact(false) },
            isDestructive = false
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Agent Workspace", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Engine: ${agentState.runtimeEngineLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                DAITextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = "New Task Instruction",
                    placeholder = "Summarize active screen, navigate URL, or tap UI target",
                    testTag = "agent_instruction_input"
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DAIButton(
                        text = "Execute",
                        onClick = {
                            if (prompt.isNotBlank()) {
                                onRunInstruction(prompt)
                                prompt = ""
                            }
                        },
                        icon = Icons.Rounded.PlayArrow,
                        enabled = prompt.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        testTag = "agent_execute_button"
                    )
                    if (task != null && task.status == TaskStatus.PAUSED) {
                        DAIButton(
                            text = "Resume",
                            onClick = onResume,
                            style = DaiButtonStyle.TONAL,
                            icon = Icons.Rounded.PlayArrow,
                            testTag = "agent_resume_button"
                        )
                    } else {
                        DAIButton(
                            text = "Pause",
                            onClick = onPause,
                            style = DaiButtonStyle.TONAL,
                            icon = Icons.Rounded.Pause,
                            enabled = task?.status in setOf(TaskStatus.PLANNING, TaskStatus.OBSERVING, TaskStatus.EXECUTING),
                            testTag = "agent_pause_button"
                        )
                    }
                    DAIButton(
                        text = "Stop",
                        onClick = onEmergencyStop,
                        style = DaiButtonStyle.DESTRUCTIVE,
                        icon = Icons.Rounded.Stop,
                        enabled = task != null,
                        testTag = "agent_emergency_stop_button"
                    )
                }
            }
        }

        if (task == null) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("No active task", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Submit an instruction above to watch D.A.I observe, plan, validate, execute, and verify step-by-step.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            task.currentObjective,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        DAIStatusIndicator(
                            label = task.status.name,
                            status = task.status,
                            reducedMotion = reducedMotion
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val doneSteps = task.planSteps.count { it.status == StepStatus.VERIFIED }
                    val progress = if (task.planSteps.isEmpty()) null else doneSteps.toFloat() / task.planSteps.size.toFloat()
                    DAIProgressIndicator(progress = progress)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Provider: ${agentState.activeProviderLabel} • $doneSteps/${task.planSteps.size} verified",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (task.status !in setOf(TaskStatus.COMPLETED, TaskStatus.CANCELLED, TaskStatus.FAILED)) {
                            DAIButton(
                                text = "Cancel",
                                onClick = onCancel,
                                style = DaiButtonStyle.OUTLINE,
                                icon = Icons.Rounded.Cancel,
                                testTag = "agent_cancel_button"
                            )
                        }
                    }
                }
            }

            if (agentState.latestOutput.isNotBlank()) {
                item {
                    DAICard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = DaiEmerald.copy(alpha = 0.5f)
                    ) {
                        Text("Verified Output", style = MaterialTheme.typography.titleSmall, color = DaiEmerald)
                        Spacer(Modifier.height(6.dp))
                        Text(agentState.latestOutput, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            item {
                Text("Execution Plan & Verification", style = MaterialTheme.typography.titleMedium)
            }

            items(task.planSteps, key = { it.stepId }) { step ->
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val iconTint = when (step.status) {
                            StepStatus.VERIFIED -> DaiEmerald
                            StepStatus.FAILED -> DaiCoralRed
                            StepStatus.AWAITING_CONFIRMATION -> DaiAmber
                            StepStatus.RUNNING -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Icon(
                            imageVector = if (step.status == StepStatus.FAILED) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                            contentDescription = step.status.name,
                            tint = iconTint,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(step.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(step.status.name, style = MaterialTheme.typography.labelSmall, color = iconTint)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Tool: ${step.tool.label} • Risk: ${step.risk.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (step.evidence.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(step.evidence, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Text("Live Event Timeline", style = MaterialTheme.typography.titleMedium)
            }

            items(agentState.events.reversed().take(15)) { ev ->
                val line = when (ev) {
                    is AgentEvent.AgentStarted -> "AgentStarted: ${ev.objective}"
                    is AgentEvent.ObservationReady -> "ObservationReady: ${ev.observationId}"
                    is AgentEvent.PlanUpdated -> "PlanUpdated: ${ev.stepCount} steps"
                    is AgentEvent.ActionStarted -> "ActionStarted: ${ev.stepId} (${ev.tool})"
                    is AgentEvent.ActionFinished -> "ActionFinished: ${ev.stepId} — ${ev.evidence.take(90)}"
                    is AgentEvent.ActionFailed -> "ActionFailed: ${ev.stepId} — ${ev.reason}"
                    is AgentEvent.TaskPaused -> "TaskPaused: ${ev.reason}"
                    is AgentEvent.TaskResumed -> "TaskResumed"
                    is AgentEvent.TaskCancelled -> "TaskCancelled (emergency=${ev.emergency})"
                    is AgentEvent.TaskCompleted -> "TaskCompleted"
                    is AgentEvent.AgentError -> "AgentError [${ev.code}]: ${ev.message}"
                }
                Text(
                    "• $line",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
