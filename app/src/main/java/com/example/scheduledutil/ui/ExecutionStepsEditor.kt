package com.example.scheduledutil.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.scheduledutil.ActionStep
import com.example.scheduledutil.StepType
import com.example.scheduledutil.SystemActionKind
import com.example.scheduledutil.UnlockMode
import com.example.scheduledutil.help.AppInfoHelper
import com.example.scheduledutil.help.GesturePathCodec
import com.example.scheduledutil.ui.components.SectionHeader
import kotlin.math.roundToInt

@Composable
fun ExecutionStepsEditor(
    steps: SnapshotStateList<ActionStep>,
    onTestStepFrom: (Int) -> Unit,
    onRecordGesture: (String) -> Unit,
    onRecordFreeGesture: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var expandedStepId by remember { mutableStateOf<String?>(null) }
    var draggingStepId by remember { mutableStateOf<String?>(null) }
    var dragStartIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dropTargetIndex by remember { mutableIntStateOf(-1) }
    val itemHeightsPx = remember { mutableStateMapOf<String, Int>() }
    val density = LocalDensity.current
    val spacingPx = with(density) { 8.dp.roundToPx() }
    val defaultRowHeightPx = with(density) { 72.dp.roundToPx() }

    fun stepHeightPx(stepId: String): Float =
        (itemHeightsPx[stepId] ?: defaultRowHeightPx).toFloat()

    fun computeDropIndex(startIndex: Int, offsetY: Float): Int {
        if (steps.isEmpty() || startIndex !in steps.indices) return startIndex
        if (offsetY > 0f) {
            var consumed = 0f
            var target = startIndex
            for (i in startIndex until steps.lastIndex) {
                val row = stepHeightPx(steps[i].id) + spacingPx
                if (offsetY > consumed + row * 0.5f) {
                    consumed += row
                    target = i + 1
                } else {
                    break
                }
            }
            return target
        }
        if (offsetY < 0f) {
            var consumed = 0f
            var target = startIndex
            for (i in startIndex downTo 1) {
                val row = stepHeightPx(steps[i - 1].id) + spacingPx
                if (-offsetY > consumed + row * 0.5f) {
                    consumed += row
                    target = i - 1
                } else {
                    break
                }
            }
            return target
        }
        return startIndex
    }

    fun siblingOffsetPx(index: Int): Float {
        val dragId = draggingStepId ?: return 0f
        val from = dragStartIndex
        val to = dropTargetIndex
        if (from == to || from !in steps.indices) return 0f
        val draggedRow = stepHeightPx(dragId) + spacingPx
        return when {
            from < to && index in (from + 1)..to -> -draggedRow
            from > to && index in to until from -> draggedRow
            else -> 0f
        }
    }

    fun finishDrag() {
        draggingStepId = null
        dragStartIndex = -1
        dragOffsetY = 0f
        dropTargetIndex = -1
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionHeader(
            title = "执行步骤",
            subtitle = "长按左侧手柄可拖动至任意位置 · 点击卡片展开编辑",
            icon = Icons.Outlined.Timeline
        )

        QuickAddPanel(
            onAdd = { step ->
                steps.add(step)
                expandedStepId = step.id
            }
        )

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "自由记忆手势",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "进入后连续操作：每次点击/滑动自动记为一步，点「完成」结束，所有手势按顺序追加为多个步骤。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onRecordFreeGesture,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        Icons.Outlined.Timeline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("开始自由记忆", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }

        if (steps.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            ) {
                Text(
                    text = "暂无步骤，请通过上方快捷添加或点击下方「添加步骤」",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                steps.forEachIndexed { index, step ->
                    val isDragging = draggingStepId == step.id
                    val showDropLine = draggingStepId != null &&
                        index == dropTargetIndex &&
                        dropTargetIndex != dragStartIndex

                    if (showDropLine) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }

                    StepEditorCard(
                        index = index,
                        step = step,
                        expanded = expandedStepId == step.id,
                        isDragging = isDragging,
                        isDropTarget = showDropLine && !isDragging,
                        cardModifier = Modifier
                            .onGloballyPositioned { coords ->
                                itemHeightsPx[step.id] = coords.size.height
                            }
                            .then(
                                when {
                                    isDragging -> Modifier.offset {
                                        IntOffset(0, dragOffsetY.roundToInt())
                                    }
                                    draggingStepId != null -> Modifier.offset {
                                        IntOffset(0, siblingOffsetPx(index).roundToInt())
                                    }
                                    else -> Modifier
                                }
                            ),
                        onExpand = { expandedStepId = step.id },
                        onCollapse = { if (expandedStepId == step.id) expandedStepId = null },
                        onUpdate = { steps[index] = it },
                        onDelete = {
                            if (expandedStepId == step.id) expandedStepId = null
                            if (draggingStepId == step.id) finishDrag()
                            steps.removeAt(index)
                        },
                        onTest = { onTestStepFrom(index) },
                        onRecordGesture = onRecordGesture,
                        dragHandleModifier = Modifier.pointerInput(step.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingStepId = step.id
                                    dragStartIndex = index
                                    dragOffsetY = 0f
                                    dropTargetIndex = index
                                    if (expandedStepId == step.id) expandedStepId = null
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                    dropTargetIndex = computeDropIndex(dragStartIndex, dragOffsetY)
                                },
                                onDragEnd = {
                                    val from = dragStartIndex
                                    val to = dropTargetIndex
                                    if (from != to && from in steps.indices && to in steps.indices) {
                                        steps.add(to, steps.removeAt(from))
                                    }
                                    finishDrag()
                                },
                                onDragCancel = { finishDrag() }
                            )
                        }
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    val step = ActionStep(
                        type = StepType.CLICK_TEXT,
                        clickText = "新步骤",
                        delayMs = 3000L
                    )
                    steps.add(step)
                    expandedStepId = step.id
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("添加步骤", modifier = Modifier.padding(start = 4.dp))
            }
            OutlinedButton(
                onClick = {
                    steps.clear()
                    steps.addAll(ActionStep.defaultSteps())
                    expandedStepId = null
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("恢复默认", modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAddPanel(onAdd: (ActionStep) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("快捷添加", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AssistChip(
                    onClick = { onAdd(ActionStep.wakeUnlockStep(UnlockMode.WAKE_ONLY)) },
                    label = { Text("亮屏解锁") },
                    leadingIcon = {
                        Icon(
                            StepType.WAKE_UNLOCK.visual().icon,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize)
                        )
                    }
                )
                AssistChip(
                    onClick = { onAdd(ActionStep.screenshotStep()) },
                    label = { Text("截图") },
                    leadingIcon = {
                        Icon(
                            StepType.SCREENSHOT.visual().icon,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize)
                        )
                    }
                )
                AssistChip(
                    onClick = { onAdd(ActionStep.clickCoordStep(540f, 1200f)) },
                    label = { Text("坐标点击") },
                    leadingIcon = {
                        Icon(
                            StepType.CLICK_COORD.visual().icon,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize)
                        )
                    }
                )
                AssistChip(
                    onClick = { onAdd(ActionStep.gestureStep()) },
                    label = { Text("记忆手势") },
                    leadingIcon = {
                        Icon(
                            StepType.GESTURE.visual().icon,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize)
                        )
                    }
                )
                SystemActionKind.entries.forEach { kind ->
                    AssistChip(
                        onClick = { onAdd(ActionStep.systemStep(kind)) },
                        label = { Text(kind.displayName()) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepEditorCard(
    index: Int,
    step: ActionStep,
    expanded: Boolean,
    isDragging: Boolean,
    isDropTarget: Boolean = false,
    cardModifier: Modifier = Modifier,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onUpdate: (ActionStep) -> Unit,
    onDelete: () -> Unit,
    onTest: () -> Unit,
    onRecordGesture: (String) -> Unit,
    dragHandleModifier: Modifier
) {
    var typeExpanded by remember { mutableStateOf(false) }
    var actionExpanded by remember { mutableStateOf(false) }
    var unlockModeExpanded by remember { mutableStateOf(false) }
    val visual = step.type.visual()

    ElevatedCard(
        modifier = cardModifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .animateContentSize(),
        elevation = CardDefaults.elevatedCardElevation(
            defaultElevation = if (isDragging) 8.dp else if (expanded) 3.dp else 1.dp
        ),
        colors = CardDefaults.elevatedCardColors(
            containerColor = when {
                isDragging -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                isDropTarget -> MaterialTheme.colorScheme.surfaceContainerHigh
                else -> MaterialTheme.colorScheme.surface
            }
        ),
        onClick = { if (expanded) onCollapse() else onExpand() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DragHandle,
                    contentDescription = "拖动排序",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = dragHandleModifier
                        .size(28.dp)
                        .padding(2.dp)
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = visual.containerColor
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = visual.icon,
                            contentDescription = null,
                            tint = visual.contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = step.type.displayName(),
                            style = MaterialTheme.typography.labelSmall,
                            color = visual.contentColor
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = step.label.ifBlank { step.summary() },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = if (expanded) Int.MAX_VALUE else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (step.label.isNotBlank() && !expanded) {
                        Text(
                            text = step.summary(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(onClick = onTest) {
                    Icon(
                        Icons.Outlined.PlayArrow,
                        contentDescription = "测试",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "删除",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (!expanded) return@Column

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            OutlinedTextField(
                value = step.label,
                onValueChange = { onUpdate(step.copy(label = it)) },
                label = { Text("备注（可选）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            ExposedDropdownMenuBox(
                expanded = typeExpanded,
                onExpandedChange = { typeExpanded = it }
            ) {
                OutlinedTextField(
                    value = step.type.displayName(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("步骤类型") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = typeExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded = typeExpanded,
                    onDismissRequest = { typeExpanded = false }
                ) {
                    StepType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.displayName()) },
                            onClick = {
                                val updated = when (type) {
                                    StepType.SYSTEM_ACTION -> step.copy(
                                        type = type,
                                        systemAction = SystemActionKind.HOME.name
                                    )
                                    StepType.WAKE_UNLOCK -> step.copy(
                                        type = type,
                                        unlockMode = UnlockMode.WAKE_ONLY.name,
                                        label = step.label.ifBlank { UnlockMode.WAKE_ONLY.displayName() }
                                    )
                                    StepType.SCREENSHOT -> step.copy(
                                        type = type,
                                        label = step.label.ifBlank { "截图" }
                                    )
                                    StepType.CLICK_COORD -> step.copy(
                                        type = type,
                                        label = step.label.ifBlank { "坐标点击" }
                                    )
                                    StepType.GESTURE -> step.copy(
                                        type = type,
                                        label = step.label.ifBlank { "手势" }
                                    )
                                    else -> step.copy(type = type)
                                }
                                onUpdate(updated)
                                typeExpanded = false
                            }
                        )
                    }
                }
            }

            when (step.type) {
                StepType.LAUNCH_APP -> {
                    val context = LocalContext.current
                    var showAppPicker by remember { mutableStateOf(false) }
                    var manualMode by remember { mutableStateOf(false) }
                    val currentAppLabel = remember(step.packageName) {
                        if (step.packageName.isBlank()) "" else AppInfoHelper.labelForPackage(context, step.packageName)
                    }

                    OutlinedButton(
                        onClick = { showAppPicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Outlined.Apps,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (step.packageName.isBlank()) {
                                "选择应用"
                            } else {
                                currentAppLabel.ifBlank { step.packageName }
                            },
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }

                    if (step.packageName.isNotBlank()) {
                        Text(
                            text = "包名：${step.packageName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    TextButton(onClick = { manualMode = !manualMode }) {
                        Text(if (manualMode) "收起手动输入" else "手动输入包名")
                    }

                    if (manualMode) {
                        OutlinedTextField(
                            value = step.packageName,
                            onValueChange = { onUpdate(step.copy(packageName = it)) },
                            label = { Text("应用包名") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }

                    LongField(
                        value = step.delayMs,
                        label = "启动后等待(ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )

                    if (showAppPicker) {
                        AppPickerDialog(
                            onSelected = { label, pkg ->
                                onUpdate(
                                    step.copy(
                                        packageName = pkg,
                                        label = if (step.label.isBlank()) label else step.label
                                    )
                                )
                                showAppPicker = false
                            },
                            onDismiss = { showAppPicker = false }
                        )
                    }
                }

                StepType.DELAY -> {
                    LongField(
                        value = step.delayMs,
                        label = "等待时长 (ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )
                }

                StepType.CLICK_TEXT -> {
                    OutlinedTextField(
                        value = step.clickText,
                        onValueChange = { onUpdate(step.copy(clickText = it)) },
                        label = { Text("点击文字") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = step.viewId,
                        onValueChange = { onUpdate(step.copy(viewId = it)) },
                        label = { Text("ViewId（可选）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FloatField(
                            value = step.fallbackX,
                            label = "坐标 X",
                            modifier = Modifier.weight(1f),
                            onValueChange = { onUpdate(step.copy(fallbackX = it)) }
                        )
                        FloatField(
                            value = step.fallbackY,
                            label = "坐标 Y",
                            modifier = Modifier.weight(1f),
                            onValueChange = { onUpdate(step.copy(fallbackY = it)) }
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = step.useFallback,
                            onCheckedChange = { onUpdate(step.copy(useFallback = it)) }
                        )
                        Text("未找到节点时使用坐标点击")
                    }
                    LongField(
                        value = step.timeoutMs,
                        label = "查找超时 (ms)",
                        onValueChange = { onUpdate(step.copy(timeoutMs = it)) }
                    )
                    LongField(
                        value = step.delayMs,
                        label = "完成后等待 (ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )
                }

                StepType.WAKE_UNLOCK -> {
                    Text(
                        "密码保存在本机。荣耀/华为若先出现「双击人脸识别」，会自动上滑、双击并尝试点「密码」再输入。仍失败可在系统里关闭人脸优先解锁，或改用手势坐标。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ExposedDropdownMenuBox(
                        expanded = unlockModeExpanded,
                        onExpandedChange = { unlockModeExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = step.unlockModeEnum().displayName(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("解锁方式") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = unlockModeExpanded)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = unlockModeExpanded,
                            onDismissRequest = { unlockModeExpanded = false }
                        ) {
                            UnlockMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(mode.displayName()) },
                                    onClick = {
                                        onUpdate(
                                            step.copy(
                                                unlockMode = mode.name,
                                                label = step.label.ifBlank { mode.displayName() }
                                            )
                                        )
                                        unlockModeExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    when (step.unlockModeEnum()) {
                        UnlockMode.PIN, UnlockMode.PASSWORD -> {
                            OutlinedTextField(
                                value = step.unlockSecret,
                                onValueChange = { onUpdate(step.copy(unlockSecret = it)) },
                                label = {
                                    Text(
                                        if (step.unlockModeEnum() == UnlockMode.PIN) {
                                            "数字密码"
                                        } else {
                                            "混合密码"
                                        }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation()
                            )
                        }

                        UnlockMode.PATTERN_CELLS -> {
                            OutlinedTextField(
                                value = step.patternData,
                                onValueChange = { onUpdate(step.copy(patternData = it)) },
                                label = { Text("九宫格点位（如 1,2,3,6,9）") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Text(
                                "九宫格：1 2 3 / 4 5 6 / 7 8 9，按连接顺序填写编号",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        UnlockMode.PATTERN_COORDS -> {
                            OutlinedTextField(
                                value = step.patternData,
                                onValueChange = { onUpdate(step.copy(patternData = it)) },
                                label = { Text("坐标序列（如 540,1200;540,1400）") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }

                        UnlockMode.WAKE_ONLY -> {
                            Text(
                                "仅适用于无密码的「上滑解锁」锁屏。会自动多次上滑并校验是否离开锁屏；若仍卡住请增大亮屏等待或改用数字密码模式。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    LongField(
                        value = step.unlockWaitMs,
                        label = "亮屏后等待 (ms)",
                        onValueChange = { onUpdate(step.copy(unlockWaitMs = it)) }
                    )
                    if (step.unlockModeEnum() == UnlockMode.PATTERN_CELLS ||
                        step.unlockModeEnum() == UnlockMode.PATTERN_COORDS
                    ) {
                        LongField(
                            value = step.patternDurationMs,
                            label = "手势绘制时长 (ms)",
                            onValueChange = { onUpdate(step.copy(patternDurationMs = it)) }
                        )
                    }
                    LongField(
                        value = step.delayMs,
                        label = "解锁后等待 (ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )
                }

                StepType.SCREENSHOT -> {
                    Text(
                        "保存到相册 Pictures/ScheduledUtil/Steps。Android 10 请先在设置页授权截图；Android 11+ 需无障碍已连接。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LongField(
                        value = step.delayMs,
                        label = "截图后等待 (ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )
                }

                StepType.CLICK_COORD -> {
                    Text(
                        "直接点击屏幕坐标，需无障碍已连接。坐标可用开发者选项中的「指针位置」查看。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FloatField(
                            value = step.fallbackX,
                            label = "X 坐标",
                            modifier = Modifier.weight(1f),
                            onValueChange = { onUpdate(step.copy(fallbackX = it)) }
                        )
                        FloatField(
                            value = step.fallbackY,
                            label = "Y 坐标",
                            modifier = Modifier.weight(1f),
                            onValueChange = { onUpdate(step.copy(fallbackY = it)) }
                        )
                    }
                    LongField(
                        value = step.delayMs,
                        label = "点击后等待 (ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )
                }

                StepType.GESTURE -> {
                    Text(
                        "点「开启记忆」后悬浮窗消失，在屏幕上点击或滑动一次即可记录路径。执行时通过无障碍重放。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "当前：${GesturePathCodec.describe(step.patternData)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    FilledTonalButton(
                        onClick = { onRecordGesture(step.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (step.patternData.isBlank()) "记忆手势" else "重新记忆")
                    }
                    val gesturePoints = GesturePathCodec.parse(step.patternData)
                    if (gesturePoints.size <= 1) {
                        // 单点（点击）：X / Y 分开输入，无需手打逗号
                        val px = gesturePoints.firstOrNull()?.first ?: 0f
                        val py = gesturePoints.firstOrNull()?.second ?: 0f
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FloatField(
                                value = px,
                                label = "X 坐标",
                                modifier = Modifier.weight(1f),
                                onValueChange = { x ->
                                    onUpdate(step.copy(patternData = "${x.toInt()},${py.toInt()}"))
                                }
                            )
                            FloatField(
                                value = py,
                                label = "Y 坐标",
                                modifier = Modifier.weight(1f),
                                onValueChange = { y ->
                                    onUpdate(step.copy(patternData = "${px.toInt()},${y.toInt()}"))
                                }
                            )
                        }
                    } else {
                        // 多点（滑动）：X/Y 无法表达，保留原始路径文本供高级编辑
                        Text(
                            "滑动路径（${gesturePoints.size} 个点），如需精调可编辑下方坐标串",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = step.patternData,
                            onValueChange = { onUpdate(step.copy(patternData = it)) },
                            label = { Text("路径坐标 x,y;x,y…") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                    LongField(
                        value = step.patternDurationMs,
                        label = "手势时长 (ms)",
                        onValueChange = { onUpdate(step.copy(patternDurationMs = it)) }
                    )
                    OutlinedTextField(
                        value = step.verifyGoneText,
                        onValueChange = { onUpdate(step.copy(verifyGoneText = it)) },
                        label = { Text("点击后应消失（如 下班打卡）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = step.verifyTexts,
                        onValueChange = { onUpdate(step.copy(verifyTexts = it)) },
                        label = { Text("点击后应出现（分号分隔，可选）") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    LongField(
                        value = step.verifyTimeoutMs,
                        label = "验证超时 (ms，0=默认)",
                        onValueChange = { onUpdate(step.copy(verifyTimeoutMs = it)) }
                    )
                    LongField(
                        value = step.delayMs,
                        label = "完成后等待 (ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )
                }

                StepType.SYSTEM_ACTION -> {
                    ExposedDropdownMenuBox(
                        expanded = actionExpanded,
                        onExpandedChange = { actionExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = step.systemActionKind().displayName(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("系统操作") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = actionExpanded)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = actionExpanded,
                            onDismissRequest = { actionExpanded = false }
                        ) {
                            SystemActionKind.entries.forEach { kind ->
                                DropdownMenuItem(
                                    text = { Text(kind.displayName()) },
                                    onClick = {
                                        onUpdate(
                                            step.copy(
                                                systemAction = kind.name,
                                                label = step.label.ifBlank { kind.displayName() }
                                            )
                                        )
                                        actionExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    LongField(
                        value = step.delayMs,
                        label = "操作后等待 (ms)",
                        onValueChange = { onUpdate(step.copy(delayMs = it)) }
                    )
                }
            }

            TextButton(onClick = onCollapse, modifier = Modifier.align(Alignment.End)) {
                Text("收起")
            }
        }
    }
}

@Composable
private fun LongField(
    value: Long,
    label: String,
    onValueChange: (Long) -> Unit
) {
    var text by remember(label) { mutableStateOf(value.toString()) }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        if (!focused) text = value.toString()
    }

    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            if (input.isEmpty() || input.all { it.isDigit() }) {
                text = input
                input.toLongOrNull()?.let(onValueChange)
            }
        },
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                focused = state.isFocused
                if (!state.isFocused && text.isBlank()) {
                    text = value.toString()
                }
            },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true
    )
}

@Composable
private fun FloatField(
    value: Float,
    label: String,
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit
) {
    var text by remember(label) { mutableStateOf(if (value == 0f) "" else value.toString()) }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        if (!focused) {
            text = if (value == 0f) "" else value.toString()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            if (input.isEmpty() || input.matches(Regex("^\\d*\\.?\\d*$"))) {
                text = input
                input.toFloatOrNull()?.let(onValueChange)
            }
        },
        label = { Text(label) },
        modifier = modifier.onFocusChanged { state ->
            focused = state.isFocused
            if (!state.isFocused && text.isBlank()) {
                text = if (value == 0f) "" else value.toString()
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true
    )
}
