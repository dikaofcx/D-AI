package ai.dika.dai.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.core.ActionKind
import ai.dika.dai.core.ActionSpec
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledApp(val packageName: String, val label: String)

@Composable
fun AutomationScreen(vm: AppViewModel, onOpenAgent: () -> Unit) {
    val caps by vm.capabilities.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var query by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val manager = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                manager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        InstalledApp(pkg, info.loadLabel(manager).toString())
                    }
                    .filter { it.packageName != context.packageName }
                    .distinctBy { it.packageName }
                    .sortedBy { it.label.lowercase() }
            }
        }
        loaded.onSuccess { apps = it }
        loaded.onFailure { error = it.message ?: "Apps could not be listed." }
    }

    fun run(action: ActionSpec) {
        vm.deviceAction(action) { notice = it }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                "Automation",
                "Real device actions through the accessibility service. The agent can chain these into a task.",
                trailing = { StatusPill(if (caps.accessibility) "Ready" else "Service off", if (caps.accessibility) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary) },
            )
        }
        if (error != null) {
            item { StateMessage("Could not list apps", error ?: "", StateTone.Error) }
        }
        if (notice != null) {
            item { StateMessage("Action", notice ?: "", StateTone.Success, actionLabel = "Dismiss", onAction = { notice = null }) }
        }
        item {
            SectionCard(title = "Device controls") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { run(ActionSpec(type = ActionKind.Back)) },
                        enabled = caps.accessibility,
                    ) { Text("Back") }
                    OutlinedButton(
                        onClick = { run(ActionSpec(type = ActionKind.Home)) },
                        enabled = caps.accessibility,
                    ) { Text("Home") }
                    OutlinedButton(
                        onClick = { run(ActionSpec(type = ActionKind.Scroll, direction = "forward")) },
                        enabled = caps.accessibility,
                    ) { Text("Scroll") }
                }
                if (!caps.accessibility) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Turn on the D.A.I accessibility service in Settings to use these.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
        item {
            SectionCard(title = "Describe a routine") {
                Text(
                    "Automation also runs through the agent. Describe the outcome and D.A.I will use the apps on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenAgent) { Text("Open agent workspace") }
            }
        }
        item {
            Text("Installed apps", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            DaiTextField(query, { query = it }, "Search apps", singleLine = true)
        }
        val filtered = apps
        if (filtered == null) {
            item { LoadingState("Listing launchable apps…") }
        } else {
            val visible = filtered.filter { query.isBlank() || it.label.contains(query, true) }
            if (visible.isEmpty()) {
                item {
                    StateMessage(
                        "No matching apps",
                        "None of the launchable apps match that search.",
                    )
                }
            }
            items(visible.take(80), key = { it.packageName }) { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { vm.launchApp(app.packageName) { notice = it } }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            app.label.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            app.packageName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = {
                        vm.startTask("Open ${app.label} and ")
                    }) { Text("Task") }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}
