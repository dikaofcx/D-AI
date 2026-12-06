package ai.dika.dai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.core.StepStatus
import ai.dika.dai.core.TaskState
import ai.dika.dai.core.isActive
import ai.dika.dai.core.label
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*
import ai.dika.dai.ui.theme.CardCorner
import ai.dika.dai.agent.AgentController

@Composable
fun AgentScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val agent by vm.agent.collectAsStateWithLifecycle()
    val task = agent.task
    var instruction by rememberSaveable { mutableStateOf("") }
    val statusTrailing: (@Composable () -> Unit)? = task?.let { current ->
        { StatusPill(current.status.label(), statusColor(current.status)) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(
                "Agent workspace",
                "Every step is planned, executed and verified. Nothing is reported done without evidence.",
                trailing = statusTrailing,
            )
        }
        if (agent.error != null) {
            item {
                StateMessage(
                    "Something stopped the run",
                    agent.error ?: "",
                    StateTone.Error,
                    actionLabel = if (agent.needsSetup) "Check providers" else null,
                    onAction = if (agent.needsSetup) ({ onOpen("providers") }) else null,
                )
            }
        }
        item { AgentTabs(vm, agent, instruction, { instruction = it }, onOpen) }
        if (task?.pendingConfirmation != null) {
            item { ConfirmationCard(task, vm) }
        }
        if (agent.question != null) {
            item { QuestionCard(agent.question ?: "", vm) }
        }
        if (task != null) {
            item { StepsCard(task) }
            item { VerificationCard(agent.verification, task) }
        }
        if (agent.events.isNotEmpty()) {
            item { Text("Timeline", style = MaterialTheme.typography.titleMedium) }
            items(agent.events.takeLast(40)) { event ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text(
                        clockTime(event.timestamp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(64.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(event.eventType.replace('_', ' '), style = MaterialTheme.typography.labelSmall)
                        Text(event.detail, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (task == null && agent.events.isEmpty()) {
            item {
                StateMessage(
                    "No run yet",
                    "Give D.A.I an outcome to work toward. It will read the screen, propose one action at a time and ask before anything high impact.",
                )
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun AgentTabs(
    vm: AppViewModel,
    agent: AgentController.UiState,
    instruction: String,
    onInstruction: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    val task = agent.task
    SectionCard(title = if (agent.running) "Running" else "New task") {
        DaiTextField(
            value = instruction,
            onValueChange = onInstruction,
            label = "Objective",
            placeholder = "Summarise this screen and draft a reply",
            singleLine = false,
            minLines = 2,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    vm.startTask(instruction)
                    onInstruction("")
                },
                enabled = !agent.running && instruction.isNotBlank(),
            ) { Text(if (agent.running) "Agent is busy" else "Start run") }
            if (agent.running) {
                OutlinedButton(onClick = { if (agent.paused) vm.resumeTask() else vm.pauseTask() }) {
                    Text(if (agent.paused) "Resume" else "Pause")
                }
                OutlinedButton(onClick = { vm.stopTask() }) { Text("Emergency stop") }
            }
            if (task != null && task.status.isActive() && task.steps.isNotEmpty()) {
                TextButton(onClick = { vm.saveWorkflowFromTask(task, task.objective.ifBlank { task.instruction }) }) {
                    Text("Save workflow")
                }
            }
        }
        if (agent.needsSetup) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Add a provider key and enable a model.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onOpen("providers") }) { Text("Providers") }
            }
        }
        agent.notice?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ConfirmationCard(task: TaskState, vm: AppViewModel) {
    val action = task.pendingConfirmation ?: return
    SectionCard(
        title = "Confirmation needed",
        trailing = { OutlineChip("High impact", color = MaterialTheme.colorScheme.tertiary) },
    ) {
        Text(
            "D.A.I wants to ${action.type.label().lowercase()}${action.target?.let { " → $it" } ?: ""}.",
            style = MaterialTheme.typography.bodyLarge,
        )
        action.text?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.approve(true) }) { Text("Approve") }
            OutlinedButton(onClick = { vm.approve(false) }) { Text("Reject") }
        }
    }
}

@Composable
private fun QuestionCard(question: String, vm: AppViewModel) {
    var answer by rememberSaveable { mutableStateOf("") }
    SectionCard(title = "D.A.I has a question") {
        Text(question, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(10.dp))
        DaiTextField(answer, { answer = it }, "Your answer", singleLine = false, minLines = 2)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    vm.answer(answer)
                    answer = ""
                },
                enabled = answer.isNotBlank(),
            ) { Text("Send answer") }
            TextButton(onClick = { vm.answer("") }) { Text("Cancel run") }
        }
    }
}

@Composable
private fun StepsCard(task: TaskState) {
    SectionCard(title = "Plan") {
        if (task.steps.isEmpty()) {
            Text(
                "The planner is preparing the first step.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        task.steps.forEachIndexed { index, step ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(
                            when (step.status) {
                                StepStatus.Succeeded -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                                StepStatus.Failed -> MaterialTheme.colorScheme.error.copy(alpha = 0.22f)
                                StepStatus.Running -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = when (step.status) {
                            StepStatus.Succeeded -> MaterialTheme.colorScheme.secondary
                            StepStatus.Failed -> MaterialTheme.colorScheme.error
                            StepStatus.Running -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        step.description.ifBlank { step.action.type.label() },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (step.expectedOutcome.isNotBlank()) {
                        Text(
                            "Expects: ${step.expectedOutcome}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    step.status.name.lowercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (step.status == StepStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (task.lastError != null) {
            Spacer(Modifier.height(8.dp))
            Text(task.lastError, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        if (task.resultSummary != null) {
            Spacer(Modifier.height(8.dp))
            Text(task.resultSummary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun VerificationCard(verification: ai.dika.dai.core.Verification?, task: TaskState) {
    val trailing: (@Composable () -> Unit)? = if (verification != null) {
        {
            StatusPill(
                if (verification.verified) "Verified" else "Unverified",
                if (verification.verified) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
            )
        }
    } else {
        null
    }
    SectionCard(title = "Verification", trailing = trailing) {
        if (verification == null) {
            Text(
                "Evidence appears here after D.A.I checks the screen against the expected outcome.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        Text(
            verification.note.ifBlank { if (verification.verified) "The outcome was observed on screen." else "No confirming evidence was found." },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (verification.evidence.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            verification.evidence.take(6).forEach { line ->
                Text("• $line", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "confidence ${(verification.confidence * 100).toInt()}% · task ${task.status.label().lowercase()}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
// AGENT_CARDS
