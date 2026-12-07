package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bridge.TaskStatus
import com.example.data.local.ProviderEntity
import com.example.data.local.TaskHistoryEntity
import com.example.ui.theme.BodyFontFamily
import com.example.ui.theme.DaiAmber
import com.example.ui.theme.DaiCoralRed
import com.example.ui.theme.DaiEmerald
import com.example.ui.theme.DaiMotion

val LocalDockBottomPadding = compositionLocalOf { 16.dp }

data class FloatingDockTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

enum class DaiButtonStyle {
    PRIMARY,
    TONAL,
    OUTLINE,
    DESTRUCTIVE
}

fun Modifier.daiPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    reducedMotion: Boolean = false
): Modifier = composed {
    if (reducedMotion || !enabled) {
        this
    } else {
        val isPressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (isPressed) 0.95f else 1f,
            animationSpec = DaiMotion.floatSpec(
                dampingRatio = DaiMotion.PRESS_DAMPING,
                stiffness = DaiMotion.PRESS_STIFFNESS
            ),
            label = "dai_press_scale"
        )
        graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
}

@Composable
fun DAIButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: DaiButtonStyle = DaiButtonStyle.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    reducedMotion: Boolean = false,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val enabledScale by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.985f,
        animationSpec = DaiMotion.floatSpec(
            dampingRatio = DaiMotion.STATE_DAMPING,
            stiffness = DaiMotion.STATE_STIFFNESS,
            reducedMotion = reducedMotion
        ),
        label = "button_enabled_scale"
    )
    val taggedMod = (if (testTag != null) modifier.testTag(testTag) else modifier)
        .minimumInteractiveComponentSize()
        .graphicsLayer {
            scaleX = enabledScale
            scaleY = enabledScale
        }
        .daiPressScale(interactionSource, enabled = enabled, reducedMotion = reducedMotion)

    val content: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    // Apple / iOS floating capsule pill geometry with subtle specular hairline border
    val shape = RoundedCornerShape(50)
    val padding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
    val glassBorder = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.06f))
    )

    when (style) {
        DaiButtonStyle.PRIMARY -> Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            contentPadding = padding,
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 4.dp,
                pressedElevation = 1.dp,
                disabledElevation = 0.dp
            ),
            border = if (enabled) BorderStroke(1.dp, glassBorder) else null,
            modifier = taggedMod
        ) { content() }
        DaiButtonStyle.TONAL -> FilledTonalButton(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            contentPadding = padding,
            elevation = ButtonDefaults.filledTonalButtonElevation(
                defaultElevation = 2.dp,
                pressedElevation = 0.dp
            ),
            border = if (enabled) {
                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
            } else null,
            modifier = taggedMod
        ) { content() }
        DaiButtonStyle.OUTLINE -> OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            contentPadding = padding,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            modifier = taggedMod
        ) { content() }
        DaiButtonStyle.DESTRUCTIVE -> Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = shape,
            contentPadding = padding,
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = 4.dp,
                pressedElevation = 1.dp,
                disabledElevation = 0.dp
            ),
            border = if (enabled) BorderStroke(1.dp, glassBorder) else null,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            ),
            modifier = taggedMod
        ) { content() }
    }
}

