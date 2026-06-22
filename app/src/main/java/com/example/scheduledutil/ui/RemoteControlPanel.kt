package com.example.scheduledutil.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.scheduledutil.help.AccessibilityHelper
import com.example.scheduledutil.KeepAliveService
import com.example.scheduledutil.TaskConfig
import com.example.scheduledutil.remote.RemoteCommandClient
import com.example.scheduledutil.remote.RemoteConfig
import com.example.scheduledutil.remote.RemoteConfigStore
import com.example.scheduledutil.remote.RemotePollDiagnosticsStore
import com.example.scheduledutil.RunLogStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RemoteControlPanel(
    tasks: List<TaskConfig>,
    scope: CoroutineScope,
    onRemoteActivity: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val saved = remember { RemoteConfigStore.load(context) }

    var enabled by remember { mutableStateOf(saved.enabled) }
    var baseUrl by remember { mutableStateOf(saved.baseUrl) }
    var deviceId by remember { mutableStateOf(saved.deviceId) }
    var token by remember { mutableStateOf(saved.token) }
    var pollInterval by remember { mutableStateOf(saved.pollIntervalSec.toString()) }
    var defaultTask by remember {
        mutableStateOf(
            if (saved.defaultTaskCode > 0) saved.defaultTaskCode.toString()
            else tasks.firstOrNull()?.requestCode?.toString().orEmpty()
        )
    }
    var lastStatus by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(baseUrl.isBlank() || token.isBlank()) }
    var pollDiagnostics by remember { mutableStateOf(RemotePollDiagnosticsStore.load(context)) }
    var cloudHealthWarning by remember { mutableStateOf("") }

    val taskCode = defaultTask.toIntOrNull() ?: 0

    fun refreshDiagnostics() {
        pollDiagnostics = RemotePollDiagnosticsStore.load(context)
        if (pollDiagnostics.lastSummary.isNotBlank()) {
            lastStatus = pollDiagnostics.lastSummary
        }
    }

    LaunchedEffect(Unit) {
        refreshDiagnostics()
    }

    LaunchedEffect(baseUrl, token) {
        if (baseUrl.isBlank()) return@LaunchedEffect
        val health = withContext(Dispatchers.IO) {
            RemoteCommandClient.checkHealth(context)
        }
        cloudHealthWarning = when (health) {
            is RemoteCommandClient.HealthResult.Ok -> {
                if (health.storage == "memory" && health.warning != null) {
                    "⚠ 云端为 memory 模式：iPhone 触发极易丢指令。请到腾讯云左侧「并发配额」→ 最大独占配额 = 函数内存（如 128）"
                } else {
                    ""
                }
            }
            is RemoteCommandClient.HealthResult.Error -> "云端连接异常: ${health.message}"
            RemoteCommandClient.HealthResult.NotConfigured -> ""
        }
    }

    fun currentConfig() = RemoteConfig(
        enabled = enabled,
        baseUrl = baseUrl,
        deviceId = deviceId,
        token = token,
        pollIntervalSec = pollInterval.toIntOrNull()?.coerceIn(15, 300) ?: 30,
        defaultTaskCode = defaultTask.toIntOrNull() ?: 0,
    )

    fun persistAndRestart() {
        RemoteConfigStore.save(context, currentConfig())
        KeepAliveService.restartPolling(context)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("远程打卡", style = MaterialTheme.typography.titleMedium)
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = if (enabled) "监听中" else "未启用",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (enabled) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            if (taskCode > 0) {
                TaskNumberBadge(
                    requestCode = taskCode,
                    large = true,
                    label = "远程将执行此编号",
                    subtitle = tasks.find { it.requestCode == taskCode }?.displayTitle()
                        ?: "未在本地找到对应任务，请确认编号"
                )
            } else {
                Text(
                    "请在下方点选要远程执行的任务编号",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        "本机设备 ID（iPhone 必须用同一个）",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        deviceId,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (cloudHealthWarning.isNotBlank()) {
                Text(
                    cloudHealthWarning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                Text("启用远程监听")
            }

            Text(
                "轮询间隔（问云端的频率，改后需点保存）",
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = pollInterval,
                    onValueChange = { pollInterval = it.filter { c -> c.isDigit() }.take(3) },
                    label = { Text("秒") },
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    supportingText = { Text("15～300 秒，默认 30") }
                )
            }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(15, 30, 60, 120).forEach { sec ->
                    FilterChip(
                        selected = pollInterval == sec.toString(),
                        onClick = { pollInterval = sec.toString() },
                        label = { Text("${sec}秒") }
                    )
                }
            }
            Text(
                "通知栏「每 ${pollInterval.toIntOrNull() ?: 30}s」即此间隔；越小响应越快、越耗电。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                "选择任务编号",
                style = MaterialTheme.typography.labelLarge
            )

            if (tasks.isEmpty()) {
                OutlinedTextField(
                    value = defaultTask,
                    onValueChange = { defaultTask = it.filter { c -> c.isDigit() } },
                    label = { Text("远程任务编号") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    supportingText = {
                        Text("请先在「定时任务」页创建任务，或手动填写编号")
                    }
                )
            } else {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tasks.forEach { task ->
                        FilterChip(
                            selected = defaultTask == task.requestCode.toString(),
                            onClick = { defaultTask = task.requestCode.toString() },
                            label = { Text(taskChipLabel(task)) }
                        )
                    }
                }
                if (taskCode > 0) {
                    Text(
                        "iPhone 快捷指令参数 task=$taskCode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        persistAndRestart()
                        val sec = pollInterval.toIntOrNull()?.coerceIn(15, 300) ?: 30
                        Toast.makeText(
                            context,
                            "已保存，远程每 ${sec} 秒轮询一次",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存")
                }
                FilledTonalButton(
                    onClick = {
                        persistAndRestart()
                        val config = currentConfig()
                        val url = config.triggerUrl(taskCode)
                        if (url.isNullOrBlank()) {
                            Toast.makeText(
                                context,
                                "请先填写云端地址、token，并选择任务编号",
                                Toast.LENGTH_LONG
                            ).show()
                            return@FilledTonalButton
                        }
                        val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clip.setPrimaryClip(ClipData.newPlainText("triggerUrl", url))
                        Toast.makeText(context, "已复制 #${taskCode} 触发链接", Toast.LENGTH_LONG).show()
                    },
                    modifier = Modifier.weight(1f),
                    enabled = taskCode > 0
                ) {
                    Text("复制触发链接")
                }
            }

            TextButton(
                onClick = {
                    val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clip.setPrimaryClip(ClipData.newPlainText("deviceId", deviceId))
                    Toast.makeText(context, "已复制设备 ID", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("复制设备 ID")
            }

            TextButton(
                onClick = {
                    scope.launch {
                        persistAndRestart()
                        val result = withContext(Dispatchers.IO) {
                            RemoteCommandClient.pollOnce(context)
                        }
                        refreshDiagnostics()
                        lastStatus = when (result) {
                            RemoteCommandClient.PollResult.Skipped -> "未启用或未配置"
                            RemoteCommandClient.PollResult.NoCommand -> pollDiagnostics.lastSummary.ifBlank {
                                "连接正常，暂无指令"
                            }
                            is RemoteCommandClient.PollResult.Executed ->
                                "已执行任务 #${result.taskCode}"
                            is RemoteCommandClient.PollResult.Error -> "失败: ${result.message}"
                        }
                        Toast.makeText(context, lastStatus, Toast.LENGTH_LONG).show()
                        onRemoteActivity()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("立即测试轮询")
            }

            FilledTonalButton(
                onClick = {
                    if (taskCode <= 0) {
                        Toast.makeText(context, "请先选择任务编号", Toast.LENGTH_SHORT).show()
                        return@FilledTonalButton
                    }
                    scope.launch {
                        persistAndRestart()
                        val result = withContext(Dispatchers.IO) {
                            RemoteCommandClient.testFullChain(context, taskCode)
                        }
                        refreshDiagnostics()
                        lastStatus = when (result) {
                            is RemoteCommandClient.FullChainResult.Executed ->
                                "完整链路正常：已触发并执行 #$taskCode"
                            is RemoteCommandClient.FullChainResult.Error -> result.message
                        }
                        Toast.makeText(context, lastStatus, Toast.LENGTH_LONG).show()
                        onRemoteActivity()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = taskCode > 0
            ) {
                Text("测试完整链路（触发 + 轮询）")
            }

            TextButton(
                onClick = {
                    scope.launch {
                        val peek = withContext(Dispatchers.IO) {
                            RemoteCommandClient.peekPending(context)
                        }
                        lastStatus = when (peek) {
                            RemoteCommandClient.PeekResult.NotConfigured -> "请先配置云端"
                            is RemoteCommandClient.PeekResult.Pending ->
                                "云端有待执行指令 #${peek.taskCode}（storage=${peek.storage}）"
                            is RemoteCommandClient.PeekResult.Empty ->
                                if (peek.expired) "云端指令已过期" else "云端暂无待执行指令（storage=${peek.storage}）"
                            is RemoteCommandClient.PeekResult.Error -> peek.message
                        }
                        Toast.makeText(context, lastStatus, Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("检查云端是否有待执行指令（iPhone 触发后用）")
            }

            if (lastStatus.isNotBlank()) {
                Text(
                    "状态: $lastStatus",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
            }

            if (pollDiagnostics.lastPollAtMs > 0) {
                val intervalSec = pollInterval.toIntOrNull()?.coerceIn(15, 300) ?: 30
                val staleMs = System.currentTimeMillis() - pollDiagnostics.lastPollAtMs
                val staleThresholdMs = intervalSec * 3_000L
                Text(
                    "上次轮询: ${RunLogStore.formatTime(pollDiagnostics.lastPollAtMs)}" +
                        if (pollDiagnostics.lastHttpCode > 0) " · HTTP ${pollDiagnostics.lastHttpCode}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (enabled && staleMs > staleThresholdMs) {
                    val staleMin = staleMs / 60_000
                    Text(
                        "后台轮询已停滞约 ${staleMin} 分钟（正常应每 ${intervalSec}s 一次）。iPhone 触发后手机可能收不到，请打开 App 点保存，或检查荣耀自启动/电池白名单。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (pollDiagnostics.consecutiveFailures >= 3) {
                Text(
                    "已连续 ${pollDiagnostics.consecutiveFailures} 次轮询失败。请检查：① 云端地址与 token ② 设备 ID 是否与 iPhone 一致 ③ 荣耀自启动/电池白名单 ④ 腾讯云函数最大独占配额=内存值",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
            }

            if (enabled && !AccessibilityHelper.isConnected()) {
                Text(
                    "无障碍未开启：远程指令即使收到也可能无法点击执行",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            HorizontalDivider()

            TextButton(
                onClick = { showAdvanced = !showAdvanced },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (showAdvanced) "收起云端连接设置" else "云端连接设置（地址 / token）")
            }

            if (showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("云端地址") },
                        placeholder = { Text("https://xxx.ap-guangzhou.tencentscf.com") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = deviceId,
                        onValueChange = { deviceId = it },
                        label = { Text("设备 ID") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("密钥 token") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation()
                    )

                    Text(
                        "iPhone Safari / 快捷指令访问 /trigger?device=设备ID&token=密钥&task=$taskCode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
