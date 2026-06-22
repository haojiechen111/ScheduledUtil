package com.example.scheduledutil.ui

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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.scheduledutil.remote.RemoteExecutionEntry
import com.example.scheduledutil.remote.RemoteExecutionLogStore
import com.example.scheduledutil.remote.RemoteExecutionStatus
import androidx.compose.ui.platform.LocalContext

@Composable
fun RemoteExecutionLogPanel(
    modifier: Modifier = Modifier,
    refreshKey: Int = 0
) {
    val context = LocalContext.current
    var localRefresh by remember { mutableStateOf(0) }
    val entries = remember(refreshKey, localRefresh) {
        RemoteExecutionLogStore.load(context)
    }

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
                Text("远程执行记录", style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(onClick = { localRefresh++ }) {
                        Text("刷新")
                    }
                    TextButton(
                        onClick = {
                            RemoteExecutionLogStore.clear(context)
                            localRefresh++
                        },
                        enabled = entries.isNotEmpty()
                    ) {
                        Text("清空")
                    }
                }
            }

            Text(
                "仅记录 iPhone / 云端触发的任务，不含本地定时。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (entries.isEmpty()) {
                Text(
                    "暂无远程执行记录",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    entries.take(30).forEach { entry ->
                        RemoteLogLine(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteLogLine(entry: RemoteExecutionEntry) {
    val color = when (entry.status) {
        RemoteExecutionStatus.FAILED -> MaterialTheme.colorScheme.error
        RemoteExecutionStatus.RECEIVED -> MaterialTheme.colorScheme.tertiary
        RemoteExecutionStatus.SUCCESS -> MaterialTheme.colorScheme.primary
    }
    Text(
        text = entry.lineText(),
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        color = color
    )
}
