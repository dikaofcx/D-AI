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
import ai.dika.dai.core.MemoryKind
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@Composable
fun MemoryScreen(vm: AppViewModel) {
    val memories by vm.memories.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var kindFilter by remember { mutableStateOf<MemoryKind?>(null) }
    var adding by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }

    val filtered = memories.filter { record ->
        (kindFilter == null || record.kind == kindFilter) &&
            (query.isBlank() || record.key.contains(query, true) || record.value.contains(query, true))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                "Memory",
                "Durable notes the planner can recall. Nothing leaves this device unless a task sends it to your model.",
                trailing = {
                    OutlinedButton(onClick = { adding = true }) { Text("Add") }
                },
            )
        }
        item {
            SectionCard(title = "Recall") {
                Text(
                    "Relevant records are included in the planner prompt for a task. Memory stays on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                DaiTextField(query, { query = it }, "Search memory", singleLine = true)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = kindFilter == null, onClick = { kindFilter = null }, label = { Text("All") })
                    MemoryKind.entries.forEach { kind ->
                        FilterChip(
                            selected = kindFilter == kind,
                            onClick = { kindFilter = if (kindFilter == kind) null else kind },
                            label = { Text(kind.name) },
                        )
                    }
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                StateMessage(
                    if (memories.isEmpty()) "Memory is empty" else "No matches",
                    if (memories.isEmpty()) {
                        "Facts, preferences and lessons the agent records — plus anything you add here — show up in this list."
                    } else {
                        "No memory matches this search and filter."
                    },
                    actionLabel = if (memories.isEmpty()) "Add a memory" else null,
                    onAction = if (memories.isEmpty()) ({ adding = true }) else null,
                )
            }
        }
        items(filtered, key = { it.id }) { record ->
            SectionCard(
                title = record.key,
                trailing = { OutlineChip(record.kind.name) },
            ) {
                Text(record.value, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "importance ${record.importance} · ${relativeTime(record.updatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { vm.deleteMemory(record.id) }) { Text("Forget") }
                }
            }
        }
        if (memories.isNotEmpty()) {
            item {
                OutlinedButton(onClick = { clearing = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Clear all memory")
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }

    if (adding) {
        AddMemoryDialog(
            onDismiss = { adding = false },
            onAdd = { key, value, kind ->
                vm.addMemory(key, value, kind)
                adding = false
            },
        )
    }

    if (clearing) {
        AlertDialog(
            onDismissRequest = { clearing = false },
            title = { Text("Clear all memory?") },
            text = { Text("Every saved fact, preference and lesson is deleted. Task history is kept separately.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearMemories()
                    clearing = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { clearing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AddMemoryDialog(onDismiss: () -> Unit, onAdd: (String, String, MemoryKind) -> Unit) {
    var key by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(MemoryKind.Fact) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add memory") },
        text = {
            Column {
                DaiTextField(key, { key = it }, "Key", placeholder = "Preferred language")
                Spacer(Modifier.height(8.dp))
                DaiTextField(value, { value = it }, "Value", singleLine = false, minLines = 2)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MemoryKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = { kind = option },
                            label = { Text(option.name) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(key, value, kind) },
                enabled = key.isNotBlank() && value.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
