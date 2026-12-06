package ai.dika.dai.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.agent.ScreenCaptureService
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

@Composable
fun VisionScreen(vm: AppViewModel) {
    val caps by vm.capabilities.collectAsStateWithLifecycle()
    val observation by vm.screenObservation.collectAsStateWithLifecycle()
    val busy by vm.screenBusy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            runCatching { ScreenCaptureService.start(context, result.resultCode, data) }
                .onFailure { error = it.message ?: "Screen capture could not start." }
                .onSuccess { vm.refreshCapabilities() }
        } else {
            error = "Screen capture was not approved."
        }
    }

    fun requestCapture() {
        error = null
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        captureLauncher.launch(manager.createScreenCaptureIntent())
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                "Screen Vision",
                "D.A.I reads the accessibility tree first. Pixels are captured only with your explicit consent.",
                trailing = { StatusPill(if (caps.capture) "Capturing" else "Idle", if (caps.capture) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
        if (error != null) {
            item { StateMessage("Capture stopped", error ?: "", StateTone.Error) }
        }
        item {
            SectionCard(title = "Sources") {
                CapabilityLine(
                    "Accessibility tree",
                    caps.accessibility,
                    "Rich labels and bounds — no screenshots.",
                ) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                CapabilityLine(
                    "MediaProjection pixels",
                    caps.capture,
                    "Used only when the tree is empty, then OCR runs locally.",
                ) { requestCapture() }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.readScreen() }, enabled = !busy) {
                    Text(if (busy) "Reading…" else "Read screen now")
                }
                OutlinedButton(onClick = { requestCapture() }, enabled = !caps.capture) { Text("Allow capture") }
                if (caps.capture) {
                    TextButton(onClick = {
                        ScreenCaptureService.stop(context)
                        vm.refreshCapabilities()
                    }) { Text("Stop capture") }
                }
            }
        }
        if (busy) {
            item { LoadingState("Collecting the screen…") }
        }
        val current = observation
        if (current == null) {
            item {
                StateMessage(
                    "Nothing read yet",
                    "Read the screen to see what D.A.I can perceive. Limitations are always listed — nothing is guessed.",
                )
            }
        } else {
            item {
                SectionCard(
                    title = current.windowTitle?.takeIf { it.isNotBlank() } ?: current.packageName ?: "Current screen",
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            current.sourceTypes.forEach { OutlineChip(it) }
                        }
                    },
                ) {
                    InfoRow("Package", current.packageName ?: "unavailable")
                    InfoRow("Text items", "${current.texts.size}")
                    InfoRow("Captured", relativeTime(current.timestamp))
                    if (current.displayWidth > 0) {
                        InfoRow("Display", "${current.displayWidth} × ${current.displayHeight}")
                    }
                }
            }
            if (current.texts.isNotEmpty()) {
                item { Text("Visible text", style = MaterialTheme.typography.titleMedium) }
                items(current.texts.take(60)) { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            item.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        item.bounds?.let {
                            Text(
                                "${it.left},${it.top}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                item {
                    StateMessage(
                        "No readable text",
                        "This app may block accessibility or show only images. Nothing was extracted or invented.",
                        StateTone.Warning,
                    )
                }
            }
            if (current.limitations.isNotEmpty()) {
                item {
                    SectionCard(title = "Limitations") {
                        current.limitations.forEach { line ->
                            Text("• $line", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun CapabilityLine(title: String, ok: Boolean, body: String, onEnable: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusPill(if (ok) "On" else "Off", if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(body, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!ok) TextButton(onClick = onEnable) { Text("Enable") }
    }
}
