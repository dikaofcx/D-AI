package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.permissions.DevicePermissionsState
import com.example.ui.components.DAIButton
import com.example.ui.components.DAICard
import com.example.ui.components.DaiButtonStyle
import com.example.ui.theme.DaiEmerald

@Composable
fun OnboardingScreen(
    permissions: DevicePermissionsState,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onFinish: () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn() + slideInVertically { -24 }
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_onboarding_orb),
                    contentDescription = "D.A.I neural core emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(164.dp)
                        .clip(CircleShape)
                )
            }

            Spacer(Modifier.height(20.dp))
            Text("D.A.I", style = MaterialTheme.typography.displaySmall)
            Text(
                "Dika Artificial Intelligence",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Autonomous Android assistant with transparent screen understanding, multi-provider AI routing, and explicit user safety gates.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(24.dp))

            PermissionOnboardingRow(
                icon = Icons.Rounded.Layers,
                title = "Floating Assistant Overlay",
                rationale = "Displays the compact orb and emergency stop panel over other apps.",
                granted = permissions.overlayGranted,
                actionLabel = "Allow Overlay",
                onAction = onOpenOverlaySettings,
                testTag = "onboarding_overlay_btn"
            )
            Spacer(Modifier.height(12.dp))
            PermissionOnboardingRow(
                icon = Icons.Rounded.AccessibilityNew,
                title = "Accessibility Service",
                rationale = "Reads visible UI structure and performs authorized taps or scrolls. Protected fields are excluded.",
                granted = permissions.accessibilityEnabled,
                actionLabel = "Enable Service",
                onAction = onOpenAccessibilitySettings,
                testTag = "onboarding_accessibility_btn"
            )
            Spacer(Modifier.height(12.dp))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PermissionOnboardingRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Execution Notifications",
                    rationale = "Provides persistent Pause, Resume, and Emergency Stop controls while tasks run.",
                    granted = permissions.notificationGranted,
                    actionLabel = "Grant",
                    onAction = { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    testTag = "onboarding_notification_btn"
                )
                Spacer(Modifier.height(12.dp))
            }

            DAICard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Privacy & Boundaries", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "• High-impact actions (messages, purchases, account changes) always ask confirmation.\n" +
                        "• Screenshots are never sent unless you opt in.\n" +
                        "• API keys are encrypted with Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(24.dp))

            DAIButton(
                text = "Enter D.A.I Workspace",
                onClick = onFinish,
                style = DaiButtonStyle.PRIMARY,
                modifier = Modifier.fillMaxWidth(),
                testTag = "onboarding_continue_button"
            )
        }
    }
}

@Composable
private fun PermissionOnboardingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    rationale: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    testTag: String
) {
    DAICard(modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stackActionBelow = maxWidth < 360.dp
            if (stackActionBelow) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (granted) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "Granted",
                                tint = DaiEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Text(
                        rationale,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!granted) {
                        DAIButton(
                            text = actionLabel,
                            onClick = onAction,
                            style = DaiButtonStyle.TONAL,
                            modifier = Modifier.fillMaxWidth(),
                            testTag = testTag
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleSmall)
                            if (granted) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Granted",
                                    tint = DaiEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            rationale,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!granted) {
                        DAIButton(
                            text = actionLabel,
                            onClick = onAction,
                            style = DaiButtonStyle.TONAL,
                            testTag = testTag
                        )
                    }
                }
            }
        }
    }
}
