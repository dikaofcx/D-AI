package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bridge.TaskStatus
import com.example.data.local.ProviderEntity
import com.example.data.local.TaskHistoryEntity
import com.example.ui.theme.DaiAmber
import com.example.ui.theme.DaiCoralRed
import com.example.ui.theme.DaiEmerald

enum class DaiButtonStyle {
    PRIMARY,
    TONAL,
    OUTLINE,
    DESTRUCTIVE
}

@Composable
fun DAIButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: DaiButtonStyle = DaiButtonStyle.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    testTag: String? = null
) {
    val taggedMod = (if (testTag != null) modifier.testTag(testTag) else modifier)
        .minimumInteractiveComponentSize()
    val content: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val shape = RoundedCornerShape(14.dp)
    val padding = PaddingValues(horizontal = 16.dp, vertical = 11.dp)

    when (style) {
        DaiButtonStyle.PRIMARY -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            modifier = taggedMod
        ) { content() }
        DaiButtonStyle.TONAL -> FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            modifier = taggedMod
        ) { content() }
        DaiButtonStyle.OUTLINE -> OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = taggedMod
        ) { content() }
        DaiButtonStyle.DESTRUCTIVE -> Button(
            onClick = onClick,
            enabled = enabled,
            shape = shape,
            contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            ),
            modifier = taggedMod
        ) { content() }
    }
}

@Composable
fun DAICard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val cardMod = if (onClick != null) {
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    } else {
        modifier
    }
    Surface(
        modifier = cardMod,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun DAITextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isSecret: Boolean = false,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    supportingText: String? = null,
    isError: Boolean = false,
    testTag: String? = null
) {
    var revealSecret by remember { mutableStateOf(false) }
    val fieldMod = (if (testTag != null) modifier.testTag(testTag) else modifier).fillMaxWidth()

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = if (placeholder.isNotBlank()) { { Text(placeholder) } } else null,
        singleLine = singleLine,
        maxLines = maxLines,
        isError = isError,
        supportingText = if (!supportingText.isNullOrBlank()) { { Text(supportingText) } } else null,
        visualTransformation = if (isSecret && !revealSecret) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (isSecret) {
            {
                IconButton(onClick = { revealSecret = !revealSecret }) {
                    Icon(
                        imageVector = if (revealSecret) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (revealSecret) "Hide secret" else "Reveal secret"
                    )
                }
            }
        } else null,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline
        ),
        modifier = fieldMod
    )
}

@Composable
fun DAIStatusIndicator(
    label: String,
    status: TaskStatus,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val dotColor by animateColorAsState(
        targetValue = when (status) {
            TaskStatus.EXECUTING, TaskStatus.OBSERVING, TaskStatus.PLANNING -> MaterialTheme.colorScheme.primary
            TaskStatus.COMPLETED -> DaiEmerald
            TaskStatus.PAUSED, TaskStatus.AWAITING_CONFIRMATION -> DaiAmber
            TaskStatus.FAILED, TaskStatus.CANCELLED -> DaiCoralRed
            TaskStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "status_color"
    )
    val isActive = status in setOf(TaskStatus.EXECUTING, TaskStatus.OBSERVING, TaskStatus.PLANNING)
    val pulseAlpha = if (isActive && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val a by transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "pulse_alpha"
        )
        a
    } else 1f

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = dotColor.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = dotColor)
        }
    }
}

@Composable
fun DAIProgressIndicator(
    progress: Float?,
    modifier: Modifier = Modifier
) {
    if (progress == null) {
        LinearProgressIndicator(
            modifier = modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    } else {
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }
}

@Composable
fun DAIProviderCard(
    provider: ProviderEntity,
    onToggleEnabled: (Boolean) -> Unit,
    onTestConnection: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    isTesting: Boolean = false
) {
    DAICard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    provider.baseUrl,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = provider.enabled,
                onCheckedChange = onToggleEnabled,
                modifier = Modifier.testTag("provider_switch_${provider.id}")
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val statusColor = when {
                provider.lastTestStatus.contains("Connected", ignoreCase = true) -> DaiEmerald
                provider.lastTestStatus.contains("Fail", ignoreCase = true) || provider.lastTestStatus.contains("Error", ignoreCase = true) -> DaiCoralRed
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = statusColor, modifier = Modifier.size(16.dp))
            Text(
                text = if (provider.maskedKeyHint.isNotBlank()) {
                    "${provider.lastTestStatus} • Key ${provider.maskedKeyHint}"
                } else {
                    provider.lastTestStatus
                },
                style = MaterialTheme.typography.bodySmall,
                color = statusColor
            )
        }
        if (provider.lastTestMessage.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                provider.lastTestMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DAIButton(
                text = if (isTesting) "Testing..." else "Test",
                onClick = onTestConnection,
                style = DaiButtonStyle.TONAL,
                icon = Icons.Rounded.Bolt,
                enabled = !isTesting,
                modifier = Modifier.weight(1f),
                testTag = "test_provider_${provider.id}"
            )
            IconButton(
                onClick = onEdit,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("edit_provider_${provider.id}")
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit provider")
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("delete_provider_${provider.id}")
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete provider", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
fun DAITaskCard(
    item: TaskHistoryEntity,
    onDelete: (() -> Unit)? = null,
    onRerun: (() -> Unit)? = null
) {
    DAICard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.instruction,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    item.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.status == "COMPLETED") DaiEmerald else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            item.actionSummary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${item.providerName} • ${item.durationMs}ms",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (onRerun != null) {
                TextButton(onClick = onRerun) { Text("Run Again") }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete history entry")
                }
            }
        }
    }
}

@Composable
fun DAIModal(
    title: String,
    body: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            DAIButton(
                text = confirmLabel,
                onClick = onConfirm,
                style = if (isDestructive) DaiButtonStyle.DESTRUCTIVE else DaiButtonStyle.PRIMARY,
                testTag = "modal_confirm_button"
            )
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.testTag("modal_dismiss_button")) {
                Text(dismissLabel)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DAIBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
fun DAIFloatingPanel(
    status: TaskStatus,
    subtitle: String,
    isPaused: Boolean,
    onPauseResume: () -> Unit,
    onEmergencyStop: () -> Unit,
    onOpenSystemOverlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    DAICard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DAIStatusIndicator(label = status.name, status = status)
            Spacer(Modifier.width(10.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DAIButton(
                text = if (isPaused) "Resume" else "Pause",
                onClick = onPauseResume,
                style = DaiButtonStyle.TONAL,
                icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                enabled = status in setOf(TaskStatus.EXECUTING, TaskStatus.PLANNING, TaskStatus.OBSERVING, TaskStatus.PAUSED),
                modifier = Modifier.weight(1f),
                testTag = "floating_panel_pause_resume"
            )
            DAIButton(
                text = "Emergency Stop",
                onClick = onEmergencyStop,
                style = DaiButtonStyle.DESTRUCTIVE,
                icon = Icons.Rounded.Stop,
                modifier = Modifier.weight(1f),
                testTag = "floating_panel_emergency_stop"
            )
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onOpenSystemOverlay,
            modifier = Modifier.align(Alignment.End).testTag("launch_system_overlay_button")
        ) {
            Text("Manage System Floating Overlay")
        }
    }
}
