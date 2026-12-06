package ai.dika.dai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.core.TaskState
import ai.dika.dai.core.label
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@Composable
fun HistoryScreen(vm: AppViewModel, onOpenAgent: () -> Unit) {
    val history by vm.history.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf<TaskState?>(null) }
    var clearing by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                "History",
                "Every task is kept locally with its steps and evidence. Nothing is uploaded.",
                trailing = {
                    if (history.isNotEmpty()) {
                        TextButton(onClick = { clearing = true }) { Text("Clear") }
                    }
                },
            )
        }
        if (history.isEmpty()) {
            item {
                StateMessage(
                    "No tasks yet",
                    "Ask D.A.I to do something in the agent workspace and the run will be recorded here.",
                    actionLabel = "Open agent",
                    onAction = onOpenAgent,
                )
            }
        }
        items(history, key = { it.taskId }) { task ->
            SectionCard(
                title = task.instruction.take(70).ifBlank { "Untitled task" },
                trailing = { StatusPill(task.status.label(), statusColor(task.status)) },
            ) {
                Text(
                    "${task.steps.size} steps · ${relativeTime(task.updatedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                task.resultSummary?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
                task.lastError?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(6.dp))
                Row {
                    TextButton(onClick = {
                        vm.startTask(task.instruction)
                        onOpenAgent()
                    }) { Text("Run again") }
                    TextButton(onClick = { saving = task }) { Text("Save workflow") }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${task.steps.count { it.status == ai.dika.dai.core.StepStatus.Succeeded }}/${task.steps.size} ok",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }

    saving?.let { task ->
        var name by remember { mutableStateOf(task.instruction.take(40)) }
        AlertDialog(
            onDismissRequest = { saving = null },
            title = { Text("Save as workflow") },
            text = {
                Column {
                    Text("The plan is saved with its expected outcomes so you can replay it.")
                    Spacer(Modifier.height(10.dp))
                    DaiTextField(name, { name = it }, "Workflow name")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.saveWorkflowFromTask(task, name)
                        saving = null
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saving = null }) { Text("Cancel") } },
        )
    }

    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Clear task history?") },
            text = { Text("All past runs, steps and evidence are deleted from this device. Workflows and memory stay.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearHistory()
                    clearing = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel") } },
        )
    }
}
