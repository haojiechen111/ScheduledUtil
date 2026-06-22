package com.example.scheduledutil.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scheduledutil.help.ScreenshotAuthHelper

enum class StartupPermissionPhase {
    Hidden,
    Overview,
    Done
}

@Composable
fun StartupPermissionFlow(
    accessibilityConnected: Boolean,
    screenshotReady: Boolean,
    phase: StartupPermissionPhase,
    onPhaseChange: (StartupPermissionPhase) -> Unit,
    onDismissSession: () -> Unit,
    onStartSetup: () -> Unit
) {
    if (phase != StartupPermissionPhase.Overview) return

    val needsAccessibility = !accessibilityConnected
    val needsScreenshot = !screenshotReady && ScreenshotAuthHelper.isRequiredOnDevice()

    AlertDialog(
        onDismissRequest = onDismissSession,
        icon = {
            Icon(
                Icons.Outlined.Accessibility,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("使用前请完成权限设置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "点「开始设置」后将直接跳转到系统页面，无需在列表里翻找应用。",
                    style = MaterialTheme.typography.bodyMedium
                )
                PermissionStatusRow(
                    icon = Icons.Outlined.Accessibility,
                    label = "无障碍服务",
                    detail = if (needsAccessibility) {
                        "将直达 ScheduledUtil 开关页"
                    } else {
                        "已就绪"
                    },
                    ready = accessibilityConnected,
                    required = true
                )
                PermissionStatusRow(
                    icon = Icons.Outlined.Screenshot,
                    label = "截图授权",
                    detail = when {
                        screenshotReady -> "已就绪"
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                            "无障碍完成后可选授权"
                        else -> "无障碍完成后继续授权"
                    },
                    ready = screenshotReady,
                    required = ScreenshotAuthHelper.isRequiredOnDevice()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onPhaseChange(StartupPermissionPhase.Hidden)
                    onStartSetup()
                }
            ) {
                Text("开始设置")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissSession) {
                Text("稍后再说")
            }
        }
    )
}

@Composable
private fun PermissionStatusRow(
    icon: ImageVector,
    label: String,
    detail: String,
    ready: Boolean,
    required: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (ready) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline
            }
        )
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    when {
                        ready -> "已就绪"
                        required -> "待设置"
                        else -> "可选"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (ready) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
