package com.example.scheduledutil.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.scheduledutil.RunLogEntry
import com.example.scheduledutil.RunLogStore

@Composable
fun ExecutionLogPanel(
    modifier: Modifier = Modifier,
    refreshKey: Int = 0
) {
    val context = LocalContext.current
    var localRefresh by remember { mutableStateOf(0) }
    val logs = remember(refreshKey, localRefresh) { RunLogStore.load(context) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("执行日志", style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(onClick = { localRefresh++ }) {
                        Text("刷新")
                    }
                    TextButton(
                        onClick = {
                            copyLogs(context, RunLogStore.exportText(context))
                            Toast.makeText(context, "日志已复制", Toast.LENGTH_SHORT).show()
                        },
                        enabled = logs.isNotEmpty()
                    ) {
                        Text("复制")
                    }
                    TextButton(
                        onClick = {
                            RunLogStore.clear(context)
                            localRefresh++
                            Toast.makeText(context, "日志已清空", Toast.LENGTH_SHORT).show()
                        },
                        enabled = logs.isNotEmpty()
                    ) {
                        Text("清空")
                    }
                }
            }

            Text(
                "保存在本机，可排查闹钟是否触发、无障碍是否连接、哪一步点击失败。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (logs.isEmpty()) {
                Text(
                    "暂无记录。保存定时并等到点后，或点「立即执行」测试，这里会出现日志。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    logs.take(80).forEach { entry ->
                        LogLine(entry)
                    }
                    if (logs.size > 80) {
                        Text(
                            "… 仅显示最近 80 条，共 ${logs.size} 条",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogLine(entry: RunLogEntry) {
    val color = when (entry.level) {
        "ERROR" -> MaterialTheme.colorScheme.error
        "WARN" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Text(
        text = entry.lineText(),
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = color
    )
}

private fun copyLogs(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("ScheduledUtil logs", text))
}
