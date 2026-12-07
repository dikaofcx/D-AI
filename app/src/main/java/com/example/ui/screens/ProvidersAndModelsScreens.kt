package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ModelEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.ProviderType
import com.example.data.local.TaskCategory
import com.example.ui.components.DAIBottomSheet
import com.example.ui.components.DAIButton
import com.example.ui.components.DAICard
import com.example.ui.components.DAIFloatingPillChip
import com.example.ui.components.DAIProviderCard
import com.example.ui.components.DAITextField
import com.example.ui.components.DaiButtonStyle
import com.example.ui.components.LocalDockBottomPadding
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProvidersScreen(
    providers: List<ProviderEntity>,
    testingProviderId: String?,
    onToggleProvider: (ProviderEntity, Boolean) -> Unit,
    onTestProvider: (ProviderEntity) -> Unit,
    onSaveProvider: (ProviderEntity, String?) -> Unit,
    onDeleteProvider: (String) -> Unit
) {
    var editingProvider by remember { mutableStateOf<ProviderEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    if (showEditor) {
        ProviderEditorSheet(
            initial = editingProvider,
            onDismiss = { showEditor = false },
            onSave = { entity, apiKey ->
                onSaveProvider(entity, apiKey)
                showEditor = false
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = LocalDockBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI Providers", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Keys are encrypted with Android Keystore and never logged.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DAIButton(
                    text = "Add",
                    onClick = {
                        editingProvider = null
                        showEditor = true
                    },
                    icon = Icons.Rounded.Add,
                    testTag = "add_provider_button"
                )
            }
        }

        if (providers.isEmpty()) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("No providers configured", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text("Tap Add to configure Gemini, OpenAI, Anthropic, OpenRouter, or a local endpoint.", style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            items(providers, key = { it.id }) { provider ->
                DAIProviderCard(
                    provider = provider,
                    onToggleEnabled = { onToggleProvider(provider, it) },
                    onTestConnection = { onTestProvider(provider) },
                    onEdit = {
                        editingProvider = provider
                        showEditor = true
                    },
                    onDelete = { onDeleteProvider(provider.id) },
                    isTesting = testingProviderId == provider.id
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditorSheet(
    initial: ProviderEntity?,
    onDismiss: () -> Unit,
    onSave: (ProviderEntity, String?) -> Unit
) {
    var selectedType by remember {
        mutableStateOf(
            runCatching { ProviderType.valueOf(initial?.providerType ?: ProviderType.GEMINI.name) }
                .getOrDefault(ProviderType.GEMINI)
        )
    }
    var displayName by remember { mutableStateOf(initial?.displayName ?: selectedType.label) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: selectedType.defaultBaseUrl) }
    var endpointPath by remember { mutableStateOf(initial?.endpointPath ?: selectedType.defaultPath) }
    var apiKey by remember { mutableStateOf("") }
    var timeoutSec by remember { mutableStateOf((initial?.timeoutSeconds ?: 30).toString()) }
    var urlError by remember { mutableStateOf<String?>(null) }

    DAIBottomSheet(
        title = if (initial == null) "Add AI Provider" else "Edit ${initial.displayName}",
        onDismiss = onDismiss
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ProviderType.entries.forEach { type ->
                DAIFloatingPillChip(
                    label = type.label,
                    selected = selectedType == type,
                    onClick = {
                        selectedType = type
                        if (initial == null) {
                            displayName = type.label
                            baseUrl = type.defaultBaseUrl
                            endpointPath = type.defaultPath
                        }
                    }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        DAITextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = "Display Name",
            testTag = "provider_name_input"
        )
        Spacer(Modifier.height(8.dp))
        DAITextField(
            value = baseUrl,
            onValueChange = {
                baseUrl = it
                urlError = null
            },
            label = "Base URL",
            isError = urlError != null,
            supportingText = urlError,
            testTag = "provider_url_input"
        )
        Spacer(Modifier.height(8.dp))
        DAITextField(
            value = endpointPath,
            onValueChange = { endpointPath = it },
            label = "Endpoint Path",
            testTag = "provider_path_input"
        )
        Spacer(Modifier.height(8.dp))
        DAITextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = if (initial == null || initial.maskedKeyHint.isBlank()) "API Key" else "API Key (leave blank to keep ${initial.maskedKeyHint})",
            placeholder = if (selectedType == ProviderType.LOCAL) "Optional for local runtime" else "Enter secret key",
            isSecret = true,
            testTag = "provider_key_input"
        )
        Spacer(Modifier.height(8.dp))
        DAITextField(
            value = timeoutSec,
            onValueChange = { timeoutSec = it.filter { ch -> ch.isDigit() } },
            label = "Timeout (seconds)"
        )
        Spacer(Modifier.height(14.dp))
        DAIButton(
            text = "Save Provider",
            onClick = {
                val trimmedUrl = baseUrl.trim()
                if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
                    urlError = "URL must start with http:// or https://"
                    return@DAIButton
                }
                val id = initial?.id ?: "prov_${UUID.randomUUID().toString().take(8)}"
                val entity = ProviderEntity(
                    id = id,
                    displayName = displayName.trim().ifBlank { selectedType.label },
                    providerType = selectedType.name,
                    baseUrl = trimmedUrl,
                    endpointPath = endpointPath.trim().ifBlank { selectedType.defaultPath },
                    secretRef = initial?.secretRef ?: "secret_$id",
                    maskedKeyHint = initial?.maskedKeyHint.orEmpty(),
                    timeoutSeconds = timeoutSec.toIntOrNull()?.coerceIn(5, 120) ?: 30,
                    enabled = initial?.enabled ?: true,
                    lastTestStatus = initial?.lastTestStatus ?: "Untested",
                    lastTestMessage = initial?.lastTestMessage.orEmpty()
                )
                onSave(entity, apiKey.takeIf { it.isNotBlank() })
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = "save_provider_button"
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelsScreen(
    models: List<ModelEntity>,
    providers: List<ProviderEntity>,
    onActivateModel: (ModelEntity) -> Unit,
    onSaveModel: (ModelEntity) -> Unit,
    onDeleteModel: (String) -> Unit
) {
    var showAddSheet by remember { mutableStateOf(false) }

    if (showAddSheet && providers.isNotEmpty()) {
        ModelEditorSheet(
            providers = providers,
            onDismiss = { showAddSheet = false },
            onSave = {
                onSaveModel(it)
                showAddSheet = false
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = LocalDockBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Models & Routing", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Assign active models per task category with capability flags.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DAIButton(
                    text = "Add Model",
                    onClick = { showAddSheet = true },
                    icon = Icons.Rounded.Add,
                    enabled = providers.isNotEmpty(),
                    testTag = "add_model_button"
                )
            }
        }

        items(models, key = { it.id }) { model ->
            val providerName = providers.firstOrNull { it.id == model.providerId }?.displayName ?: "Unknown Provider"
            val categoryLabel = runCatching { TaskCategory.valueOf(model.defaultTaskCategory).label }
                .getOrDefault(model.defaultTaskCategory)
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(model.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${model.modelName} • $providerName",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onDeleteModel(model.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete model")
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DAIFloatingPillChip(label = categoryLabel, selected = true, onClick = {})
                    if (model.supportsVision) DAIFloatingPillChip(label = "Vision", selected = false, onClick = {})
                    if (model.supportsToolCalling) DAIFloatingPillChip(label = "Tools", selected = false, onClick = {})
                }
                Spacer(Modifier.height(8.dp))
                DAIButton(
                    text = if (model.isActiveForCategory) "Active for $categoryLabel" else "Set Active",
                    onClick = { onActivateModel(model) },
                    style = if (model.isActiveForCategory) DaiButtonStyle.PRIMARY else DaiButtonStyle.TONAL,
                    icon = if (model.isActiveForCategory) Icons.Rounded.Check else null,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "activate_model_${model.id}"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelEditorSheet(
    providers: List<ProviderEntity>,
    onDismiss: () -> Unit,
    onSave: (ModelEntity) -> Unit
) {
    var selectedProviderId by remember { mutableStateOf(providers.first().id) }
    var modelName by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var supportsVision by remember { mutableStateOf(true) }
    var supportsTools by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf(TaskCategory.GENERAL_REASONING) }

    DAIBottomSheet(title = "Add Model", onDismiss = onDismiss) {
        Text("Provider", style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            providers.forEach { p ->
                DAIFloatingPillChip(
                    label = p.displayName,
                    selected = selectedProviderId == p.id,
                    onClick = { selectedProviderId = p.id }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        DAITextField(value = modelName, onValueChange = { modelName = it }, label = "Model ID (e.g., gemini-2.5-flash)")
        Spacer(Modifier.height(8.dp))
        DAITextField(value = displayName, onValueChange = { displayName = it }, label = "Display Name")
        Spacer(Modifier.height(8.dp))
        Text("Default Routing Category", style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TaskCategory.entries.forEach { cat ->
                DAIFloatingPillChip(
                    label = cat.label,
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vision Support", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = supportsVision, onCheckedChange = { supportsVision = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tool Calling", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = supportsTools, onCheckedChange = { supportsTools = it })
        }
        Spacer(Modifier.height(12.dp))
        DAIButton(
            text = "Save Model",
            onClick = {
                if (modelName.isNotBlank()) {
                    onSave(
                        ModelEntity(
                            id = "mod_${UUID.randomUUID().toString().take(8)}",
                            providerId = selectedProviderId,
                            modelName = modelName.trim(),
                            displayName = displayName.trim().ifBlank { modelName.trim() },
                            supportsVision = supportsVision,
                            supportsToolCalling = supportsTools,
                            defaultTaskCategory = selectedCategory.name,
                            isActiveForCategory = true
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}
