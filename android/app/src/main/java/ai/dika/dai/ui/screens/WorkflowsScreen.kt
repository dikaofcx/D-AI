package ai.dika.dai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.core.Workflow
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@Composable
fun WorkflowsScreen(vm: AppViewModel, onOpenAgent: () -> Unit) {
    val workflows by vm.workflows.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Workflow?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                "Workflows",
                "Saved plans you can replay. Each run still asks before high-impact steps.",
                trailing = { OutlinedButton(onClick = onOpenAgent) { Text("Agent") } },
            )
        }
        if (workflows.isEmpty()) {
            item {
                StateMessage(
                    "No saved workflows",
                    "Finish a task in the agent workspace and save its plan here to reuse it.",
                    actionLabel = "Open agent",
                    onAction = onOpenAgent,
                )
            }
        }
        items(workflows, key = { it.id }) { workflow ->
            SectionCard(
                title = workflow.name,
                trailing = {
                    Text(
                        "${workflow.steps.size} steps",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            ) {
                if (workflow.description.isNotBlank()) {
                    Text(
                        workflow.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                InfoRow("Runs", "${workflow.runCount}")
                InfoRow("Last run", workflow.lastRunAt?.let { relativeTime(it) } ?: "never")
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {
                        vm.markWorkflowRun(workflow.id)
                        vm.startTask(buildInstruction(workflow))
                        onOpenAgent()
                    }) { Text("Run") }
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = {
                        expanded = if (expanded == workflow.id) null else workflow.id
                    }) { Text(if (expanded == workflow.id) "Hide steps" else "Steps") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { deleting = workflow }) { Text("Delete") }
                }
                if (expanded == workflow.id) {
                    Spacer(Modifier.height(6.dp))
                    workflow.steps.forEachIndexed { index, step ->
                        Text(
                            "${index + 1}. ${step.description.ifBlank { step.action.type.name }}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }

    deleting?.let { workflow ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete workflow?") },
            text = { Text("\"${workflow.name}\" will be removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteWorkflow(workflow.id)
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } },
        )
    }
}

private fun buildInstruction(workflow: Workflow): String = buildString {
    append("Run the saved workflow \"${workflow.name}\".")
    if (workflow.description.isNotBlank()) append(" Objective: ${workflow.description}.")
    append("\nPlanned steps:\n")
    workflow.steps.forEachIndexed { i, step ->
        append("${i + 1}. ${step.description.ifBlank { step.action.type.name }}")
        step.action.target?.takeIf { it.isNotBlank() }?.let { append(" (target: $it)") }
        append("\n")
    }
    append("Verify each step with evidence before reporting success.")
}
