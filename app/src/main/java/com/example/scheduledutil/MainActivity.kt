package com.example.scheduledutil

import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.scheduledutil.ui.TaskEditorDialog
import com.example.scheduledutil.ui.TaskNumberBadge
import com.example.scheduledutil.ui.components.InfoChip
import com.example.scheduledutil.ui.components.SectionHeader
import com.example.scheduledutil.ui.modeSummary
import com.example.scheduledutil.ui.theme.ScheduledUtilTheme
import com.example.scheduledutil.ui.displayTitle
import com.example.scheduledutil.ui.displayWithCode
import com.example.scheduledutil.ui.previewNextTaskCode
import com.example.scheduledutil.ui.taskLabelForCode
import androidx.lifecycle.lifecycleScope
import com.example.scheduledutil.gesture.GestureRecordResultStore
import com.example.scheduledutil.gesture.GestureRecordService
import com.example.scheduledutil.gesture.GestureRecordSessionStore
import com.example.scheduledutil.help.AccessibilitySetup
import com.example.scheduledutil.help.AccessibilityHelper
import com.example.scheduledutil.help.AlarmPermissionHelper
import com.example.scheduledutil.help.GesturePathCodec
import com.example.scheduledutil.help.OverlayPermissionHelper
import com.example.scheduledutil.help.MediaProjectionHolder
import com.example.scheduledutil.MediaProjectionService
import com.example.scheduledutil.help.OemSettingsHelper
import com.example.scheduledutil.task.FeishuTask
import com.example.scheduledutil.ui.ExecutionLogPanel
import com.example.scheduledutil.ui.ExecutionStepsEditor
import com.example.scheduledutil.AppSettings
import com.example.scheduledutil.AppSettingsStore
import com.example.scheduledutil.ui.ImmediateExecutePanel
import com.example.scheduledutil.ui.RemoteControlPanel
import com.example.scheduledutil.ui.RemoteExecutionLogPanel
import com.example.scheduledutil.help.OemDeviceHelper
import com.example.scheduledutil.help.OemKeepAliveStore
import com.example.scheduledutil.help.ScreenshotAuthHelper
import com.example.scheduledutil.ui.HomeOemKeepAliveBanner
import com.example.scheduledutil.ui.HomePermissionBanner
import com.example.scheduledutil.ui.OemKeepAlivePhase
import com.example.scheduledutil.ui.LauncherHomeScreen
import com.example.scheduledutil.ui.OemKeepAliveWizard
import com.example.scheduledutil.ui.StartupPermissionFlow
import com.example.scheduledutil.ui.StartupPermissionPhase
import com.example.scheduledutil.ui.ToolboxScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_GESTURE_RECORD_DONE = "gesture_record_done"
        const val EXTRA_RESTORE_TASK_CODE = "restore_task_code"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private val setupRefreshTick = mutableIntStateOf(0)

    @SuppressLint("ScheduleExactAlarm", "BatteryLife")
    @RequiresApi(Build.VERSION_CODES.O)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        startForegroundService(Intent(this, KeepAliveService::class.java))

        val savedTasks = TaskStore.load(this)
        ActionStepStore.migrate(this, savedTasks.map { it.requestCode })
        ActionStepStore.ensureAllTasksHaveSteps(this, savedTasks.map { it.requestCode })

        if (savedTasks.isNotEmpty()) {
            TaskScheduler.scheduleAll(this, savedTasks)
        }
        RunLogger.info(this, "App", "应用启动，已加载 ${savedTasks.size} 个定时任务")

        MediaProjectionHolder.tryRestoreSession(this)

        setContent {
            ScheduledUtilTheme {
                var rootScreen by remember { mutableStateOf(AppRootScreen.Home) }
                // 进入主应用的次数：每次从首页进入都自增，用作 key 强制刷新任务列表，
                // 避免复用上一次的内存快照导致已保存的修改（如取消定时）被旧数据覆盖。
                var mainAppEntryKey by remember { mutableStateOf(0) }

                when (rootScreen) {
                    AppRootScreen.Home -> LauncherHomeScreen(
                        onEnterApp = {
                            mainAppEntryKey++
                            rootScreen = AppRootScreen.MainApp
                        },
                        onEnterToolbox = { rootScreen = AppRootScreen.Toolbox }
                    )

                    AppRootScreen.MainApp -> key(mainAppEntryKey) {
                        // 每次进入都从磁盘读取最新任务，而非复用 onCreate 时的旧快照
                        TaskScheduleScreen(
                            initialTasks = TaskStore.load(this@MainActivity),
                            setupRefreshTick = setupRefreshTick.intValue,
                            onBack = { rootScreen = AppRootScreen.Home },
                        onPersistAndSchedule = { tasks ->
                        ActionStepStore.ensureAllTasksHaveSteps(this, tasks.map { it.requestCode })
                        TaskStore.save(this, tasks)
                        tasks.forEach { TaskScheduler.cancelTask(this, it.requestCode) }
                        TaskScheduler.scheduleAll(this, tasks)
                        Toast.makeText(this, "已保存并注册 ${tasks.size} 个定时", Toast.LENGTH_SHORT).show()
                    },
                    onOpenAccessibility = {
                        AccessibilityHelper.openServiceSettings(this)
                    },
                    onOpenHuaweiAutoStart = {
                        if (!OemSettingsHelper.openHuaweiAutoStart(this)) {
                            Toast.makeText(
                                this,
                                "请在本应用详情中允许自启动与后台活动",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    onOpenBatteryWhitelist = {
                        OemSettingsHelper.openBatteryOptimization(this)
                    },
                    onOpenExactAlarm = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            if (!AlarmPermissionHelper.canScheduleExactAlarms(this)) {
                                OemSettingsHelper.openExactAlarmSettings(this)
                            } else {
                                Toast.makeText(this, "精确闹钟权限已开启", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(this, "当前系统无需单独开启", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSetupFinished = { setupRefreshTick.intValue++ }
                        )
                    }

                    AppRootScreen.Toolbox -> ToolboxScreen(
                        onBack = { rootScreen = AppRootScreen.Home }
                    )
                }
            }
        }
    }
}

private enum class AppRootScreen {
    Home,
    MainApp,
    Toolbox,
}

@Composable
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
fun TaskScheduleScreen(
    initialTasks: List<TaskConfig>,
    setupRefreshTick: Int = 0,
    onPersistAndSchedule: (List<TaskConfig>) -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenHuaweiAutoStart: () -> Unit,
    onOpenBatteryWhitelist: () -> Unit,
    onOpenExactAlarm: () -> Unit,
    onSetupFinished: () -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    if (onBack != null) {
        BackHandler(onBack = onBack)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val tasks = remember { mutableStateListOf<TaskConfig>().apply { addAll(initialTasks) } }
    val executionSteps = remember { mutableStateListOf<ActionStep>() }

    var accessibilityStatus by remember { mutableStateOf(AccessibilityHelper.statusLabel(context)) }
    var exactAlarmEnabled by remember {
        mutableStateOf(AlarmPermissionHelper.canScheduleExactAlarms(context))
    }

    val accessibilityConnected = accessibilityStatus == "已连接"

    fun refreshStatus() {
        accessibilityStatus = AccessibilityHelper.statusLabel(context)
        exactAlarmEnabled = AlarmPermissionHelper.canScheduleExactAlarms(context)
    }

    LaunchedEffect(setupRefreshTick) {
        if (setupRefreshTick > 0) refreshStatus()
    }

    var label by remember { mutableStateOf("") }
    var startHour by remember { mutableStateOf("8") }
    var startMinute by remember { mutableStateOf("0") }
    var endHour by remember { mutableStateOf("9") }
    var endMinute by remember { mutableStateOf("0") }
    var weekdayOnly by remember { mutableStateOf(true) }
    var skipHolidays by remember { mutableStateOf(true) }
    var scheduleEnabled by remember { mutableStateOf(true) }
    var editingRequestCode by remember { mutableStateOf<Int?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }
    var appSettings by remember { mutableStateOf(AppSettingsStore.load(context)) }
    var logRefreshKey by remember { mutableStateOf(0) }
    var remoteLogRefreshKey by remember { mutableStateOf(0) }
    var taskPendingDelete by remember { mutableStateOf<TaskConfig?>(null) }
    var pendingGestureStepId by remember { mutableStateOf<String?>(null) }
    var screenshotAuthReady by remember { mutableStateOf(ScreenshotAuthHelper.isReady(context)) }
    var startupPermissionPhase by remember { mutableStateOf(StartupPermissionPhase.Hidden) }
    var startupFlowPending by remember { mutableStateOf(false) }
    var startupDismissedSession by remember { mutableStateOf(false) }
    var oemWizardPhase by remember { mutableStateOf(OemKeepAlivePhase.Hidden) }
    var oemFlowPending by remember { mutableStateOf(false) }
    var oemDismissedSession by remember { mutableStateOf(false) }
    var oemKeepAliveAcknowledged by remember {
        mutableStateOf(OemKeepAliveStore.isAcknowledged(context))
    }
    val pagerState = rememberPagerState(pageCount = { 3 })

    fun permissionsReady(): Boolean =
        accessibilityConnected &&
            (screenshotAuthReady || !ScreenshotAuthHelper.isRequiredOnDevice())

    fun needsOemKeepAliveBanner(): Boolean =
        OemDeviceHelper.shouldPromptKeepAlive(tasks) && !oemKeepAliveAcknowledged

    fun tryShowOemWizard() {
        if (oemDismissedSession || oemKeepAliveAcknowledged) return
        if (!OemDeviceHelper.shouldPromptKeepAlive(tasks)) return
        if (oemWizardPhase != OemKeepAlivePhase.Hidden && oemWizardPhase != OemKeepAlivePhase.Done) return
        oemWizardPhase = OemKeepAlivePhase.Overview
    }

    fun advanceOemFlowAfterResume() {
        if (!oemFlowPending) return
        oemWizardPhase = OemKeepAlivePhase.Overview
    }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null) {
            screenshotAuthReady = false
            Toast.makeText(context, "截图授权已取消", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        val activity = context as? ComponentActivity
        val boundNow = MediaProjectionHolder.completeGrantFromActivity(
            context,
            result.resultCode,
            data
        )
        if (boundNow) {
            screenshotAuthReady = true
            startupFlowPending = false
            startupPermissionPhase = StartupPermissionPhase.Done
            Toast.makeText(context, "截图授权成功", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        activity?.lifecycleScope?.launch {
            var bound = false
            for (i in 0 until 30) {
                if (MediaProjectionHolder.isReady()) {
                    bound = true
                    break
                }
                bound = MediaProjectionHolder.completeGrantFromActivity(
                    context,
                    result.resultCode,
                    data
                )
                if (bound) break
                delay(100)
            }
            screenshotAuthReady = bound
            if (bound) {
                startupFlowPending = false
                startupPermissionPhase = StartupPermissionPhase.Done
                Toast.makeText(context, "截图授权成功", Toast.LENGTH_SHORT).show()
            } else {
                MediaProjectionHolder.clear(context)
                Toast.makeText(context, "截图授权失败，请重试", Toast.LENGTH_LONG).show()
            }
        } ?: run {
            screenshotAuthReady = false
            Toast.makeText(context, "截图授权失败", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestScreenshotGrant() {
        ScreenshotAuthHelper.requestGrant(context) { intent ->
            projectionLauncher.launch(intent)
        }
    }

    fun startPermissionSetup() {
        startupFlowPending = true
        val activity = context as? ComponentActivity ?: return
        if (!accessibilityConnected) {
            AccessibilitySetup.openSettingsImmediately(activity)
            scope.launch {
                AccessibilitySetup.trySilentEnable(activity)
                refreshStatus()
            }
            return
        }
        if (!screenshotAuthReady && ScreenshotAuthHelper.isRequiredOnDevice()) {
            requestScreenshotGrant()
            return
        }
        startupFlowPending = false
        startupPermissionPhase = StartupPermissionPhase.Done
        onSetupFinished()
    }

    fun advanceStartupFlowAfterResume() {
        refreshStatus()
        screenshotAuthReady = ScreenshotAuthHelper.isReady(context)
        if (!startupFlowPending) return
        when {
            !accessibilityConnected -> Unit
            !screenshotAuthReady && ScreenshotAuthHelper.isRequiredOnDevice() ->
                requestScreenshotGrant()
            else -> {
                startupFlowPending = false
                startupPermissionPhase = StartupPermissionPhase.Done
                onSetupFinished()
                tryShowOemWizard()
            }
        }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent?) {
                screenshotAuthReady = MediaProjectionHolder.isReady()
                if (screenshotAuthReady) {
                    Toast.makeText(ctx, "截图授权成功", Toast.LENGTH_SHORT).show()
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(MediaProjectionService.ACTION_READY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose { context.unregisterReceiver(receiver) }
    }

    LaunchedEffect(Unit) {
        ScreenshotAuthHelper.tryRestoreQuietly(context)
        delay(150)
        refreshStatus()
        screenshotAuthReady = ScreenshotAuthHelper.isReady(context)
        val tab = (context as? MainActivity)?.intent?.getIntExtra("open_tab", -1) ?: -1
        if (tab in 0..2) {
            pagerState.animateScrollToPage(tab)
        }
        if (!startupDismissedSession &&
            startupPermissionPhase == StartupPermissionPhase.Hidden &&
            (!accessibilityConnected ||
                (!screenshotAuthReady && ScreenshotAuthHelper.isRequiredOnDevice()))
        ) {
            startupFlowPending = true
            startupPermissionPhase = StartupPermissionPhase.Overview
        } else if (permissionsReady()) {
            delay(500)
            tryShowOemWizard()
        }
    }

    LaunchedEffect(
        startupPermissionPhase,
        startupDismissedSession,
        accessibilityConnected,
        screenshotAuthReady
    ) {
        if (!permissionsReady()) return@LaunchedEffect
        if (startupPermissionPhase != StartupPermissionPhase.Done &&
            startupPermissionPhase != StartupPermissionPhase.Hidden &&
            !startupDismissedSession
        ) {
            return@LaunchedEffect
        }
        delay(500)
        tryShowOemWizard()
    }

    fun persistEditingSteps() {
        val code = editingRequestCode ?: return
        ActionStepStore.saveForTask(context, code, executionSteps.toList())
    }

    fun loadStepsForTask(requestCode: Int) {
        executionSteps.clear()
        executionSteps.addAll(ActionStepStore.loadForTask(context, requestCode))
    }

    fun loadTaskToForm(task: TaskConfig) {
        if (editingRequestCode != null && editingRequestCode != task.requestCode) {
            persistEditingSteps()
        }
        editingRequestCode = task.requestCode
        label = task.label
        startHour = task.startHour.toString()
        startMinute = task.startMinute.toString()
        endHour = task.endHour.toString()
        endMinute = task.endMinute.toString()
        weekdayOnly = task.weekdayOnly
        skipHolidays = task.skipHolidays
        scheduleEnabled = task.scheduleEnabled
        loadStepsForTask(task.requestCode)
    }

    fun restoreAfterGestureRecord() {
        val activity = context as? MainActivity
        val intentCode = activity?.intent?.getIntExtra(MainActivity.EXTRA_RESTORE_TASK_CODE, -1) ?: -1
        val pending = GestureRecordSessionStore.peekPendingReturn(context)
        val requestCode = when {
            pending != null -> pending.requestCode
            intentCode >= 0 -> intentCode
            else -> return
        }

        val task = tasks.find { it.requestCode == requestCode } ?: run {
            GestureRecordSessionStore.clear(context)
            GestureRecordResultStore.consume()
            return
        }

        loadTaskToForm(task)
        showEditorDialog = true

        val result = GestureRecordResultStore.consume()
        if (result != null) {
            val idx = executionSteps.indexOfFirst { it.id == result.stepId }
            if (idx >= 0) {
                val current = executionSteps[idx]
                executionSteps[idx] = current.copy(
                    patternData = result.patternData,
                    patternDurationMs = result.durationMs,
                    label = current.label.ifBlank {
                        if (result.pointCount <= 1) "点击" else "滑动"
                    }
                )
            }
        }

        val message = pending?.message?.takeIf { it.isNotBlank() }
            ?: result?.let { "手势已记录：${GesturePathCodec.describe(it.patternData)}" }

        if (!message.isNullOrBlank()) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }

        GestureRecordSessionStore.clear(context)
        activity?.intent?.removeExtra(MainActivity.EXTRA_RESTORE_TASK_CODE)
        activity?.intent?.removeExtra(MainActivity.EXTRA_GESTURE_RECORD_DONE)
    }

    fun startGestureRecord(stepId: String) {
        val code = editingRequestCode
        if (code == null) {
            Toast.makeText(context, "请先选择要编辑的任务", Toast.LENGTH_SHORT).show()
            return
        }
        if (!OverlayPermissionHelper.canDrawOverlays(context)) {
            pendingGestureStepId = stepId
            GestureRecordSessionStore.begin(context, code, stepId, executionSteps.toList())
            ActionStepStore.saveForTaskSync(context, code, executionSteps.toList())
            OverlayPermissionHelper.openSettings(context)
            Toast.makeText(
                context,
                "请开启「显示在其他应用上层」权限后返回",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        pendingGestureStepId = null
        val stepsSnapshot = executionSteps.toList()
        ActionStepStore.saveForTaskSync(context, code, stepsSnapshot)
        GestureRecordService.start(context, code, stepId, stepsSnapshot)
        (context as? Activity)?.moveTaskToBack(true)
    }

    fun startFreeGestureRecord() {
        val code = editingRequestCode
        if (code == null) {
            Toast.makeText(context, "请先选择要编辑的任务", Toast.LENGTH_SHORT).show()
            return
        }
        if (!OverlayPermissionHelper.canDrawOverlays(context)) {
            GestureRecordSessionStore.beginFree(context, code, executionSteps.toList())
            ActionStepStore.saveForTaskSync(context, code, executionSteps.toList())
            OverlayPermissionHelper.openSettings(context)
            Toast.makeText(
                context,
                "请开启「显示在其他应用上层」权限后返回",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val stepsSnapshot = executionSteps.toList()
        ActionStepStore.saveForTaskSync(context, code, stepsSnapshot)
        GestureRecordService.startFree(context, code, stepsSnapshot)
        (context as? Activity)?.moveTaskToBack(true)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshStatus()
                KeepAliveService.restartPolling(context)
                ScreenshotAuthHelper.tryRestoreQuietly(context)
                screenshotAuthReady = ScreenshotAuthHelper.isReady(context)
                advanceStartupFlowAfterResume()
                advanceOemFlowAfterResume()
                oemKeepAliveAcknowledged = OemKeepAliveStore.isAcknowledged(context)
                restoreAfterGestureRecord()
                pendingGestureStepId?.let { stepId ->
                    val code = GestureRecordSessionStore.peekRequestCode(context)
                        ?: editingRequestCode
                    if (code != null && OverlayPermissionHelper.canDrawOverlays(context)) {
                        pendingGestureStepId = null
                        val snapshot = GestureRecordSessionStore.loadStepsSnapshot(context)
                            ?: executionSteps.toList()
                        ActionStepStore.saveForTaskSync(context, code, snapshot)
                        GestureRecordService.start(context, code, stepId, snapshot)
                        (context as? Activity)?.moveTaskToBack(true)
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun clearTaskForm() {
        persistEditingSteps()
        editingRequestCode = null
        showEditorDialog = false
        executionSteps.clear()
        label = ""
        startHour = "8"
        startMinute = "0"
        endHour = "9"
        endMinute = "0"
        weekdayOnly = true
        skipHolidays = true
        scheduleEnabled = true
    }

    fun openTaskEditor(task: TaskConfig) {
        loadTaskToForm(task)
        showEditorDialog = true
    }

    fun runTaskNow(task: TaskConfig) {
        persistEditingSteps()
        val steps = ActionStepStore.loadForTask(context, task.requestCode)
        RunLogger.info(context, "Main", "立即执行任务", task.requestCode)
        FeishuTask.start(context, steps)
        logRefreshKey++
        Toast.makeText(context, "正在执行 ${task.displayWithCode()}", Toast.LENGTH_SHORT).show()
    }

    fun deleteTask(task: TaskConfig) {
        if (editingRequestCode == task.requestCode) clearTaskForm()
        TaskScheduler.cancelTask(context, task.requestCode)
        ActionStepStore.deleteForTask(context, task.requestCode)
        tasks.remove(task)
        TaskStore.save(context, tasks.toList())
    }

    fun copyTask(source: TaskConfig) {
        if (editingRequestCode != null && editingRequestCode != source.requestCode) {
            persistEditingSteps()
        }
        val newCode = TaskStore.nextRequestCode(tasks)
        val newLabel = source.label.let { if (it.isBlank()) "" else "$it 副本" }
        val copied = TaskConfig(
            requestCode = newCode,
            startHour = source.startHour,
            startMinute = source.startMinute,
            endHour = source.endHour,
            endMinute = source.endMinute,
            weekdayOnly = source.weekdayOnly,
            skipHolidays = source.skipHolidays,
            scheduleEnabled = source.scheduleEnabled,
            label = newLabel
        )
        tasks.add(copied)
        val steps = ActionStepStore.loadForTask(context, source.requestCode)
        ActionStepStore.saveForTask(context, newCode, ActionStep.independentCopy(steps))
        TaskStore.save(context, tasks.toList())
        loadTaskToForm(copied)
        showEditorDialog = true
        Toast.makeText(
            context,
            "已复制为 #${newCode}，时间与步骤已带入，修改后点保存",
            Toast.LENGTH_LONG
        ).show()
    }

    fun saveEditingTaskAndExit(): Boolean {
        val editingId = editingRequestCode ?: return false
        if (executionSteps.isEmpty()) {
            Toast.makeText(context, "请至少保留一个执行步骤", Toast.LENGTH_SHORT).show()
            return false
        }
        val (sh, sm, eh, em) = if (scheduleEnabled) {
            val parsed = parseTimeRange(startHour, startMinute, endHour, endMinute)
            if (parsed == null) {
                Toast.makeText(context, "时间格式无效，请检查 0-23 时、0-59 分", Toast.LENGTH_SHORT).show()
                return false
            }
            val times = parsed
            if (times[0] * 60 + times[1] > times[2] * 60 + times[3]) {
                Toast.makeText(context, "开始时间不能晚于结束时间", Toast.LENGTH_SHORT).show()
                return false
            }
            times
        } else {
            listOf(8, 0, 8, 0)
        }
        val index = tasks.indexOfFirst { it.requestCode == editingId }
        if (index < 0) return false

        tasks[index] = TaskConfig(
            requestCode = editingId,
            startHour = sh,
            startMinute = sm,
            endHour = eh,
            endMinute = em,
            weekdayOnly = weekdayOnly,
            skipHolidays = skipHolidays,
            scheduleEnabled = scheduleEnabled,
            label = label.trim()
        )
        persistEditingSteps()
        TaskStore.save(context, tasks.toList())
        TaskScheduler.cancelTask(context, editingId)
        val savedTask = tasks[index]
        TaskScheduler.scheduleTask(context, savedTask)
        clearTaskForm()
        Toast.makeText(context, "已保存 ${savedTask.displayWithCode()}", Toast.LENGTH_SHORT).show()
        return true
    }

    // 新增任务：用默认值创建后立即进入全屏编辑对话框，
    // 用户在对话框内配置时间与步骤，无需先在列表页填表。
    fun addNewTaskAndEdit() {
        if (editingRequestCode != null) persistEditingSteps()
        val newCode = TaskStore.nextRequestCode(tasks)
        val created = TaskConfig(
            requestCode = newCode,
            startHour = 8,
            startMinute = 0,
            endHour = 9,
            endMinute = 0,
            weekdayOnly = true,
            skipHolidays = true,
            scheduleEnabled = true,
            label = ""
        )
        tasks.add(created)
        ActionStepStore.saveForTask(context, newCode, ActionStep.freshDefaultSteps())
        TaskStore.save(context, tasks.toList())
        loadTaskToForm(created)
        showEditorDialog = true
    }

    if (showEditorDialog) {
        val editingId = editingRequestCode
        if (editingId != null) {
            TaskEditorDialog(
                isNewTask = false,
                requestCode = editingId,
                taskSubtitle = tasks.find { it.requestCode == editingId }?.displayTitle(),
                label = label,
                onLabelChange = { label = it },
                scheduleEnabled = scheduleEnabled,
                onScheduleEnabledChange = { scheduleEnabled = it },
                startHour = startHour,
                startMinute = startMinute,
                endHour = endHour,
                endMinute = endMinute,
                onStartHourChange = { startHour = it },
                onStartMinuteChange = { startMinute = it },
                onEndHourChange = { endHour = it },
                onEndMinuteChange = { endMinute = it },
                weekdayOnly = weekdayOnly,
                onWeekdayOnlyChange = { weekdayOnly = it },
                skipHolidays = skipHolidays,
                onSkipHolidaysChange = { skipHolidays = it },
                steps = executionSteps,
                stepsHeaderSubtitle = "${taskLabelForCode(tasks, editingId)} · 步骤仅属于当前任务",
                onTestStepFrom = { index ->
                    persistEditingSteps()
                    val loaded = ActionStepStore.loadForTask(context, editingId)
                    FeishuTask.start(context, loaded, index)
                    Toast.makeText(
                        context,
                        "从 #${editingId} 步骤 ${index + 1} 开始",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onRecordGesture = { stepId -> startGestureRecord(stepId) },
                onRecordFreeGesture = { startFreeGestureRecord() },
                canSave = executionSteps.isNotEmpty(),
                onSave = { saveEditingTaskAndExit() },
                onDismiss = { clearTaskForm() }
            )
        }
    }

    taskPendingDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { taskPendingDelete = null },
            title = { Text("删除任务") },
            text = {
                Text("确定删除 ${task.displayWithCode()}？\n删除后编号 #${task.requestCode} 不会复用，相关执行步骤一并清除。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTask(task)
                        taskPendingDelete = null
                        Toast.makeText(context, "已删除 #${task.requestCode}", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { taskPendingDelete = null }) {
                    Text("取消")
                }
            }
        )
    }

    StartupPermissionFlow(
        accessibilityConnected = accessibilityConnected,
        screenshotReady = screenshotAuthReady,
        phase = startupPermissionPhase,
        onPhaseChange = { startupPermissionPhase = it },
        onDismissSession = {
            startupDismissedSession = true
            startupFlowPending = false
            startupPermissionPhase = StartupPermissionPhase.Done
        },
        onStartSetup = { startPermissionSetup() }
    )

    OemKeepAliveWizard(
        phase = oemWizardPhase,
        onPhaseChange = { oemWizardPhase = it },
        onDismissSession = {
            oemDismissedSession = true
            oemFlowPending = false
            oemWizardPhase = OemKeepAlivePhase.Done
        },
        onBeginExternalFlow = { oemFlowPending = true },
        onOpenAutoStart = onOpenHuaweiAutoStart,
        onOpenBatteryWhitelist = onOpenBatteryWhitelist,
        onMarkCompleted = {
            OemKeepAliveStore.markAcknowledged(context)
            oemKeepAliveAcknowledged = true
            oemFlowPending = false
        }
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ScheduledUtil") },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "返回首页"
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text("首页") }
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text("任务") }
                )
                Tab(
                    selected = pagerState.currentPage == 2,
                    onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                    text = { Text("设置") }
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1
            ) { page ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                when (page) {
                    0 -> {
                        HomePermissionBanner(
                            accessibilityConnected = accessibilityConnected,
                            screenshotReady = screenshotAuthReady,
                            onFixPermissions = {
                                startupDismissedSession = false
                                startPermissionSetup()
                            }
                        )

                        if (needsOemKeepAliveBanner()) {
                            HomeOemKeepAliveBanner(
                                onStartWizard = {
                                    oemDismissedSession = false
                                    oemWizardPhase = OemKeepAlivePhase.Overview
                                }
                            )
                        }

                        CompactStatusCard(
                            accessibilityStatus = accessibilityStatus,
                            exactAlarmEnabled = exactAlarmEnabled,
                            taskCount = tasks.size,
                            onRefresh = { refreshStatus() }
                        )

                        RemoteControlPanel(
                            tasks = tasks,
                            scope = scope,
                            onRemoteActivity = { remoteLogRefreshKey++ }
                        )

                        RemoteExecutionLogPanel(refreshKey = remoteLogRefreshKey)

                        ImmediateExecutePanel(
                            tasks = tasks,
                            onRunTask = { runTaskNow(it) }
                        )

                        ExecutionLogPanel(refreshKey = logRefreshKey)
                    }

                    1 -> {
                        SectionHeader(
                            title = "任务管理",
                            subtitle = "任务可有定时，也可仅立即执行 / 远程触发"
                        )

                        if (tasks.isEmpty()) {
                            Card {
                                Text(
                                    "暂无任务，在下方添加后点保存。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        tasks.forEach { task ->
                            val isEditing = editingRequestCode == task.requestCode
                            TaskItemCard(
                                task = task,
                                isEditing = isEditing,
                                onEdit = { openTaskEditor(task) },
                                onCopy = { copyTask(task) },
                                onRunNow = { runTaskNow(task) },
                                onDelete = { taskPendingDelete = task }
                            )
                        }

                        HorizontalDivider()
                        SectionHeader(
                            title = if (editingRequestCode != null) "编辑任务" else "添加任务",
                            subtitle = if (editingRequestCode != null) {
                                "配置定时与执行步骤后点保存"
                            } else {
                                "填写信息后添加到列表"
                            }
                        )

                        val editingCode = editingRequestCode
                        if (editingCode != null) {
                            TaskNumberBadge(
                                requestCode = editingCode,
                                large = true,
                                subtitle = tasks.find { it.requestCode == editingCode }?.displayTitle(),
                                label = "当前任务编号（不可修改）"
                            )
                        } else {
                            val nextCode = previewNextTaskCode(tasks)
                            TaskNumberBadge(
                                requestCode = nextCode,
                                large = true,
                                subtitle = "添加到列表后固定为此编号；iPhone 远程打卡填 task=$nextCode",
                                label = "新任务将分配编号"
                            )
                        }

                        OutlinedTextField(
                            value = label,
                            onValueChange = { label = it },
                            label = { Text("备注（可选）") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = scheduleEnabled,
                                onCheckedChange = { scheduleEnabled = it }
                            )
                            Text("启用定时闹钟（关闭则仅立即执行 / 远程触发）")
                        }

                        if (scheduleEnabled) {
                            TimeRangeFields(
                                startHour = startHour,
                                startMinute = startMinute,
                                endHour = endHour,
                                endMinute = endMinute,
                                onStartHourChange = { startHour = it },
                                onStartMinuteChange = { startMinute = it },
                                onEndHourChange = { endHour = it },
                                onEndMinuteChange = { endMinute = it }
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = weekdayOnly, onCheckedChange = { weekdayOnly = it })
                                Text("仅工作日执行")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = skipHolidays, onCheckedChange = { skipHolidays = it })
                                Text("跳过法定节假日（含调休长假）")
                            }
                        }

                        if (editingRequestCode == null) {
                            Button(
                                onClick = {
                                    val (sh, sm, eh, em) = if (scheduleEnabled) {
                                        val parsed = parseTimeRange(
                                            startHour, startMinute, endHour, endMinute
                                        )
                                        if (parsed == null) {
                                            Toast.makeText(
                                                context,
                                                "时间格式无效，请检查 0-23 时、0-59 分",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@Button
                                        }
                                        if (parsed[0] * 60 + parsed[1] > parsed[2] * 60 + parsed[3]) {
                                            Toast.makeText(
                                                context,
                                                "开始时间不能晚于结束时间",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            return@Button
                                        }
                                        parsed
                                    } else {
                                        listOf(8, 0, 8, 0)
                                    }
                                    val newCode = TaskStore.nextRequestCode(tasks)
                                    tasks.add(
                                        TaskConfig(
                                            requestCode = newCode,
                                            startHour = sh,
                                            startMinute = sm,
                                            endHour = eh,
                                            endMinute = em,
                                            weekdayOnly = weekdayOnly,
                                            skipHolidays = skipHolidays,
                                            scheduleEnabled = scheduleEnabled,
                                            label = label.trim()
                                        )
                                    )
                                    ActionStepStore.saveForTask(
                                        context,
                                        newCode,
                                        ActionStep.freshDefaultSteps()
                                    )
                                    loadTaskToForm(tasks.last())
                                    Toast.makeText(
                                        context,
                                        "已添加 #${newCode}，请配置执行步骤后点保存",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("添加到列表")
                            }
                        } else {
                            val code = editingRequestCode!!
                            HorizontalDivider()
                            SectionHeader(
                                title = "执行步骤",
                                subtitle = "${taskLabelForCode(tasks, code)} · 步骤仅属于当前任务"
                            )
                            ExecutionStepsEditor(
                                steps = executionSteps,
                                onTestStepFrom = { index ->
                                    persistEditingSteps()
                                    val steps = ActionStepStore.loadForTask(context, code)
                                    FeishuTask.start(context, steps, index)
                                    Toast.makeText(
                                        context,
                                        "从 #${code} 步骤 ${index + 1} 开始",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onRecordGesture = { stepId -> startGestureRecord(stepId) },
                                onRecordFreeGesture = { startFreeGestureRecord() }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { saveEditingTaskAndExit() },
                                    modifier = Modifier.weight(1f),
                                    enabled = executionSteps.isNotEmpty()
                                ) {
                                    Text("保存")
                                }
                                TextButton(onClick = { clearTaskForm() }) {
                                    Text("取消")
                                }
                            }
                        }

                        Button(
                            onClick = {
                                persistEditingSteps()
                                onPersistAndSchedule(tasks.toList())
                                logRefreshKey++
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = tasks.isNotEmpty()
                        ) {
                            Text("保存并应用")
                        }
                    }

                    2 -> {
                        Text("系统设置", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "建议保持通知栏常驻。华为/荣耀请先完成权限向导。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("运行状态", style = MaterialTheme.typography.titleMedium)
                                StatusRow("无障碍服务", accessibilityStatus)
                                StatusRow("精确闹钟权限", if (exactAlarmEnabled) "已开启" else "未开启")
                                StatusRow("任务数量", "${tasks.size} 个")
                                TextButton(onClick = { refreshStatus() }) {
                                    Text("刷新状态")
                                }
                            }
                        }

                        Card {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("执行选项", style = MaterialTheme.typography.titleMedium)
                                StatusRow(
                                    "截图授权",
                                    if (screenshotAuthReady) "已授权" else "未授权"
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            ScreenshotAuthHelper.requestGrant(context) { intent ->
                                                projectionLauncher.launch(intent)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (screenshotAuthReady) "重新授权" else "授权截图")
                                    }
                                    if (screenshotAuthReady) {
                                        TextButton(
                                            onClick = {
                                                MediaProjectionHolder.clear(context)
                                                screenshotAuthReady = false
                                                Toast.makeText(
                                                    context,
                                                    "已取消截图授权",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        ) {
                                            Text("取消")
                                        }
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = appSettings.screenshotOnFailure,
                                        onCheckedChange = { checked ->
                                            appSettings = appSettings.copy(screenshotOnFailure = checked)
                                            AppSettingsStore.save(context, appSettings)
                                        }
                                    )
                                    Text("步骤失败时自动截图")
                                }
                                Text(
                                    "授权一次后会保持后台截图服务（通知栏可见），关闭 App 也无需重复授权。若系统强杀进程或重启手机，需再授权一次。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Card {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("权限向导", style = MaterialTheme.typography.titleMedium)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TextButton(
                                        onClick = onOpenHuaweiAutoStart,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("自启动")
                                    }
                                    TextButton(
                                        onClick = onOpenBatteryWhitelist,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("电池白名单")
                                    }
                                    TextButton(
                                        onClick = {
                                            onOpenExactAlarm()
                                            exactAlarmEnabled =
                                                AlarmPermissionHelper.canScheduleExactAlarms(context)
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("精确闹钟")
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            if (accessibilityConnected) {
                                                onOpenAccessibility()
                                                refreshStatus()
                                                return@FilledTonalButton
                                            }
                                            val activity = context as? ComponentActivity
                                                ?: return@FilledTonalButton
                                            AccessibilitySetup.openSettingsImmediately(activity)
                                            scope.launch {
                                                AccessibilitySetup.trySilentEnable(activity)
                                                refreshStatus()
                                                onSetupFinished()
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            if (accessibilityConnected) "打开无障碍系统页"
                                            else "一键开启无障碍"
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            val code = editingRequestCode
                                                ?: tasks.firstOrNull()?.requestCode
                                            if (code == null) {
                                                Toast.makeText(
                                                    context,
                                                    "请先在「定时任务」页添加任务",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                return@FilledTonalButton
                                            }
                                            persistEditingSteps()
                                            val steps = ActionStepStore.loadForTask(context, code)
                                            RunLogger.info(context, "Main", "手动测试当前任务", code)
                                            FeishuTask.start(context, steps)
                                            logRefreshKey++
                                            Toast.makeText(
                                                context,
                                                "已测试 #${code}",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("测试当前任务")
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun CompactStatusCard(
    accessibilityStatus: String,
    exactAlarmEnabled: Boolean,
    taskCount: Int,
    onRefresh: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("运行状态", style = MaterialTheme.typography.titleMedium)
            StatusRow("无障碍", accessibilityStatus)
            StatusRow("精确闹钟", if (exactAlarmEnabled) "已开启" else "未开启")
            StatusRow("定时任务", "${taskCount} 个")
            TextButton(onClick = onRefresh) {
                Text("刷新")
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun TaskItemCard(
    task: TaskConfig,
    isEditing: Boolean,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onRunNow: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isEditing) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = if (isEditing) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TaskNumberBadge(
                    requestCode = task.requestCode,
                    label = null,
                    subtitle = null
                )
                InfoChip(
                    text = if (task.scheduleEnabled) "定时" else "手动/远程",
                    highlighted = task.scheduleEnabled
                )
            }
            Text(
                task.displayTitle(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                task.modeSummary(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "远程参数 task=${task.requestCode}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onRunNow,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text("执行", modifier = Modifier.padding(start = 4.dp))
                }
                OutlinedButton(
                    onClick = onEdit,
                    enabled = !isEditing,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(if (isEditing) "编辑中" else "编辑", modifier = Modifier.padding(start = 4.dp))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCopy, enabled = !isEditing) { Text("复制") }
                TextButton(onClick = onDelete) { Text("删除") }
            }
        }
    }
}

@Composable
private fun TimeRangeFields(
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

private fun parseTimeRange(
    startHour: String,
    startMinute: String,
    endHour: String,
    endMinute: String
): List<Int>? {
    val sh = startHour.toIntOrNull() ?: return null
    val sm = startMinute.toIntOrNull() ?: return null
    val eh = endHour.toIntOrNull() ?: return null
    val em = endMinute.toIntOrNull() ?: return null
    if (sh !in 0..23 || eh !in 0..23 || sm !in 0..59 || em !in 0..59) return null
    return listOf(sh, sm, eh, em)
}
