package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.local.ExecutionEventEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskHistoryEntity
import com.example.data.local.WorkflowEntity
import com.example.permissions.DevicePermissionsState
import com.example.security.DaiPreferences
import com.example.security.ThemeMode
import com.example.ui.components.DAIBottomSheet
import com.example.ui.components.DAIButton
import com.example.ui.components.DAICard
import com.example.ui.components.DAIFloatingPillChip
import com.example.ui.components.DAIModal
import com.example.ui.components.DAIProgressIndicator
import com.example.ui.components.DAITaskCard
import com.example.ui.components.DAITextField
import com.example.ui.components.DaiButtonStyle
import com.example.ui.components.LocalDockBottomPadding
import com.example.ui.theme.DaiAmber
import com.example.ui.theme.DaiEmerald
import com.example.update.AppUpdateUiState
import com.example.update.GitHubAppUpdater
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(
    permissions: DevicePermissionsState,
    preferences: DaiPreferences,
    overlayRunning: Boolean,
    onToggleOverlay: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOverlayLogoAlphaChange: (Float) -> Unit,
    onOverlayLogoVisibleChange: (Boolean) -> Unit,
    onResetOverlayWindowSize: () -> Unit,
    onEmergencyStop: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = LocalDockBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Automation & Overlay", style = MaterialTheme.typography.headlineMedium)
            Text(
                "Manage stealth permissions, floating orb logo visibility, window sizing, and emergency stop.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Floating Assistant Overlay", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    if (overlayRunning) "Floating orb is active (${preferences.overlayWidthDp}×${preferences.overlayHeightDp}dp). Drag bottom-right corner to resize."
                    else "Launch the resizable floating panel to control D.A.I from any app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DAIButton(
                        text = if (overlayRunning) "Stop Overlay" else "Launch Overlay",
                        onClick = onToggleOverlay,
                        icon = Icons.Rounded.Layers,
                        modifier = Modifier.weight(1f),
                        testTag = "automation_toggle_overlay_button"
                    )
                    DAIButton(
                        text = "Emergency Stop",
                        onClick = onEmergencyStop,
                        style = DaiButtonStyle.DESTRUCTIVE,
                        modifier = Modifier.weight(1f),
                        testTag = "automation_emergency_stop"
                    )
                }
            }
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Floating Orb Appearance", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show Orb Logo", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (preferences.overlayLogoVisible) "Orb emblem is visible on screen."
                            else "Stealth hidden mode: tiny ghost touch-handle only (tap corner or notification to restore).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.overlayLogoVisible,
                        onCheckedChange = onOverlayLogoVisibleChange,
                        modifier = Modifier.testTag("automation_orb_logo_visible_switch")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Orb Logo Brightness / Opacity: ${(preferences.overlayLogoAlpha * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = preferences.overlayLogoAlpha,
                    onValueChange = onOverlayLogoAlphaChange,
                    valueRange = 0.10f..1.0f,
                    modifier = Modifier.testTag("automation_orb_alpha_slider")
                )
                Spacer(Modifier.height(4.dp))
                DAIButton(
                    text = "Reset Floating Window Size (${preferences.overlayWidthDp}×${preferences.overlayHeightDp}dp)",
                    onClick = onResetOverlayWindowSize,
                    style = DaiButtonStyle.OUTLINE,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "automation_reset_overlay_size_button"
                )
            }
        }

        item {
            PermissionStatusCard(
                title = "Display Over Other Apps",
                granted = permissions.overlayGranted,
                detail = "Required for WindowManager floating orb & panel.",
                actionLabel = "Open Overlay Settings",
                onAction = onOpenOverlaySettings
            )
        }
        item {
            PermissionStatusCard(
                title = "Accessibility & Stealth Vision",
                granted = permissions.accessibilityEnabled,
                detail = "Enables UI tree inspection, human touch gestures, and silent Android 11+ screen capture without any Share Screen or MediaProjection indicator.",
                actionLabel = "Open Accessibility Settings",
                onAction = onOpenAccessibilitySettings
            )
        }
    }
}

