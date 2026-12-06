package ai.dika.dai.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.dika.dai.ui.AppViewModel
import ai.dika.dai.ui.components.*

private val languages = listOf(
    "en" to "English", "id" to "Indonesian", "es" to "Spanish", "fr" to "French",
    "de" to "German", "pt" to "Portuguese", "it" to "Italian", "hi" to "Hindi",
    "ja" to "Japanese", "ko" to "Korean", "zh" to "Chinese", "ar" to "Arabic",
    "ru" to "Russian", "tr" to "Turkish",
)

@Composable
fun TranslationScreen(vm: AppViewModel) {
    val models by vm.models.collectAsStateWithLifecycle()
    val working by vm.working.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current

    var input by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("en") }
    var modelId by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val enabledModels = models.filter { it.enabled }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("Translation", "Translates with the model you choose. Text is sent only to that provider.")
        if (message != null) {
            StateMessage("Note", message ?: "", StateTone.Warning, actionLabel = "Dismiss", onAction = vm::clearMessage)
        }
        SectionCard(title = "Text") {
            DaiTextField(
                input,
                { input = it },
                "What should be translated?",
                singleLine = false,
                minLines = 4,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "${input.length} characters",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SectionCard(title = "Translate into") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                languages.forEach { (code, name) ->
                    FilterChip(
                        selected = target == code,
                        onClick = { target = code },
                        label = { Text(name) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Model", style = MaterialTheme.typography.labelSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                enabledModels.forEach { model ->
                    FilterChip(
                        selected = modelId == model.id,
                        onClick = { modelId = if (modelId == model.id) null else model.id },
                        label = { Text(model.displayName) },
                    )
                }
                if (enabledModels.isEmpty()) {
                    Text(
                        "No model is enabled. Add one in Models.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (modelId == null) "Auto: the first enabled model" else "Using the selected model",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    error = null
                    result = null
                    vm.translate(input, target, modelId) { translated ->
                        result = translated
                    }
                },
                enabled = working == null && input.isNotBlank() && enabledModels.isNotEmpty(),
            ) { Text(if (working != null) "Translating…" else "Translate") }
            OutlinedButton(onClick = { input = ""; result = null }) { Text("Clear") }
        }
        if (working != null) {
            LoadingState("Waiting for the model…")
        }
        if (error != null) {
            StateMessage("Translation failed", error ?: "", StateTone.Error)
        }
        if (result != null) {
            SectionCard(title = "Result", trailing = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(result ?: ""))
                }) { Text("Copy") }
            }) {
                Text(result ?: "", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${target.uppercase()} · model output is not proofread",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (result == null && working == null) {
            StateMessage(
                "No translation yet",
                "Paste or type text above, pick a language, then translate. D.A.I does not cache the text.",
            )
        }
    }
}
