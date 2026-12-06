package ai.dika.dai.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.core.ProviderConfig
import ai.dika.dai.core.label
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@Composable
fun ProvidersScreen(vm: AppViewModel, onOpenModels: () -> Unit) {
    val providers by vm.providers.collectAsStateWithLifecycle()
    val keys by vm.keyPresence.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<ProviderConfig?>(null) }
    var keyTarget by remember { mutableStateOf<ProviderConfig?>(null) }

    LaunchedEffect(providers.size) { if (providers.isNotEmpty()) vm.refreshKeyPresence() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                "Providers",
                "Keys are encrypted with the Android Keystore and are never logged or sent anywhere except the provider you select.",
                trailing = { OutlinedButton(onClick = onOpenModels) { Text("Models") } },
            )
        }
        if (message != null) {
            item {
                StateMessage("Saved", message ?: "", StateTone.Success, actionLabel = "Dismiss", onAction = vm::clearMessage)
            }
        }
        items(providers, key = { it.id }) { provider ->
            ProviderCard(
                provider = provider,
                hasKey = keys[provider.id] == true,
                modelCount = models.count { it.providerId == provider.id },
                isDefault = settings.defaultProviderId == provider.id,
                onAddKey = { keyTarget = provider },
                onRemoveKey = { vm.deleteKey(provider.id) },
                onToggle = { vm.toggleProvider(provider) },
                onEdit = { editing = provider },
                onSetDefault = { vm.setDefaultProvider(provider.id) },
            )
        }
        if (providers.isEmpty()) {
            item { LoadingState("Loading providers…") }
        }
        item {
            Text(
                "OpenAI-compatible and Custom providers let you point D.A.I at your own gateway. Local endpoints work if your device can reach them.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }
    }

    keyTarget?.let { provider ->
        KeyDialog(
            provider = provider,
            onDismiss = { keyTarget = null },
            onSave = { key ->
                vm.saveKey(provider.id, key)
                keyTarget = null
            },
        )
    }

    editing?.let { provider ->
        EditProviderDialog(
            provider = provider,
            onDismiss = { editing = null },
            onSave = { name, url ->
                vm.updateProvider(provider, name, url)
                editing = null
            },
        )
    }
}

@Composable
private fun ProviderCard(
    provider: ProviderConfig,
    hasKey: Boolean,
    modelCount: Int,
    isDefault: Boolean,
    onAddKey: () -> Unit,
    onRemoveKey: () -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onSetDefault: () -> Unit,
) {
    SectionCard(
        title = provider.displayName,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    if (hasKey) "Key saved" else "No key",
                    if (hasKey) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.width(8.dp))
                Switch(checked = provider.enabled, onCheckedChange = { onToggle() })
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlineChip(provider.kind.label())
            if (isDefault) {
                Spacer(Modifier.width(6.dp))
                OutlineChip("Default", color = MaterialTheme.colorScheme.secondary)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                "$modelCount models",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            provider.baseUrl.ifBlank { "No endpoint set" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onAddKey) { Text(if (hasKey) "Replace key" else "Add key") }
            if (hasKey) TextButton(onClick = onRemoveKey) { Text("Remove") }
            TextButton(onClick = onEdit) { Text("Endpoint") }
            TextButton(onClick = onSetDefault, enabled = !isDefault) { Text("Default") }
        }
    }
}

@Composable
private fun KeyDialog(provider: ProviderConfig, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${provider.displayName} key") },
        text = {
            Column {
                Text(
                    "Stored encrypted on this device. D.A.I sends it only to ${provider.baseUrl.ifBlank { "this provider" }}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                DaiTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = "API key",
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                )
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { visible = !visible }) { Text(if (visible) "Hide key" else "Show key") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(key) }, enabled = key.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EditProviderDialog(
    provider: ProviderConfig,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(provider.displayName) }
    var url by remember { mutableStateOf(provider.baseUrl) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit provider") },
        text = {
            Column {
                DaiTextField(name, { name = it }, "Display name")
                Spacer(Modifier.height(10.dp))
                DaiTextField(url, { url = it }, "Base URL", placeholder = "https://api.example.com/v1")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Only change the endpoint if you use a gateway or a local model server.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, url) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
