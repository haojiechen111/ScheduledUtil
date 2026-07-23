package com.example.scheduledutil.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.example.scheduledutil.ActionStep
import com.example.scheduledutil.ui.components.SectionHeader

/**
 * 全屏任务编辑对话框：将编辑区从主列表页抽离为独立二级页面。
 * 顶部固定标题栏 + 底部固定操作栏，中间区域独立滚动，
 * 用户无需再滚动到列表最底部即可编辑与保存。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorDialog(
    isNewTask: Boolean,
    requestCode: Int,
    taskSubtitle: String?,
    label: String,
    onLabelChange: (String) -> Unit,
    scheduleEnabled: Boolean,
    onScheduleEnabledChange: (Boolean) -> Unit,
    startHour: String,
    startMinute: String,
    endHour: String,
    endMinute: String,
    onStartHourChange: (String) -> Unit,
    onStartMinuteChange: (String) -> Unit,
    onEndHourChange: (String) -> Unit,
    onEndMinuteChange: (String) -> Unit,
    weekdayOnly: Boolean,
    onWeekdayOnlyChange: (Boolean) -> Unit,
    skipHolidays: Boolean,
    onSkipHolidaysChange: (Boolean) -> Unit,
    steps: SnapshotStateList<ActionStep>,
    stepsHeaderSubtitle: String,
    onTestStepFrom: (Int) -> Unit,
    onRecordGesture: (String) -> Unit,
    onRecordFreeGesture: () -> Unit,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(if (isNewTask) "添加任务" else "编辑任务 #$requestCode")
                        },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Outlined.Close, contentDescription = "关闭")
                            }
                        }
                    )
                },
                bottomBar = {
                    Surface(
                        tonalElevation = 3.dp,
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("取消")
                            }
                            Button(
                                onClick = onSave,
                                modifier = Modifier.weight(1f),
                                enabled = canSave
                            ) {
                                Text("保存")
                            }
                        }
                    }
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TaskNumberBadge(
                        requestCode = requestCode,
                        large = true,
                        subtitle = taskSubtitle,
                        label = if (isNewTask) "新任务将分配编号" else "当前任务编号（不可修改）"
                    )

                    OutlinedTextField(
                        value = label,
                        onValueChange = onLabelChange,
                        label = { Text("备注（可选）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = scheduleEnabled,
                            onCheckedChange = onScheduleEnabledChange
                        )
                        Text("启用定时闹钟（关闭则仅立即执行 / 远程触发）")
                    }

                    if (scheduleEnabled) {
                        TimeRangeInput(
                            startHour = startHour,
                            startMinute = startMinute,
                            endHour = endHour,
                            endMinute = endMinute,
                            onStartHourChange = onStartHourChange,
                            onStartMinuteChange = onStartMinuteChange,
                            onEndHourChange = onEndHourChange,
                            onEndMinuteChange = onEndMinuteChange
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = weekdayOnly, onCheckedChange = onWeekdayOnlyChange)
                            Text("仅工作日执行")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = skipHolidays, onCheckedChange = onSkipHolidaysChange)
                            Text("跳过法定节假日（含调休长假）")
                        }
                    }

                    HorizontalDivider()
                    SectionHeader(
                        title = "执行步骤",
                        subtitle = stepsHeaderSubtitle
                    )
                    ExecutionStepsEditor(
                        steps = steps,
                        onTestStepFrom = onTestStepFrom,
                        onRecordGesture = onRecordGesture,
                        onRecordFreeGesture = onRecordFreeGesture
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun TimeRangeInput(
    startHour: String,
    startMinute: String,
    endHour: String,
    endMinute: String,
    onStartHourChange: (String) -> Unit,
    onStartMinuteChange: (String) -> Unit,
    onEndHourChange: (String) -> Unit,
    onEndMinuteChange: (String) -> Unit
) {
    Text("开始时间", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = startHour,
            onValueChange = onStartHourChange,
            label = { Text("时") },
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
        OutlinedTextField(
            value = startMinute,
            onValueChange = onStartMinuteChange,
            label = { Text("分") },
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text("结束时间", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = endHour,
            onValueChange = onEndHourChange,
            label = { Text("时") },
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
        OutlinedTextField(
            value = endMinute,
            onValueChange = onEndMinuteChange,
            label = { Text("分") },
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
    }
    Text(
        "结束时间与开始相同时为固定时刻；否则在区间内随机选一个时刻触发",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}