@Composable
private fun PermissionStatusCard(
    title: String,
    granted: Boolean,
    detail: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    DAICard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                if (granted) "GRANTED" else "REQUIRED",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) DaiEmerald else MaterialTheme.colorScheme.error
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        DAIButton(text = actionLabel, onClick = onAction, style = DaiButtonStyle.TONAL, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun WorkflowsScreen(
    workflows: List<WorkflowEntity>,
    onRunWorkflow: (WorkflowEntity) -> Unit,
    onSaveWorkflow: (String, String, String, String) -> Unit,
    onDeleteWorkflow: (String) -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var steps by remember { mutableStateOf("OBSERVE_SCREEN,SUMMARIZE_CONTEXT") }
        var perms by remember { mutableStateOf("ACCESSIBILITY") }

        DAIBottomSheet(title = "New Reusable Workflow", onDismiss = { showCreate = false }) {
            DAITextField(value = name, onValueChange = { name = it }, label = "Workflow Name", testTag = "workflow_name_input")
            Spacer(Modifier.height(8.dp))
            DAITextField(value = desc, onValueChange = { desc = it }, label = "Description", singleLine = false)
            Spacer(Modifier.height(8.dp))
            DAITextField(value = steps, onValueChange = { steps = it }, label = "Steps (comma-separated)")
            Spacer(Modifier.height(8.dp))
            DAITextField(value = perms, onValueChange = { perms = it }, label = "Required Permissions (ACCESSIBILITY, OVERLAY, CAPTURE)")
            Spacer(Modifier.height(12.dp))
            DAIButton(
                text = "Save Workflow",
                onClick = {
                    onSaveWorkflow(name, desc, steps, perms)
                    showCreate = false
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "workflow_save_button"
            )
        }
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
                    Text("Workflows", style = MaterialTheme.typography.headlineMedium)
                    Text("Validated reusable task sequences.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DAIButton(text = "New", onClick = { showCreate = true }, icon = Icons.Rounded.Add, testTag = "new_workflow_button")
            }
        }

        if (workflows.isEmpty()) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("No workflows saved", style = MaterialTheme.typography.titleSmall)
                }
            }
        } else {
            items(workflows, key = { it.id }) { wf ->
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(wf.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Requires: ${wf.requiredPermissionsCsv.ifBlank { "None" }} • v${wf.version}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteWorkflow(wf.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete workflow")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(wf.description, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    DAIButton(
                        text = "Validate & Run",
                        onClick = { onRunWorkflow(wf) },
                        icon = Icons.Rounded.PlayArrow,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "run_workflow_${wf.id}"
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryScreen(
    entries: List<MemoryEntity>,
    searchQuery: String,
    retentionDays: Int,
    onSearchChange: (String) -> Unit,
    onAddMemory: (String, String, String) -> Unit,
    onDeleteMemory: (String) -> Unit,
    onPruneRetention: () -> Unit,
    onClearAll: () -> Unit
) {
    var showAdd by remember { mutableStateOf(false) }

    if (showAdd) {
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        DAIBottomSheet(title = "Add Approved Memory", onDismiss = { showAdd = false }) {
            DAITextField(value = title, onValueChange = { title = it }, label = "Title")
            Spacer(Modifier.height(8.dp))
            DAITextField(value = content, onValueChange = { content = it }, label = "Content", singleLine = false, maxLines = 4)
            Spacer(Modifier.height(12.dp))
            DAIButton(
                text = "Save Memory",
                onClick = {
                    onAddMemory("USER_PREFERENCE", title, content)
                    showAdd = false
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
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
                    Text("Memory", style = MaterialTheme.typography.headlineMedium)
                    Text("Retention policy: $retentionDays days. Screenshots are never saved.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DAIButton(text = "Add", onClick = { showAdd = true }, icon = Icons.Rounded.Add, testTag = "add_memory_button")
            }
        }

        item {
            DAITextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                label = "Search memory entries",
                testTag = "memory_search_input"
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DAIButton(text = "Prune Expired", onClick = onPruneRetention, style = DaiButtonStyle.TONAL, modifier = Modifier.weight(1f))
                DAIButton(text = "Clear All", onClick = onClearAll, style = DaiButtonStyle.OUTLINE, modifier = Modifier.weight(1f))
            }
        }

        if (entries.isEmpty()) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("Memory is empty", style = MaterialTheme.typography.titleSmall)
                    Text("Approved preferences and verified task summaries appear here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            items(entries, key = { it.id }) { mem ->
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mem.title, style = MaterialTheme.typography.titleSmall)
                            Text(mem.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { onDeleteMemory(mem.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete memory entry")
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(mem.content, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun HistoryScreen(
    history: List<TaskHistoryEntity>,
    events: List<ExecutionEventEntity>,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRerun: (String) -> Unit
) {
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
                    Text("Execution History", style = MaterialTheme.typography.headlineMedium)
                    Text("All secrets are automatically redacted from logs.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (history.isNotEmpty()) {
                    DAIButton(text = "Clear", onClick = onClearHistory, style = DaiButtonStyle.OUTLINE)
                }
            }
        }

        if (history.isEmpty()) {
            item {
                DAICard(modifier = Modifier.fillMaxWidth()) {
                    Text("No execution history yet", style = MaterialTheme.typography.titleSmall)
                }
            }
        } else {
            items(history, key = { it.id }) { item ->
                DAITaskCard(
                    item = item,
                    onDelete = { onDeleteHistory(item.id) },
                    onRerun = { onRerun(item.instruction) }
                )
            }
        }

        if (events.isNotEmpty()) {
            item { Text("Recent Bridge & Event Audit", style = MaterialTheme.typography.titleMedium) }
            items(events.take(20), key = { it.id }) { ev ->
                Text(
                    "[${ev.eventType}] ${ev.detail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: DaiPreferences,
    runtimeEngineLabel: String,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    notificationGranted: Boolean = true,
    onRefreshPermissions: () -> Unit = {},
    onThemeChange: (ThemeMode) -> Unit,
    onSendScreenshotsChange: (Boolean) -> Unit,
    onConfirmHighImpactChange: (Boolean) -> Unit,
    onReducedMotionChange: (Boolean) -> Unit,
    onRetentionDaysChange: (Int) -> Unit,
    onGithubRepoChange: (String) -> Unit = {},
    onAutoCheckUpdatesChange: (Boolean) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onDownloadAndInstallUpdate: () -> Unit = {},
    onInstallDownloadedApk: () -> Unit = {},
    onWipeVault: () -> Unit
) {
    var confirmWipe by remember { mutableStateOf(false) }
    var repoDraft by remember(preferences.githubRepoSlug) { mutableStateOf(preferences.githubRepoSlug) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }
    if (confirmWipe) {
        DAIModal(
            title = "Wipe Encrypted Credential Vault?",
            body = "This deletes all Keystore-encrypted API keys from this device.",
            confirmLabel = "Wipe Keys",
            dismissLabel = "Cancel",
            onConfirm = {
                onWipeVault()
                confirmWipe = false
            },
            onDismiss = { confirmWipe = false },
            isDestructive = true
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = LocalDockBottomPadding.current),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Text("D.A.I — Dika Artificial Intelligence", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth(), reducedMotion = preferences.reducedMotion) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        DAIFloatingPillChip(
                            label = mode.name,
                            selected = preferences.themeMode == mode,
                            onClick = { onThemeChange(mode) },
                            reducedMotion = preferences.reducedMotion,
                            testTag = "theme_pill_${mode.name}"
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Reduced Motion", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = preferences.reducedMotion, onCheckedChange = onReducedMotionChange)
                }
            }
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Security & Screen Privacy", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Send Screenshots to Vision Models", style = MaterialTheme.typography.bodyMedium)
                        Text("When off, only extracted text/accessibility metadata is sent.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = preferences.sendScreenshotsToVisionModels,
                        onCheckedChange = onSendScreenshotsChange,
                        modifier = Modifier.testTag("settings_vision_screenshots_switch")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("High-Impact Confirmation Gate", style = MaterialTheme.typography.bodyMedium)
                        Text("Require approval before messaging, purchases, or account edits.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = preferences.confirmHighImpactActions, onCheckedChange = onConfirmHighImpactChange)
                }
                Spacer(Modifier.height(10.dp))
                Text("Memory Retention: ${preferences.memoryRetentionDays} days", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = preferences.memoryRetentionDays.toFloat(),
                    onValueChange = { onRetentionDaysChange(it.roundToInt()) },
                    valueRange = 1f..90f
                )
            }
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth(), reducedMotion = preferences.reducedMotion) {
                Text("App Version & Auto-Update (GitHub Releases)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • ${BuildConfig.RELEASE_CHANNEL}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("settings_installed_version_label")
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Package: ${BuildConfig.APPLICATION_ID}\nCommit: ${BuildConfig.GIT_COMMIT_SHA} • Built: ${BuildConfig.BUILD_DATE_UTC}\nNotes: ${BuildConfig.RELEASE_SUMMARY}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DAITextField(
                        value = repoDraft,
                        onValueChange = { repoDraft = it },
                        label = "GitHub Repository (owner/repo)",
                        placeholder = "dikacodefx/D-AI",
                        modifier = Modifier.weight(1f),
                        testTag = "settings_github_repo_input"
                    )
                    DAIButton(
                        text = "Save",
                        onClick = { onGithubRepoChange(repoDraft) },
                        style = DaiButtonStyle.TONAL,
                        enabled = repoDraft.trim() != preferences.githubRepoSlug &&
                            GitHubAppUpdater.isValidRepoSlug(repoDraft),
                        reducedMotion = preferences.reducedMotion,
                        testTag = "settings_github_repo_save_button"
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-check GitHub Releases on startup", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Silently check for newer signed APKs when D.A.I starts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.autoCheckUpdates,
                        onCheckedChange = onAutoCheckUpdatesChange,
                        modifier = Modifier.testTag("settings_auto_update_switch")
                    )
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
                    Spacer(Modifier.height(8.dp))
                    DAIButton(
                        text = "Allow Update Notifications",
                        onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        style = DaiButtonStyle.TONAL,
                        icon = Icons.Rounded.NotificationsActive,
                        reducedMotion = preferences.reducedMotion,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "settings_update_notification_permission_button"
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = updateState.error ?: updateState.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (updateState.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (updateState.isChecking || updateState.isDownloading || updateState.isInstalling) {
                    Spacer(Modifier.height(8.dp))
                    DAIProgressIndicator(
                        progress = if (updateState.isDownloading) updateState.downloadProgress / 100f else null,
                        reducedMotion = preferences.reducedMotion
                    )
                }
                updateState.latestRelease?.let { release ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "${release.releaseName} (${release.tagName})" +
                            (release.apkAsset?.let { " • ${it.name} (${GitHubAppUpdater.formatBytes(it.sizeBytes)})" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (release.body.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = release.body.trim(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                updateState.signatureWarning?.let { warning ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = DaiAmber
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DAIButton(
                        text = if (updateState.isChecking) "Checking..." else "Check Now",
                        onClick = onCheckForUpdates,
                        style = DaiButtonStyle.TONAL,
                        icon = Icons.Rounded.Refresh,
                        enabled = !updateState.isChecking && !updateState.isDownloading && !updateState.isInstalling,
                        reducedMotion = preferences.reducedMotion,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_update_check_button"
                    )
                    val downloadedReady = updateState.downloadedApkPath != null
                    val canTriggerAction = downloadedReady ||
                        (updateState.latestRelease?.apkAsset != null && !updateState.isDownloading)
                    val installButtonText = when {
                        updateState.isInstalling -> "Installing..."
                        updateState.isDownloading -> "Downloading ${updateState.downloadProgress}%"
                        downloadedReady && updateState.needsUnknownSourcesPermission -> "Grant Install Permission"
                        downloadedReady -> "Install Downloaded APK"
                        updateState.isUpdateAvailable -> "Download & Install APK"
                        else -> "Re-download Release APK"
                    }
                    DAIButton(
                        text = installButtonText,
                        onClick = {
                            if (downloadedReady) onInstallDownloadedApk() else onDownloadAndInstallUpdate()
                        },
                        icon = Icons.Rounded.SystemUpdate,
                        enabled = canTriggerAction && !updateState.isChecking && !updateState.isInstalling,
                        reducedMotion = preferences.reducedMotion,
                        modifier = Modifier.weight(1f),
                        testTag = "settings_update_install_button"
                    )
                }
            }
        }

        item {
            DAICard(modifier = Modifier.fillMaxWidth()) {
                Text("Bridge & Diagnostics", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Core Bridge: $runtimeEngineLabel", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                DAIButton(
                    text = "Wipe Encrypted API Key Vault",
                    onClick = { confirmWipe = true },
                    style = DaiButtonStyle.DESTRUCTIVE,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "settings_wipe_vault_button"
                )
            }
        }
    }
}
