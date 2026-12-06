package ai.dika.dai.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.BuildConfig
import ai.dika.dai.data.prefs.ThemeMode
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val caps by vm.capabilities.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { vm.refreshCapabilities() }

    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(
                "Settings",
                "Local-first. Keys never leave this device except to the provider you chose.",
                trailing = { OutlinedButton(onClick = { vm.refreshCapabilities() }) { Text("Refresh") } },
            )
        }
        item {
            SectionCard(title = "Appearance") {
                Text("Theme", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.theme == mode,
                            onClick = { vm.setTheme(mode) },
                            label = { Text(mode.name) },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                ToggleRow(
                    "Reduced motion",
                    "Removes the few animations D.A.I uses.",
                    settings.reducedMotion,
                ) { vm.setReducedMotion(it) }
            }
        }
        item {
            SectionCard(title = "Agent") {
                ToggleRow(
                    "Floating control",
                    "Show a pause/stop pill over other apps while a task runs.",
                    settings.overlayEnabled,
                ) { vm.setOverlay(it) }
                ToggleRow(
                    "Confirm high-impact actions",
                    "Sending, purchasing, deleting or changing system settings always asks first.",
                    settings.requireConfirmationForHighRisk,
                ) { vm.setConfirmHighRisk(it) }
                ToggleRow(
                    "Read the screen automatically",
                    "Observe before each step instead of asking the model to request it.",
                    settings.autoReadScreen,
                ) { vm.setAutoRead(it) }
                Spacer(Modifier.height(10.dp))
                Text("Maximum steps: ${settings.maxSteps}", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = settings.maxSteps.toFloat(),
                    onValueChange = { vm.setMaxSteps(it.toInt().coerceIn(3, 24)) },
                    valueRange = 3f..24f,
                    steps = 20,
                )
                Text(
                    "A run stops at this limit instead of looping forever.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = "Permissions") {
                CapabilityRow(
                    "Accessibility service",
                    if (caps.accessibility) "On — D.A.I can read and act on the screen." else "Off — required for taps, typing and reading apps.",
                    caps.accessibility,
                    "Open",
                ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                CapabilityRow(
                    "Display over other apps",
                    if (caps.overlay) "On — the floating control can appear." else "Off — needed for the floating pause/stop pill.",
                    caps.overlay,
                    "Open",
                ) {
                    open(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}"),
                        ),
                    )
                }
                CapabilityRow(
                    "Notifications",
                    if (caps.notifications) "On — progress and confirmations are shown." else "Off — confirmations would be missed in the background.",
                    caps.notifications,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) "Allow" else "Open",
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        open(
                            Intent(
                                Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                }
                CapabilityRow(
                    "Screen capture",
                    if (caps.capture) "Active — OCR can read pixels." else "Idle — start it from Screen Vision when needed.",
                    caps.capture,
                    "Vision",
                ) { }
            }
        }
        item {
            SectionCard(title = "Data") {
                Text(
                    "API keys are stored with the Android Keystore, masked in the UI and redacted from logs. Memory, history and workflows live in a local Room database.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.clearHistory() }) { Text("Clear history") }
                    OutlinedButton(onClick = { vm.clearMemories() }) { Text("Clear memory") }
                }
            }
        }
        item {
            SectionCard(title = "About") {
                InfoRow("App", "D.A.I — Dika Artificial Intelligence")
                InfoRow("Version", BuildConfig.VERSION_NAME)
                InfoRow("Android", "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
                InfoRow("Core", "Rust agent core via JNI")
                InfoRow("Minimum", "Android 10 (API 29)")
            }
        }
        item {
            Text(
                "D.A.I will not try to get around permission prompts, CAPTCHAs, paywalls or app security. When it cannot continue, it says so.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 20.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = checked, onClick = { onChange(!checked) })
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun CapabilityRow(
    title: String,
    subtitle: String,
    ok: Boolean,
    action: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusPill(if (ok) "On" else "Off", if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action.isNotBlank()) TextButton(onClick = onAction) { Text(action) }
    }
}