@Composable
fun DAIFloatingPillChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    reducedMotion: Boolean = false,
    testTag: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = DaiMotion.colorSpec(reducedMotion),
        label = "chip_bg"
    )
    val contentTint by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = DaiMotion.colorSpec(reducedMotion),
        label = "chip_tint"
    )
    val topBorderAlpha by animateFloatAsState(
        targetValue = if (selected) 0.72f else 0.16f,
        animationSpec = DaiMotion.floatSpec(
            dampingRatio = DaiMotion.STATE_DAMPING,
            stiffness = DaiMotion.STATE_STIFFNESS,
            reducedMotion = reducedMotion
        ),
        label = "chip_border_alpha"
    )
    val selectionScale by animateFloatAsState(
        targetValue = if (selected && !reducedMotion) 1.03f else 1f,
        animationSpec = DaiMotion.floatSpec(
            dampingRatio = DaiMotion.PRESS_DAMPING,
            stiffness = DaiMotion.PRESS_STIFFNESS,
            reducedMotion = reducedMotion
        ),
        label = "chip_selection_scale"
    )
    val borderBrush = Brush.verticalGradient(
        listOf(
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = topBorderAlpha) else Color.White.copy(alpha = topBorderAlpha),
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    )
    val mod = (if (testTag != null) modifier.testTag(testTag) else modifier)
        .minimumInteractiveComponentSize()
        .graphicsLayer {
            scaleX = selectionScale
            scaleY = selectionScale
        }
        .daiPressScale(interactionSource, enabled = true, reducedMotion = reducedMotion)

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(50),
        color = bgColor,
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, borderBrush),
        modifier = mod
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DAICard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    reducedMotion: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val animatedContainerColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = DaiMotion.colorSpec(reducedMotion),
        label = "card_container_color"
    )
    val animatedBorderColor by animateColorAsState(
        targetValue = borderColor,
        animationSpec = DaiMotion.colorSpec(reducedMotion),
        label = "card_border_color"
    )
    val sizeMod = if (reducedMotion) {
        modifier
    } else {
        modifier.animateContentSize(
            animationSpec = DaiMotion.intSizeSpec(
                dampingRatio = DaiMotion.PANEL_ENTER_DAMPING,
                stiffness = DaiMotion.PANEL_ENTER_STIFFNESS
            )
        )
    }
    val cardMod = if (onClick != null) {
        sizeMod
            .daiPressScale(interactionSource, enabled = true, reducedMotion = reducedMotion)
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
    } else {
        sizeMod
    }
    Surface(
        modifier = cardMod,
        shape = MaterialTheme.shapes.medium,
        color = animatedContainerColor,
        border = BorderStroke(1.dp, animatedBorderColor),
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
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    testTag: String? = null
) {
    var revealSecret by remember { mutableStateOf(false) }
    val fieldMod = (if (testTag != null) modifier.testTag(testTag) else modifier).fillMaxWidth()

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, style = MaterialTheme.typography.bodyMedium) }
        } else null,
        singleLine = singleLine,
        maxLines = maxLines,
        isError = isError,
        supportingText = if (!supportingText.isNullOrBlank()) {
            { Text(supportingText, style = MaterialTheme.typography.bodySmall) }
        } else null,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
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
        animationSpec = DaiMotion.colorSpec(reducedMotion),
        label = "status_color"
    )
    val isActive = status in setOf(TaskStatus.EXECUTING, TaskStatus.OBSERVING, TaskStatus.PLANNING)
    val pillScale by animateFloatAsState(
        targetValue = if (isActive && !reducedMotion) 1.04f else 1f,
        animationSpec = DaiMotion.floatSpec(
            dampingRatio = DaiMotion.PRESS_DAMPING,
            stiffness = DaiMotion.PRESS_STIFFNESS,
            reducedMotion = reducedMotion
        ),
        label = "status_pill_scale"
    )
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
        modifier = modifier.graphicsLayer {
            scaleX = pillScale
            scaleY = pillScale
        },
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
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false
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
        val animatedProgress by animateFloatAsState(
            targetValue = progress.coerceIn(0f, 1f),
            animationSpec = DaiMotion.floatSpec(
                dampingRatio = DaiMotion.PANEL_EXIT_DAMPING,
                stiffness = DaiMotion.STATE_STIFFNESS,
                reducedMotion = reducedMotion
            ),
            label = "dai_progress_glide"
        )
        LinearProgressIndicator(
            progress = { animatedProgress },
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
    isTesting: Boolean = false,
    modelSection: (@Composable () -> Unit)? = null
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
        if (modelSection != null) {
            Spacer(Modifier.height(10.dp))
            modelSection()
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
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    1.dp,
                    if (item.status == "COMPLETED") DaiEmerald.copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            ) {
                Text(
                    item.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.status == "COMPLETED") DaiEmerald else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onRerun != null) {
                TextButton(onClick = onRerun) { Text("Run Again", maxLines = 1) }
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
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            DAIButton(
                text = confirmLabel,
                onClick = onConfirm,
                style = if (isDestructive) DaiButtonStyle.DESTRUCTIVE else DaiButtonStyle.PRIMARY,
                testTag = "modal_confirm_button"
            )
        },
        dismissButton = {
            DAIButton(
                text = dismissLabel,
                onClick = onDismiss,
                style = DaiButtonStyle.OUTLINE,
                testTag = "modal_dismiss_button"
            )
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
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DAIFloatingPanel(
    status: TaskStatus,
    subtitle: String,
    isPaused: Boolean,
    onPauseResume: () -> Unit,
    onEmergencyStop: () -> Unit,
    onOpenSystemOverlay: () -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false
) {
    val panelBorderColor = when {
        isPaused || status == TaskStatus.AWAITING_CONFIRMATION -> DaiAmber.copy(alpha = 0.55f)
        status == TaskStatus.FAILED || status == TaskStatus.CANCELLED -> DaiCoralRed.copy(alpha = 0.5f)
        status == TaskStatus.COMPLETED -> DaiEmerald.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
    }
    DAICard(
        modifier = modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        borderColor = panelBorderColor,
        reducedMotion = reducedMotion
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DAIStatusIndicator(label = status.name, status = status, reducedMotion = reducedMotion)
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
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DAIButton(
                text = if (isPaused) "Resume" else "Pause",
                onClick = onPauseResume,
                style = DaiButtonStyle.TONAL,
                icon = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                enabled = status in setOf(TaskStatus.EXECUTING, TaskStatus.PLANNING, TaskStatus.OBSERVING, TaskStatus.PAUSED),
                reducedMotion = reducedMotion,
                modifier = Modifier.weight(1f),
                testTag = "floating_panel_pause_resume"
            )
            DAIButton(
                text = "Emergency Stop",
                onClick = onEmergencyStop,
                style = DaiButtonStyle.DESTRUCTIVE,
                icon = Icons.Rounded.Stop,
                reducedMotion = reducedMotion,
                modifier = Modifier.weight(1f),
                testTag = "floating_panel_emergency_stop"
            )
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onOpenSystemOverlay,
            shape = RoundedCornerShape(50),
            modifier = Modifier.align(Alignment.End).testTag("launch_system_overlay_button")
        ) {
            Text("Manage System Floating Overlay", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun DaiFloatingPillDock(
    tabs: List<FloatingDockTab>,
    currentRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        val showLabels = maxWidth >= 330.dp
        val isCompact = maxWidth < 370.dp
        val pillHeight = if (showLabels) 54.dp else 50.dp

        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(34.dp),
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f),
            tonalElevation = 6.dp,
            shadowElevation = 14.dp,
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f),
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)
                    )
                )
            )
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isCompact) 6.dp else 8.dp, vertical = 6.dp)
            ) {
                val tabCount = tabs.size.coerceAtLeast(1)
                val slotWidth = maxWidth / tabCount
                val selectedIndex = tabs.indexOfFirst { it.route == currentRoute }
                val safeIndex = selectedIndex.coerceAtLeast(0)

                val indicatorOffset by animateDpAsState(
                    targetValue = slotWidth * safeIndex,
                    animationSpec = DaiMotion.dpSpec(
                        dampingRatio = DaiMotion.DOCK_DAMPING,
                        stiffness = DaiMotion.DOCK_STIFFNESS,
                        reducedMotion = reducedMotion
                    ),
                    label = "dock_capsule_offset"
                )
                val indicatorAlpha by animateFloatAsState(
                    targetValue = if (selectedIndex >= 0) 1f else 0f,
                    animationSpec = DaiMotion.floatSpec(
                        dampingRatio = DaiMotion.PANEL_EXIT_DAMPING,
                        stiffness = DaiMotion.STATE_STIFFNESS,
                        reducedMotion = reducedMotion
                    ),
                    label = "dock_capsule_alpha"
                )
                val indicatorScale by animateFloatAsState(
                    targetValue = if (selectedIndex >= 0) 1f else 0.86f,
                    animationSpec = DaiMotion.floatSpec(
                        dampingRatio = DaiMotion.DOCK_DAMPING,
                        stiffness = DaiMotion.DOCK_STIFFNESS,
                        reducedMotion = reducedMotion
                    ),
                    label = "dock_capsule_scale"
                )

                // Gliding Apple-style capsule pill behind the active tab
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(slotWidth)
                        .height(pillHeight)
                        .padding(horizontal = 2.dp)
                        .graphicsLayer {
                            alpha = indicatorAlpha
                            scaleX = indicatorScale
                            scaleY = indicatorScale
                        }
                        .clip(RoundedCornerShape(27.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                    Color.White.copy(alpha = 0.08f)
                                )
                            ),
                            shape = RoundedCornerShape(27.dp)
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(pillHeight),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        val contentTint by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = DaiMotion.colorSpec(reducedMotion),
                            label = "dock_pill_tint"
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected && !reducedMotion) 1.12f else 1f,
                            animationSpec = DaiMotion.floatSpec(
                                dampingRatio = DaiMotion.PRESS_DAMPING,
                                stiffness = DaiMotion.PRESS_STIFFNESS,
                                reducedMotion = reducedMotion
                            ),
                            label = "dock_icon_scale"
                        )

                        val interactionSource = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .minimumInteractiveComponentSize()
                                .daiPressScale(interactionSource, enabled = true, reducedMotion = reducedMotion)
                                .clip(RoundedCornerShape(27.dp))
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = ripple(bounded = true, color = MaterialTheme.colorScheme.primary),
                                    onClick = { onSelect(tab.route) }
                                )
                                .padding(horizontal = 4.dp, vertical = if (showLabels) 6.dp else 10.dp)
                                .testTag("nav_tab_${tab.route}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label,
                                    tint = contentTint,
                                    modifier = Modifier
                                        .size(if (showLabels) 21.dp else 23.dp)
                                        .graphicsLayer {
                                            scaleX = iconScale
                                            scaleY = iconScale
                                        }
                                )
                                if (showLabels) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = tab.label,
                                        fontFamily = BodyFontFamily,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        fontSize = if (isCompact) 10.sp else 10.5.sp,
                                        lineHeight = 12.sp,
                                        color = contentTint,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

