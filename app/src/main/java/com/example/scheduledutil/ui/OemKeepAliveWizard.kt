package com.example.scheduledutil.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

enum class OemKeepAlivePhase {
    Hidden,
    Overview,
    FinishConfirm,
    Done
}

@Composable
fun OemKeepAliveWizard(
    phase: OemKeepAlivePhase,
    onPhaseChange: (OemKeepAlivePhase) -> Unit,
    onDismissSession: () -> Unit,
    onBeginExternalFlow: () -> Unit,
    onOpenAutoStart: () -> Unit,
    onOpenBatteryWhitelist: () -> Unit,
    onMarkCompleted: () -> Unit
) {
    when (phase) {
        OemKeepAlivePhase.Overview -> {
            AlertDialog(
                onDismissRequest = onDismissSession,
                icon = {
                    Icon(
                        Icons.Outlined.Power,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("荣耀/华为后台保活") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "点下方按钮将直接跳转系统页面，依次完成两项即可。",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        FilledTonalButton(
                            onClick = {
                                onBeginExternalFlow()
                                onPhaseChange(OemKeepAlivePhase.Hidden)
                                onOpenAutoStart()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Power, contentDescription = null)
                            Text("1. 设置自启动")
                        }
                        FilledTonalButton(
                            onClick = {
                                onBeginExternalFlow()
                                onPhaseChange(OemKeepAlivePhase.Hidden)
                                onOpenBatteryWhitelist()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.BatteryChargingFull, contentDescription = null)
                            Text("2. 设置电池白名单")
                        }
                        OutlinedButton(
                            onClick = { onPhaseChange(OemKeepAlivePhase.FinishConfirm) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("已完成两项设置")
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = onDismissSession) {
                        Text("稍后再说")
                    }
                }
            )
        }

        OemKeepAlivePhase.FinishConfirm -> {
            AlertDialog(
                onDismissRequest = { onPhaseChange(OemKeepAlivePhase.Overview) },
                title = { Text("确认已完成？") },
                text = {
                    Text(
                        "若你已在系统中打开自启动并关闭电池优化，点「已完成」即可。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onMarkCompleted()
                            onPhaseChange(OemKeepAlivePhase.Done)
                        }
                    ) {
                        Text("已完成")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onPhaseChange(OemKeepAlivePhase.Overview) }) {
                        Text("返回")
                    }
                }
            )
        }

        else -> Unit
    }
}
