package ai.dika.dai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.core.ModelConfig
import ai.dika.dai.core.ProviderConfig
import ai.dika.dai.core.label
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@Composable
fun ModelsScreen(vm: AppViewModel, onOpenProviders: () -> Unit) {
    val models by vm.models.collectAsStateWithLifecycle()
    val providers by vm.providers.collectAsStateWithLifecycle()
    val keys by vm.keyPresence.collectAsStateWithLifecycle()
    val results by vm.testResults.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }

    val grouped = providers.map { provider -> provider to models.filter { it.providerId == provider.id } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                "Models",
                "One model handles planning and verification. Enable alternatives and pick a default.",
                trailing = { OutlinedButton(onClick = { adding = true }) { Text("Add") } },
            )
        }
        items(grouped.size) { index ->
            val (provider, providerModels) = grouped[index]
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        provider.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        if (keys[provider.id] == true) "Ready" else "Key needed",
                        if (keys[provider.id] == true) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                    )
                }
                if (providerModels.isEmpty()) {
                    Text(
                        "No models for this provider yet.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                providerModels.forEach { model ->
                    ModelRow(
                        model = model,
                        isDefault = settings.defaultModelId == model.id,
                        testResult = results[model.id],
                        onToggle = { vm.toggleModel(model) },
                        onTest = { vm.testModel(model.id) },
                        onDefault = { vm.setDefaultModel(model.id) },
                        onDelete = { vm.deleteModel(model) },
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        if (providers.isEmpty()) {
            item {
                StateMessage(
                    "No providers",
                    "Providers load when the app starts. Reopen D.A.I or clear app data to reseed them.",
                    StateTone.Warning,
                    actionLabel = "Providers",
                    onAction = onOpenProviders,
                )
            }
        }
        if (models.isEmpty() && providers.isNotEmpty()) {
            item {
                StateMessage(
                    "No models",
                    "Add a model id that your provider serves, then enable it.",
                    actionLabel = "Add a model",
                    onAction = { adding = true },
                )
            }
        }
        item {
            Text(
                "Test connection sends a single short prompt. That request may be billed by your provider.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (adding) {
        AddModelDialog(
            providers = providers,
            onDismiss = { adding = false },
            onAdd = { providerId, id, name ->
                vm.addModel(providerId, id, name)
                adding = false
            },
        )
    }
}

@Composable
private fun ModelRow(
    model: ModelConfig,
    isDefault: Boolean,
    testResult: String?,
    onToggle: () -> Unit,
    onTest: () -> Unit,
    onDefault: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(model.displayName, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        model.id,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isDefault) {
                    OutlineChip("Default", color = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(6.dp))
                }
                Switch(checked = model.enabled, onCheckedChange = { onToggle() })
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (model.vision) OutlineChip("Vision")
                if (model.toolCalling) OutlineChip("Tools")
                val ctx = model.contextWindow ?: 0
                if (ctx > 0) {
                    OutlineChip("${ctx / 1000}k ctx", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onTest) { Text("Test") }
                TextButton(onClick = onDefault, enabled = !isDefault) { Text("Default") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
            if (testResult != null) {
                Text(
                    testResult,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        testResult.startsWith("Failed") -> MaterialTheme.colorScheme.error
                        testResult == "Testing…" -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.secondary
                    },
                )
            }
        }
    }
}

@Composable
private fun AddModelDialog(
    providers: List<ProviderConfig>,
    onDismiss: () -> Unit,
    onAdd: (String, String, String) -> Unit,
) {
    var selected by remember { mutableStateOf(providers.firstOrNull()?.id ?: "") }
    var id by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add model") },
        text = {
            Column {
                Text("Provider", style = MaterialTheme.typography.labelSmall)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(vertical = 6.dp),
                ) {
                    providers.take(3).forEach { provider ->
                        FilterChip(
                            selected = selected == provider.id,
                            onClick = { selected = provider.id },
                            label = { Text(provider.displayName.take(12)) },
                        )
                    }
                }
                providers.drop(3).forEach { provider ->
                    FilterChip(
                        selected = selected == provider.id,
                        onClick = { selected = provider.id },
                        label = { Text(provider.displayName.take(12)) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                DaiTextField(id, { id = it }, "Model id", placeholder = "gpt-4o-mini")
                Spacer(Modifier.height(8.dp))
                DaiTextField(name, { name = it }, "Label (optional)", placeholder = "Fast planner")
                Spacer(Modifier.height(8.dp))
                Text(
                    "The id must be exactly what the provider expects.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(selected, id, name) },
                enabled = id.isNotBlank() && selected.isNotBlank(),
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
