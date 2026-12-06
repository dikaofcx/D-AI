package ai.dika.dai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.core.TaskStatus
import ai.dika.dai.core.isActive
import ai.dika.dai.core.label
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.DaiTextField
import ai.dika.dai.ui.components.SectionCard
import ai.dika.dai.ui.components.StateMessage
import ai.dika.dai.ui.components.StateTone
import ai.dika.dai.ui.components.StatusPill
import ai.dika.dai.ui.components.statusColor
import ai.dika.dai.ui.theme.CardCorner

private data class Destination(val route: String, val title: String, val caption: String, val icon: ImageVector)

private val destinations = listOf(
    Destination("providers", "Providers", "Keys & endpoints", Icons.Filled.Lock),
    Destination("models", "Models", "Choose intelligence", Icons.Filled.Build),
    Destination("browser", "Browser", "Navigate & read", Icons.Filled.Search),
    Destination("vision", "Screen Vision", "Read what you see", Icons.Filled.Info),
    Destination("translation", "Translation", "Any language", Icons.Filled.Send),
    Destination("automation", "Automation", "Device actions", Icons.Filled.PlayArrow),
    Destination("workflows", "Workflows", "Replay routines", Icons.Filled.List),
    Destination("memory", "Memory", "What D.A.I knows", Icons.Filled.Star),
    Destination("history", "History", "Every task", Icons.Filled.DateRange),
    Destination("settings", "Settings", "Privacy & behavior", Icons.Filled.Settings),
)

@Composable
fun HomeScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val agent by vm.agent.collectAsStateWithLifecycle()
    val caps by vm.capabilities.collectAsStateWithLifecycle()
    var instruction by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { BrandBlock() }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatusPill(
                    if (caps.accessibility) "Accessibility on" else "Accessibility off",
                    if (caps.accessibility) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    Modifier.weight(1f),
                )
                StatusPill(
                    if (caps.internet) "Online" else "Offline",
                    if (caps.internet) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                )
            }
        }
        item {
            SectionCard(title = "Start a task") {
                Text(
                    "Describe an outcome. D.A.I plans it, shows each step, and verifies before claiming success.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                DaiTextField(
                    value = instruction,
                    onValueChange = { instruction = it },
                    label = "What should D.A.I do?",
                    placeholder = "Open Wi-Fi settings and check the connection",
                    singleLine = false,
                    minLines = 2,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            vm.startTask(instruction)
                            instruction = ""
                            onOpen("agent")
                        },
                        enabled = instruction.isNotBlank() && !agent.running,
                    ) { Text("Start") }
                    OutlinedButton(onClick = { onOpen("agent") }) { Text("Workspace") }
                }
                if (agent.needsSetup) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "A provider, model and API key are required before D.A.I can think.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        item { AgentSummary(vm, agent, onOpen) }
        item {
            Text("Tools", style = MaterialTheme.typography.titleMedium)
        }
        items(destinations.chunked(2).size) { rowIndex ->
            val row = destinations.chunked(2)[rowIndex]
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { destination ->
                    Tile(destination, Modifier.weight(1f)) { onOpen(destination.route) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item {
            Text(
                "D.A.I works only through your screen and your permissions. It cannot bypass system prompts, CAPTCHAs or app protections.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun BrandBlock() {
    Column {
        Text(
            "D.A.I",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            "Dika Artificial Intelligence",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondary),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                "On-device keys · verified actions",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun AgentSummary(
    vm: AppViewModel,
    agent: ai.dika.dai.agent.AgentController.UiState,
    onOpen: (String) -> Unit,
) {
    val task = agent.task
    if (task == null) {
        SectionCard(title = "Last run") {
            Text(
                "No task yet. Your runs, steps and verification evidence appear here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    SectionCard(
        title = "Current task",
        trailing = { StatusPill(task.status.label(), statusColor(task.status)) },
    ) {
        Text(task.instruction, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
        Spacer(Modifier.height(6.dp))
        Text(
            "${task.steps.count { it.status == ai.dika.dai.core.StepStatus.Succeeded }}/${task.steps.size} steps · ${agent.events.size} events",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (agent.error != null) {
            Spacer(Modifier.height(10.dp))
            StateMessage(
                "Run stopped",
                agent.error,
                StateTone.Error,
                actionLabel = "Open workspace",
                onAction = { onOpen("agent") },
            )
        } else if (task.status.isActive()) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { if (agent.paused) vm.resumeTask() else vm.pauseTask() }) {
                    Text(if (agent.paused) "Resume" else "Pause")
                }
                OutlinedButton(onClick = { vm.stopTask() }) { Text("Stop") }
            }
        }
    }
}

@Composable
private fun Tile(destination: Destination, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(CardCorner))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(CardCorner))
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                destination.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(destination.title, style = MaterialTheme.typography.titleMedium)
        Text(
            destination.caption,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
// SUMMARY_TILE
