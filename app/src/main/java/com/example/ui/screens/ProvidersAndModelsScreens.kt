package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ModelEntity
import com.example.data.local.ProviderEntity
import com.example.data.local.ProviderType
import com.example.data.local.TaskCategory
import com.example.providers.ProviderModelCatalog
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
    models: List<ModelEntity>,
    testingProviderId: String?,
    onToggleProvider: (ProviderEntity, Boolean) -> Unit,
    onTestProvider: (ProviderEntity) -> Unit,
    onSaveProvider: (ProviderEntity, String?) -> Unit,
    onDeleteProvider: (String) -> Unit,
    onActivateModel: (ModelEntity) -> Unit,
    onSaveModel: (ModelEntity) -> Unit,
    onDeleteModel: (String) -> Unit
) {
    var editingProvider by remember { mutableStateOf<ProviderEntity?>(null) }
    var showProviderEditor by remember { mutableStateOf(false) }

    var editingModel by remember { mutableStateOf<ModelEntity?>(null) }
    var modelEditorProviderId by remember { mutableStateOf<String?>(null) }
    var showModelEditor by remember { mutableStateOf(false) }

    if (showProviderEditor) {
        ProviderEditorSheet(
            initial = editingProvider,
            onDismiss = { showProviderEditor = false },
            onSave = { entity, apiKey ->
                onSaveProvider(entity, apiKey)
                showProviderEditor = false
            }
        )
    }

    if (showModelEditor && providers.isNotEmpty()) {
        ModelEditorSheet(
            providers = providers,
            initial = editingModel,
            initialProviderId = modelEditorProviderId ?: editingModel?.providerId ?: providers.first().id,
            onDismiss = {
                showModelEditor = false
                editingModel = null
                modelEditorProviderId = null
            },
            onSave = { model ->
                onSaveModel(model)
                showModelEditor = false
                editingModel = null
                modelEditorProviderId = null
            },
            onDelete = editingModel?.let { existing ->
                {
                    onDeleteModel(existing.id)
                    showModelEditor = false
                    editingModel = null
                }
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
                    Text("AI Providers & Models", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Pick active models per provider or add custom model IDs. Keys use Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DAIButton(
                    text = "Add",
                    onClick = {
                        editingProvider = null
                        showProviderEditor = true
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
                    Text(
                        "Tap Add to configure Gemini, OpenAI, Anthropic, OpenRouter, or a local endpoint.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            items(providers, key = { it.id }) { provider ->
                val providerModels = models.filter { it.providerId == provider.id }
                val activeModel = providerModels.firstOrNull { it.isActiveForCategory } ?: providerModels.firstOrNull()
                val presets = remember(provider.providerType) {
                    ProviderModelCatalog.presetsForTypeName(provider.providerType)
                }
                var pickerExpanded by remember(provider.id) { mutableStateOf(false) }

                DAIProviderCard(
                    provider = provider,
                    onToggleEnabled = { onToggleProvider(provider, it) },
                    onTestConnection = { onTestProvider(provider) },
                    onEdit = {
                        editingProvider = provider
                        showProviderEditor = true
                    },
                    onDelete = { onDeleteProvider(provider.id) },
                    isTesting = testingProviderId == provider.id,
                    modelSection = {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Model Picker",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            editingModel = null
                                            modelEditorProviderId = provider.id
                                            showModelEditor = true
                                        },
                                        modifier = Modifier.testTag("add_custom_model_${provider.id}")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Custom Model", style = MaterialTheme.typography.labelMedium)
                                    }
                                }

                                Box(modifier = Modifier.fillMaxWidth()) {
                                    Surface(
                                        onClick = { pickerExpanded = true },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("model_picker_${provider.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = activeModel?.displayName ?: "Select or add a model...",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (activeModel != null) {
                                                    val catLabel = runCatching {
                                                        TaskCategory.valueOf(activeModel.defaultTaskCategory).label
                                                    }.getOrDefault(activeModel.defaultTaskCategory)
                                                    Text(
                                                        text = "${activeModel.modelName} • $catLabel" +
                                                            if (activeModel.isActiveForCategory) " (Active)" else "",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Pick model")
                                        }
                                    }

                                    DropdownMenu(
                                        expanded = pickerExpanded,
                                        onDismissRequest = { pickerExpanded = false }
                                    ) {
                                        if (providerModels.isNotEmpty()) {
                                            providerModels.forEach { mod ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text(mod.displayName, style = MaterialTheme.typography.bodyMedium)
                                                            Text(
                                                                "${mod.modelName} • ${if (mod.supportsVision) "Vision" else "Text"}",
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    trailingIcon = {
                                                        if (mod.isActiveForCategory) {
                                                            Icon(
                                                                Icons.Rounded.Check,
                                                                contentDescription = "Active",
                                                                tint = MaterialTheme.colorScheme.primary
                                                            )
                                                        }
                                                    },
                                                    onClick = {
                                                        pickerExpanded = false
                                                        onActivateModel(mod)
                                                    }
                                                )
                                            }
                                        }

                                        val missingPresets = presets.filter { preset ->
                                            providerModels.none { it.modelName.equals(preset.modelName, ignoreCase = true) }
                                        }
                                        if (missingPresets.isNotEmpty()) {
                                            if (providerModels.isNotEmpty()) HorizontalDivider()
                                            missingPresets.forEach { preset ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Column {
                                                            Text("+ Add ${preset.displayName}", style = MaterialTheme.typography.bodyMedium)
                                                            Text(
                                                                preset.modelName,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    },
                                                    onClick = {
                                                        pickerExpanded = false
                                                        onSaveModel(
                                                            ModelEntity(
                                                                id = "mod_${UUID.randomUUID().toString().take(8)}",
                                                                providerId = provider.id,
                                                                modelName = preset.modelName,
                                                                displayName = preset.displayName,
                                                                supportsVision = preset.supportsVision,
                                                                supportsToolCalling = preset.supportsToolCalling,
                                                                contextWindowTokens = preset.contextWindowTokens,
                                                                defaultTaskCategory = preset.defaultTaskCategory.name,
                                                                isActiveForCategory = true
                                                            )
                                                        )
                                                    }
                                                )
                                            }
                                        }

                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text("Create Custom Model ID...", color = MaterialTheme.colorScheme.primary) },
                                            leadingIcon = {
                                                Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            },
                                            onClick = {
                                                pickerExpanded = false
                                                editingModel = null
                                                modelEditorProviderId = provider.id
                                                showModelEditor = true
                                            }
                                        )
                                    }
                                }

                                if (providerModels.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        providerModels.forEach { mod ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                DAIFloatingPillChip(
                                                    label = mod.displayName,
                                                    selected = mod.isActiveForCategory,
                                                    icon = if (mod.isActiveForCategory) Icons.Rounded.Check else null,
                                                    onClick = { onActivateModel(mod) },
                                                    testTag = "provider_model_chip_${mod.id}"
                                                )
                                                IconButton(
                                                    onClick = {
                                                        editingModel = mod
                                                        modelEditorProviderId = provider.id
                                                        showModelEditor = true
                                                    },
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .testTag("edit_model_${mod.id}")
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Edit,
                                                        contentDescription = "Customize ${mod.displayName}",
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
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
    var showSheet by remember { mutableStateOf(false) }
    var editingModel by remember { mutableStateOf<ModelEntity?>(null) }

    if (showSheet && providers.isNotEmpty()) {
        ModelEditorSheet(
            providers = providers,
            initial = editingModel,
            initialProviderId = editingModel?.providerId ?: providers.first().id,
            onDismiss = {
                showSheet = false
                editingModel = null
            },
            onSave = {
                onSaveModel(it)
                showSheet = false
                editingModel = null
            },
            onDelete = editingModel?.let { existing ->
                {
                    onDeleteModel(existing.id)
                    showSheet = false
                    editingModel = null
                }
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
                        "Assign active models per task category or customize any custom model.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DAIButton(
                    text = "Add Model",
                    onClick = {
                        editingModel = null
                        showSheet = true
                    },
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
                            "${model.modelName} • $providerName • ${model.contextWindowTokens / 1000}k ctx",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = {
                            editingModel = model
                            showSheet = true
                        },
                        modifier = Modifier.testTag("edit_model_card_${model.id}")
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit model")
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
fun ModelEditorSheet(
    providers: List<ProviderEntity>,
    initial: ModelEntity? = null,
    initialProviderId: String = providers.first().id,
    onDismiss: () -> Unit,
    onSave: (ModelEntity) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var selectedProviderId by remember { mutableStateOf(initial?.providerId ?: initialProviderId) }
    var modelName by remember { mutableStateOf(initial?.modelName.orEmpty()) }
    var displayName by remember { mutableStateOf(initial?.displayName.orEmpty()) }
    var contextTokensStr by remember { mutableStateOf((initial?.contextWindowTokens ?: 128_000).toString()) }
    var supportsVision by remember { mutableStateOf(initial?.supportsVision ?: true) }
    var supportsTools by remember { mutableStateOf(initial?.supportsToolCalling ?: true) }
    var makeActive by remember { mutableStateOf(initial?.isActiveForCategory ?: true) }
    var selectedCategory by remember {
        mutableStateOf(
            runCatching {
                TaskCategory.valueOf(initial?.defaultTaskCategory ?: TaskCategory.GENERAL_REASONING.name)
            }.getOrDefault(TaskCategory.GENERAL_REASONING)
        )
    }

    val currentProvider = providers.firstOrNull { it.id == selectedProviderId } ?: providers.first()
    val presets = remember(currentProvider.providerType) {
        ProviderModelCatalog.presetsForTypeName(currentProvider.providerType)
    }

    DAIBottomSheet(
        title = if (initial == null) "Add / Custom Model" else "Customize ${initial.displayName}",
        onDismiss = onDismiss
    ) {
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

        Spacer(Modifier.height(10.dp))
        Text("Quick Presets (${currentProvider.displayName})", style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(4.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEach { preset ->
                DAIFloatingPillChip(
                    label = preset.displayName,
                    selected = modelName.equals(preset.modelName, ignoreCase = true),
                    onClick = {
                        modelName = preset.modelName
                        displayName = preset.displayName
                        supportsVision = preset.supportsVision
                        supportsTools = preset.supportsToolCalling
                        contextTokensStr = preset.contextWindowTokens.toString()
                        selectedCategory = preset.defaultTaskCategory
                    }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        DAITextField(
            value = modelName,
            onValueChange = { modelName = it },
            label = "Model ID (customizable, e.g., gemini-2.5-flash, gpt-4o)",
            testTag = "model_id_input"
        )
        Spacer(Modifier.height(8.dp))
        DAITextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = "Display Name",
            testTag = "model_display_name_input"
        )
        Spacer(Modifier.height(8.dp))
        DAITextField(
            value = contextTokensStr,
            onValueChange = { contextTokensStr = it.filter { ch -> ch.isDigit() } },
            label = "Context Window Tokens"
        )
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Set Active for Category", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(checked = makeActive, onCheckedChange = { makeActive = it })
        }
        Spacer(Modifier.height(12.dp))
        DAIButton(
            text = if (initial == null) "Save & Activate Model" else "Update Model",
            onClick = {
                if (modelName.isNotBlank()) {
                    onSave(
                        ModelEntity(
                            id = initial?.id ?: "mod_${UUID.randomUUID().toString().take(8)}",
                            providerId = selectedProviderId,
                            modelName = modelName.trim(),
                            displayName = displayName.trim().ifBlank { modelName.trim() },
                            supportsVision = supportsVision,
                            supportsToolCalling = supportsTools,
                            contextWindowTokens = contextTokensStr.toIntOrNull()?.coerceIn(1024, 4_000_000) ?: 128_000,
                            defaultTaskCategory = selectedCategory.name,
                            isActiveForCategory = makeActive
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = "save_model_button"
        )
        if (onDelete != null) {
            Spacer(Modifier.height(8.dp))
            DAIButton(
                text = "Delete Model",
                onClick = onDelete,
                style = DaiButtonStyle.DESTRUCTIVE,
                modifier = Modifier.fillMaxWidth(),
                testTag = "delete_model_button"
            )
        }
    }
}
