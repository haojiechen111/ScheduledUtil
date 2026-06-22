package com.example.scheduledutil.task

import android.content.Context
import android.util.Log
import com.example.scheduledutil.ActionStep
import com.example.scheduledutil.AppLauncher
import com.example.scheduledutil.ExecutionConfig
import com.example.scheduledutil.NodeHelper
import com.example.scheduledutil.RunLogger
import com.example.scheduledutil.StepType
import com.example.scheduledutil.GestureHelper
import com.example.scheduledutil.help.AccessibilityHelper
import com.example.scheduledutil.help.GesturePathCodec
import com.example.scheduledutil.help.ScreenshotHelper
import com.example.scheduledutil.help.UnlockHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object ActionExecutor {

    private const val TAG = "ActionExecutor"

    fun start(context: Context, steps: List<ActionStep>, fromIndex: Int = 0) {
        val slice = steps.drop(fromIndex.coerceAtLeast(0))
        if (slice.isEmpty()) {
            RunLogger.warn(context, TAG, "无步骤可执行")
            return
        }

        CoroutineScope(Dispatchers.Default).launch {
            try {
                runSteps(context, slice, null)
            } catch (e: Exception) {
                RunLogger.error(context, TAG, "执行失败", throwable = e)
            }
        }
    }

    suspend fun runSteps(
        context: Context,
        steps: List<ActionStep>,
        requestCode: Int? = null
    ): Boolean {
        val accessibilityReady =
            AccessibilityHelper.waitUntilConnected(context, requestCode = requestCode)
        if (!accessibilityReady) {
            RunLogger.error(
                context,
                TAG,
                "无障碍服务未连接，后续点击步骤将全部失败",
                requestCode
            )
        } else {
            RunLogger.info(context, TAG, "无障碍服务已连接", requestCode)
        }

        RunLogger.info(context, TAG, "开始执行 ${steps.size} 个步骤", requestCode)

        var anyFailed = false
        var justLaunchedApp = false
        var launchedPackage = ""

        for ((index, step) in steps.withIndex()) {
            val stepNo = "${index + 1}/${steps.size}"
            val clickTimeout = resolveClickTimeout(step, justLaunchedApp)
            val nextStep = steps.getOrNull(index + 1)
            val nextClickText =
                if (nextStep?.type == StepType.CLICK_TEXT) nextStep.clickText else ""
            val success = runStepWithRetry(
                context,
                step,
                stepNo,
                requestCode,
                clickTimeout,
                justLaunchedApp,
                launchedPackage,
                nextClickText
            )

            when (step.type) {
                StepType.LAUNCH_APP -> {
                    justLaunchedApp = success
                    launchedPackage = if (success) step.packageName else ""
                }
                StepType.CLICK_TEXT -> {
                    if (success) justLaunchedApp = false
                }
                else -> Unit
            }

            if (!success) {
                anyFailed = true
                onStepFailed(context, step, stepNo, requestCode)
                if (step.type == StepType.WAKE_UNLOCK && ExecutionConfig.ABORT_ON_UNLOCK_FAILURE) {
                    RunLogger.error(
                        context,
                        TAG,
                        "解锁失败，已中止后续步骤",
                        requestCode
                    )
                    return false
                }
                RunLogger.warn(
                    context,
                    TAG,
                    "步骤 $stepNo 未成功，继续后续步骤",
                    requestCode
                )
            }
        }

        if (anyFailed) {
            RunLogger.warn(context, TAG, "部分步骤未成功", requestCode)
        } else {
            RunLogger.info(context, TAG, "全部步骤执行结束", requestCode)
        }
        return !anyFailed
    }

    private fun onStepFailed(
        context: Context,
        step: ActionStep,
        stepNo: String,
        requestCode: Int?
    ) {
        val label = step.label.ifBlank { step.summary() }
        val path = ScreenshotHelper.captureOnFailure(
            context,
            requestCode,
            "步骤${stepNo}_$label"
        )
        if (path != null) {
            RunLogger.info(context, TAG, "失败截图: $path", requestCode)
        }
    }

    private fun resolveClickTimeout(step: ActionStep, afterLaunch: Boolean): Long {
        if (step.type != StepType.CLICK_TEXT) return step.timeoutMs
        return if (afterLaunch) {
            maxOf(step.timeoutMs, ExecutionConfig.POST_LAUNCH_MIN_TIMEOUT_MS)
        } else {
            step.timeoutMs
        }
    }

    private suspend fun runStepWithRetry(
        context: Context,
        step: ActionStep,
        stepNo: String,
        requestCode: Int?,
        clickTimeout: Long,
        afterLaunch: Boolean,
        launchedPackage: String,
        nextClickText: String
    ): Boolean {
        repeat(ExecutionConfig.STEP_MAX_RETRIES) { attempt ->
            if (attempt > 0) {
                RunLogger.warn(
                    context,
                    TAG,
                    "步骤 $stepNo 重试 ${attempt + 1}/${ExecutionConfig.STEP_MAX_RETRIES}",
                    requestCode
                )
                delay(ExecutionConfig.STEP_RETRY_DELAY_MS)
                if (!AccessibilityHelper.isConnected()) {
                    AccessibilityHelper.waitUntilConnected(context, requestCode = requestCode)
                }
            } else {
                RunLogger.info(context, TAG, "步骤 $stepNo: ${step.summary()}", requestCode)
            }

            if (executeStep(
                    context,
                    step,
                    requestCode,
                    clickTimeout,
                    afterLaunch && attempt == 0,
                    launchedPackage,
                    nextClickText
                )
            ) {
                return true
            }
        }

        RunLogger.error(
            context,
            TAG,
            "步骤 $stepNo 在 ${ExecutionConfig.STEP_MAX_RETRIES} 次尝试后仍失败",
            requestCode
        )
        return false
    }

    private suspend fun executeStep(
        context: Context,
        step: ActionStep,
        requestCode: Int?,
        clickTimeout: Long,
        waitAppReady: Boolean,
        launchedPackage: String,
        nextClickText: String
    ): Boolean {
        return when (step.type) {
            StepType.LAUNCH_APP -> {
                val ok = AppLauncher.launchApp(context, step.packageName)
                if (!ok) {
                    RunLogger.error(context, TAG, "启动应用失败: ${step.packageName}", requestCode)
                    return false
                }
                val ready = AppLauncher.waitUntilReady(
                    step.packageName,
                    listOfNotNull(nextClickText.takeIf { it.isNotBlank() }),
                    ExecutionConfig.APP_READY_WAIT_MS
                )
                if (!ready) {
                    RunLogger.warn(
                        context,
                        TAG,
                        "应用前台/界面未在 ${ExecutionConfig.APP_READY_WAIT_MS}ms 内就绪，仍继续",
                        requestCode
                    )
                }
                if (step.delayMs > 0) delay(step.delayMs)
                true
            }

            StepType.DELAY -> {
                delay(step.delayMs)
                true
            }

            StepType.CLICK_TEXT -> {
                if (waitAppReady && launchedPackage.isNotBlank()) {
                    AppLauncher.waitUntilReady(
                        launchedPackage,
                        listOf(step.clickText),
                        ExecutionConfig.APP_READY_WAIT_MS
                    )
                }
                NodeHelper.dismissCommonOverlays()
                val clicked = waitAndClick(context, step, requestCode, clickTimeout)
                if (step.delayMs > 0) delay(step.delayMs)
                clicked
            }

            StepType.SYSTEM_ACTION -> {
                step.systemActionKind().run()
                if (step.delayMs > 0) delay(step.delayMs)
                true
            }

            StepType.WAKE_UNLOCK -> {
                val ok = UnlockHelper.wakeAndUnlock(context, step)
                if (!ok) {
                    RunLogger.error(context, TAG, "解锁步骤失败", requestCode)
                } else {
                    RunLogger.info(context, TAG, "解锁步骤完成", requestCode)
                }
                if (step.delayMs > 0) delay(step.delayMs)
                ok
            }

            StepType.SCREENSHOT -> {
                val name = step.label.ifBlank { "截图" }
                val path = ScreenshotHelper.captureStep(context, requestCode, name)
                if (path == null) {
                    RunLogger.warn(context, TAG, "截图步骤未成功: $name", requestCode)
                    return false
                }
                if (step.delayMs > 0) delay(step.delayMs)
                true
            }

            StepType.CLICK_COORD -> {
                if (step.fallbackX == 0f && step.fallbackY == 0f) {
                    RunLogger.error(context, TAG, "坐标点击未设置有效坐标", requestCode)
                    return false
                }
                GestureHelper.click(step.fallbackX, step.fallbackY)
                RunLogger.info(
                    context,
                    TAG,
                    "坐标点击 (${step.fallbackX.toInt()}, ${step.fallbackY.toInt()})",
                    requestCode
                )
                if (step.delayMs > 0) delay(step.delayMs)
                true
            }

            StepType.GESTURE -> {
                val points = GesturePathCodec.parse(step.patternData)
                if (points.isEmpty()) {
                    RunLogger.error(context, TAG, "手势步骤未录制路径", requestCode)
                    return false
                }
                val duration = step.patternDurationMs.coerceAtLeast(100L)
                if (points.size == 1) {
                    GestureHelper.click(points[0].first, points[0].second)
                    RunLogger.info(
                        context,
                        TAG,
                        "手势点击 (${points[0].first.toInt()}, ${points[0].second.toInt()})",
                        requestCode
                    )
                } else {
                    GestureHelper.drawPath(points, duration)
                    RunLogger.info(
                        context,
                        TAG,
                        "手势滑动 ${points.size} 点 · ${duration}ms",
                        requestCode
                    )
                }
                delay(duration + 200L)
                if (step.delayMs > 0) delay(step.delayMs)
                true
            }
        }
    }

    private suspend fun waitAndClick(
        context: Context,
        step: ActionStep,
        requestCode: Int?,
        timeoutMs: Long
    ): Boolean {
        val start = System.currentTimeMillis()
        var lastLog = 0L

        while (System.currentTimeMillis() - start < timeoutMs) {
            val success = NodeHelper.clickText(
                text = step.clickText,
                viewId = step.viewId,
                fallbackX = step.fallbackX,
                fallbackY = step.fallbackY,
                useFallback = step.useFallback
            )
            if (success) {
                RunLogger.info(context, TAG, "点击成功: ${step.clickText}", requestCode)
                return true
            }
            val elapsed = System.currentTimeMillis() - start
            if (elapsed - lastLog > 5000) {
                RunLogger.info(
                    context,
                    TAG,
                    "等待「${step.clickText}」… ${elapsed / 1000}s",
                    requestCode
                )
                lastLog = elapsed
            }
            delay(800)
        }

        RunLogger.error(
            context,
            TAG,
            "点击超时: 「${step.clickText}」(${timeoutMs}ms)",
            requestCode
        )
        return false
    }
}
