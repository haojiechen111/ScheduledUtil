package com.example.scheduledutil.help

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.example.scheduledutil.ActionStep
import com.example.scheduledutil.AutoAccessibilityService
import com.example.scheduledutil.ExecutionConfig
import com.example.scheduledutil.GestureHelper
import com.example.scheduledutil.RunLogger
import com.example.scheduledutil.UnlockMode
import kotlinx.coroutines.delay
import kotlin.math.min

object UnlockHelper {

    private const val TAG = "UnlockHelper"

    /** 锁屏上切换到密码/PIN 的常见文案（华为/荣耀等） */
    private val PASSWORD_SWITCH_LABELS = listOf(
        "密码",
        "使用密码",
        "输入密码",
        "密码解锁",
        "数字密码",
        "图案密码",
        "图案",
        "PIN",
        "其他方式",
        "换一种",
        "切换解锁",
        "切换方式",
        "换用密码",
    )

    suspend fun wakeAndUnlock(context: Context, step: ActionStep): Boolean {
        WakeHelper.holdScreenOn(context)
        try {
            WakeHelper.wakeScreen(context)
            val wakeWait = maxOf(step.unlockWaitMs, ExecutionConfig.UNLOCK_WAKE_WAIT_MS)
            delay(wakeWait)
            waitForKeyguardUiReady(context)

            val mode = step.unlockModeEnum()
            if (mode in setOf(UnlockMode.PIN, UnlockMode.PASSWORD) && step.unlockSecret.isBlank()) {
                RunLogger.error(
                    context,
                    TAG,
                    "已选择${mode.displayName()}但未填写密码，请在解锁步骤中填写"
                )
                return false
            }

            return when (mode) {
                UnlockMode.WAKE_ONLY -> unlockWakeOnly(context, step)

                UnlockMode.PIN, UnlockMode.PASSWORD,
                UnlockMode.PATTERN_CELLS, UnlockMode.PATTERN_COORDS -> {
                    preparePasswordEntry(context)
                    val entered = when (mode) {
                        UnlockMode.PIN -> enterByKeypad(context, step.unlockSecret)
                        UnlockMode.PASSWORD -> {
                            if (enterPasswordField(step.unlockSecret)) {
                                true
                            } else {
                                enterByKeypad(context, step.unlockSecret)
                            }
                        }
                        UnlockMode.PATTERN_CELLS, UnlockMode.PATTERN_COORDS -> {
                            val points = parsePatternPoints(context, step)
                            if (points.size < 2) {
                                RunLogger.error(context, TAG, "手势点位不足，请配置 patternData")
                                Log.e(TAG, "手势点位不足")
                                false
                            } else {
                                val drawn = GestureHelper.drawPathAndWait(points, step.patternDurationMs)
                                RunLogger.info(context, TAG, "已绘制手势解锁 ${points.size} 点")
                                drawn
                            }
                        }
                        else -> true
                    }
                    if (!entered) return false
                    delay(600)
                    val unlocked = waitUntilUnlocked(context, maxWaitMs = 4_000L)
                    if (!unlocked) {
                        RunLogger.error(context, TAG, "密码/手势输入后仍停留在锁屏")
                    }
                    unlocked
                }
            }
        } finally {
            WakeHelper.releaseHold()
        }
    }

    /** 夜间唤醒后锁屏动画可能较慢，先等到界面可交互再滑 */
    private suspend fun waitForKeyguardUiReady(context: Context) {
        if (KeyguardHelper.isLikelyUnlocked(context)) return

        val deadline = System.currentTimeMillis() + ExecutionConfig.UNLOCK_KEYGUARD_READY_MS
        while (System.currentTimeMillis() < deadline) {
            if (KeyguardHelper.isLikelyUnlocked(context)) return
            if (KeyguardHelper.isSwipeLockScreenShowing(context)) {
                RunLogger.info(context, TAG, "锁屏界面已就绪，开始上滑")
                return
            }
            if (isUnlockKeypadVisible()) return
            if (AutoAccessibilityService.instance?.rootInActiveWindow != null) {
                RunLogger.info(context, TAG, "锁屏节点树已就绪，开始上滑")
                return
            }
            delay(250)
        }
        RunLogger.warn(context, TAG, "等待锁屏界面超时，仍尝试上滑")
    }

    /**
     * 仅亮屏：先上滑；若已出现 PIN 键盘且配置了密码则继续输入（荣耀/华为常见）
     */
    private suspend fun unlockWakeOnly(context: Context, step: ActionStep): Boolean {
        dismissSwipeLock(context)

        if (KeyguardHelper.isLikelyUnlocked(context)) {
            RunLogger.info(context, TAG, "亮屏并上滑解锁成功")
            return true
        }

        if (isUnlockKeypadVisible()) {
            if (step.unlockSecret.isNotBlank()) {
                RunLogger.info(context, TAG, "上滑后已出现密码键盘，继续输入")
                val entered = enterByKeypad(context, step.unlockSecret)
                if (!entered) return false
                delay(600)
                return waitUntilUnlocked(context, maxWaitMs = 4_000L)
            }
            RunLogger.error(
                context,
                TAG,
                "检测到密码输入界面。若手机有密码锁，请把解锁方式改为「数字密码」并填写密码"
            )
            return false
        }

        RunLogger.error(
            context,
            TAG,
            "仍停留在锁屏（无障碍上滑未生效）。请把亮屏等待调到 3500ms；夜间失败多为唤醒后手势派发过早"
        )
        Log.e(TAG, "仍停留在锁屏")
        return false
    }

    /**
     * 荣耀/华为等「上滑解锁」锁屏：系统解锁 + 多种上滑轨迹 + 校验是否已离开锁屏
     */
    private suspend fun dismissSwipeLock(context: Context): Boolean {
        if (KeyguardHelper.isLikelyUnlocked(context)) {
            RunLogger.info(context, TAG, "无需上滑，已不在锁屏")
            return true
        }
        if (isUnlockKeypadVisible()) {
            RunLogger.info(context, TAG, "已处于密码输入界面")
            return true
        }

        val service = AutoAccessibilityService.instance
        if (service == null) {
            RunLogger.error(context, TAG, "无障碍未连接，无法上滑解锁")
            return false
        }

        RunLogger.info(context, TAG, "锁屏检测: ${KeyguardHelper.lockStateDebug(context)}")

        val metrics = service.resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val wf = w.toFloat()
        val hf = h.toFloat()
        val cx = wf / 2f

        if (KeyguardHelper.isFaceUnlockPromptShowing(context)) {
            doubleTapCenter(context)
            delay(500)
        }

        collapseLockScreenNotificationsIfNeeded(context, wf, hf)

        val swipeProfiles = listOf(
            SwipeProfile("右下边缘上滑", wf * 0.93f to hf - 8f, wf * 0.93f to hf * 0.16f, 720L),
            SwipeProfile("左下边缘上滑", wf * 0.07f to hf - 8f, wf * 0.07f to hf * 0.16f, 720L),
            SwipeProfile("底部边缘上滑", cx to hf - 8f, cx to hf * 0.16f, 720L, useEdgePath = true),
            SwipeProfile("底部上滑", cx to hf * 0.94f, cx to hf * 0.18f, 600L),
            SwipeProfile("长距离上滑", cx to hf * 0.90f, cx to hf * 0.12f, 680L),
            SwipeProfile("底部慢滑", cx to hf * 0.97f, cx to hf * 0.30f, 850L),
        )

        repeat(ExecutionConfig.UNLOCK_SWIPE_MAX_ATTEMPTS) { attempt ->
            WakeHelper.wakeScreen(context)
            delay(300)

            val profile = swipeProfiles[attempt % swipeProfiles.size]
            RunLogger.info(context, TAG, "上滑解锁 尝试 ${attempt + 1}: ${profile.name}")
            val drawn = if (profile.useEdgePath) {
                GestureHelper.swipeUpFromBottom(cx, hf, profile.durationMs)
            } else {
                GestureHelper.drawPathAndWait(
                    listOf(profile.start, profile.end),
                    profile.durationMs
                )
            }
            if (!drawn) {
                RunLogger.warn(context, TAG, "无障碍手势未派发或被系统取消（非手指触摸）")
                tryShellSwipeUp(w, h)
            }
            delay(ExecutionConfig.UNLOCK_SWIPE_SETTLE_MS)
            if (KeyguardHelper.isLikelyUnlocked(context)) {
                RunLogger.info(context, TAG, "上滑解锁成功 (${profile.name})")
                return true
            }
            if (isUnlockKeypadVisible()) {
                RunLogger.info(context, TAG, "上滑后进入密码界面 (${profile.name})")
                return true
            }
        }

        if (tryShellSwipeUp(w, h)) {
            delay(ExecutionConfig.UNLOCK_SWIPE_SETTLE_MS)
            if (KeyguardHelper.isLikelyUnlocked(context)) {
                RunLogger.info(context, TAG, "root 命令上滑解锁成功")
                return true
            }
        }

        return KeyguardHelper.isLikelyUnlocked(context) || isUnlockKeypadVisible()
    }

    /**
     * 兜底：锁屏通知展开时，上滑容易打在通知卡片上。
     * 尽力收起，失败也不影响后续上滑尝试。
     */
    private suspend fun collapseLockScreenNotificationsIfNeeded(
        context: Context,
        wf: Float,
        hf: Float
    ) {
        if (!KeyguardHelper.areLockScreenNotificationsExpanded()) return

        val count = KeyguardHelper.countLockScreenNotifications()
        RunLogger.info(context, TAG, "锁屏通知已展开（约 $count 条），尝试收起")

        SystemActionHelper.back()
        delay(ExecutionConfig.UNLOCK_NOTIFICATION_COLLAPSE_MS)
        if (!KeyguardHelper.areLockScreenNotificationsExpanded()) {
            RunLogger.info(context, TAG, "返回键已收起锁屏通知")
            return
        }

        GestureHelper.click(wf * 0.5f, hf * 0.24f)
        delay(ExecutionConfig.UNLOCK_NOTIFICATION_COLLAPSE_MS)
        if (!KeyguardHelper.areLockScreenNotificationsExpanded()) {
            RunLogger.info(context, TAG, "点击时钟区域已收起锁屏通知")
            return
        }

        GestureHelper.drawPathAndWait(
            listOf(wf * 0.5f to hf * 0.18f, wf * 0.5f to hf * 0.48f),
            400L
        )
        delay(ExecutionConfig.UNLOCK_NOTIFICATION_COLLAPSE_MS)
        if (!KeyguardHelper.areLockScreenNotificationsExpanded()) {
            RunLogger.info(context, TAG, "下滑已收起锁屏通知")
        } else {
            RunLogger.info(context, TAG, "通知仍展开，继续从屏幕边缘上滑")
        }
    }

    private fun tryShellSwipeUp(screenWidth: Int, screenHeight: Int): Boolean {
        if (!ShellHelper.canUseRoot()) return false
        val x = screenWidth / 2
        val y1 = screenHeight - 60
        val y2 = (screenHeight * 0.18).toInt()
        return ShellHelper.runSu("input swipe $x $y1 $x $y2 700")
    }

    private suspend fun waitUntilUnlocked(context: Context, maxWaitMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            if (KeyguardHelper.isLikelyUnlocked(context)) return true
            delay(350)
        }
        return KeyguardHelper.isLikelyUnlocked(context)
    }

    private data class SwipeProfile(
        val name: String,
        val start: Pair<Float, Float>,
        val end: Pair<Float, Float>,
        val durationMs: Long,
        val useEdgePath: Boolean = false,
    )

    /**
     * 从人脸/息屏提示页进入可输入密码的界面
     */
    private suspend fun preparePasswordEntry(context: Context) {
        RunLogger.info(context, TAG, "开始准备密码解锁界面")
        dismissSwipeLock(context)
        delay(700)
        doubleTapCenter(context)
        delay(600)

        if (switchToPasswordEntry(context)) {
            RunLogger.info(context, TAG, "已切换到密码输入界面")
            delay(500)
            return
        }

        tapPasswordHintArea()
        delay(700)
        if (switchToPasswordEntry(context)) {
            RunLogger.info(context, TAG, "点击底部后已切换到密码界面")
            delay(500)
            return
        }

        if (isUnlockKeypadVisible()) {
            RunLogger.info(context, TAG, "检测到数字键盘，继续输入")
        } else {
            RunLogger.warn(
                context,
                TAG,
                "未找到「密码」入口，仍尝试输入（若失败请在系统设置关闭人脸优先或改用手势坐标）"
            )
        }
        delay(400)
    }

    private suspend fun doubleTapCenter(context: Context) {
        val service = AutoAccessibilityService.instance ?: return
        val metrics = service.resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val cy = metrics.heightPixels * 0.42f
        RunLogger.info(context, TAG, "双击屏幕（应对人脸解锁提示）")
        GestureHelper.doubleClick(cx, cy)
        delay(400)
    }

    private fun switchToPasswordEntry(context: Context): Boolean {
        if (isUnlockKeypadVisible()) return true

        for (label in PASSWORD_SWITCH_LABELS) {
            if (clickByLabel(label)) {
                RunLogger.info(context, TAG, "点击: $label")
                if (isUnlockKeypadVisible()) return true
            }
        }
        return isUnlockKeypadVisible()
    }

    /** 荣耀/华为「密码」链接常在屏幕下方 */
    private suspend fun tapPasswordHintArea() {
        val service = AutoAccessibilityService.instance ?: return
        val metrics = service.resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val y = metrics.heightPixels * 0.88f
        GestureHelper.click(cx, y)
    }

    fun isUnlockKeypadVisible(): Boolean {
        val service = AutoAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        if (KeyguardHelper.isSwipeLockScreenShowing(service)) return false
        if (findFirstEditable(root) != null) return true
        return countClickableDigitKeys(root) >= 6
    }

    private fun countClickableDigitKeys(root: AccessibilityNodeInfo): Int {
        var count = 0
        traverse(root) { node ->
            if (!node.isClickable && !node.isFocusable) return@traverse
            val text = node.text?.toString()?.trim().orEmpty()
            if (text.length == 1 && text[0] in '0'..'9') {
                count++
            }
        }
        return count
    }

    private fun countVisibleDigits(root: AccessibilityNodeInfo): Int =
        ('0'..'9').count { digit ->
            root.findAccessibilityNodeInfosByText(digit.toString()).isNotEmpty()
        }

    private fun clickByLabel(label: String): Boolean {
        val service = AutoAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false

        root.findAccessibilityNodeInfosByText(label).let { nodes ->
            if (performClickOnNodes(nodes)) return true
        }
        return traverseAndClick(root) { node ->
            val t = node.text?.toString().orEmpty()
            val d = node.contentDescription?.toString().orEmpty()
            t.contains(label) || d.contains(label)
        }
    }

    private suspend fun enterByKeypad(context: Context, secret: String): Boolean {
        if (secret.isBlank()) {
            RunLogger.error(context, TAG, "数字密码为空")
            return false
        }
        if (!isUnlockKeypadVisible()) {
            RunLogger.warn(context, TAG, "未检测到完整键盘，将尝试节点+坐标兜底输入")
        }

        var failedKeys = 0
        for (ch in secret) {
            if (!clickKeyWithFallback(context, ch)) {
                RunLogger.warn(context, TAG, "未能点击按键: $ch")
                failedKeys++
            }
            delay(280)
        }
        delay(400)
        clickConfirmKey()

        val success = failedKeys == 0
        if (success) {
            RunLogger.info(context, TAG, "PIN 输入完成")
        } else {
            RunLogger.error(context, TAG, "PIN 输入失败，${failedKeys}/${secret.length} 个按键未成功")
        }
        return success
    }

    private suspend fun clickKeyWithFallback(context: Context, ch: Char): Boolean {
        repeat(ExecutionConfig.UNLOCK_KEY_RETRIES + 1) { attempt ->
            if (attempt > 0) delay(350)
            if (clickKey(ch)) return true

            val service = AutoAccessibilityService.instance ?: return false
            val metrics = service.resources.displayMetrics
            val coords = pinDigitToCoordinates(
                ch,
                metrics.widthPixels,
                metrics.heightPixels
            ) ?: return false

            if (attempt == 0) {
                RunLogger.info(context, TAG, "节点未命中，坐标兜底点击: $ch")
            }
            GestureHelper.click(coords.first, coords.second)
            delay(220)
            return true
        }
        return false
    }

    /** 标准 3×4 数字键盘布局（锁屏 PIN 常见位置） */
    fun pinDigitToCoordinates(
        digit: Char,
        screenWidth: Int,
        screenHeight: Int
    ): Pair<Float, Float>? {
        val positions = mapOf(
            '1' to (0 to 0), '2' to (1 to 0), '3' to (2 to 0),
            '4' to (0 to 1), '5' to (1 to 1), '6' to (2 to 1),
            '7' to (0 to 2), '8' to (1 to 2), '9' to (2 to 2),
            '0' to (1 to 3),
        )
        val (col, row) = positions[digit] ?: return null
        val spacingX = screenWidth * 0.22f
        val spacingY = screenHeight * 0.085f
        val centerX = screenWidth / 2f
        val centerY = screenHeight * 0.58f
        val startX = centerX - spacingX
        val startY = centerY - spacingY * 1.2f
        return (startX + col * spacingX) to (startY + row * spacingY)
    }

    private fun enterPasswordField(password: String): Boolean {
        if (password.isBlank()) return false
        val service = AutoAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        val field = findFirstEditable(root) ?: return false

        field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                password
            )
        }
        val set = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (set) {
            delaySync(300)
            clickConfirmKey()
        }
        return set
    }

    private fun clickKey(ch: Char): Boolean {
        val key = ch.toString()
        val service = AutoAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false

        root.findAccessibilityNodeInfosByText(key).let { nodes ->
            if (performClickOnNodes(nodes)) return true
        }
        findNodesByDescription(root, key).let { nodes ->
            if (performClickOnNodes(nodes)) return true
        }
        return traverseAndClick(root) { node ->
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            text == key || desc == key
        }
    }

    private fun clickConfirmKey(): Boolean {
        val service = AutoAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        val labels = listOf("确认", "确定", "OK", "Enter", "完成", "解锁", "下一步", "继续")
        for (label in labels) {
            val nodes = root.findAccessibilityNodeInfosByText(label)
            if (performClickOnNodes(nodes)) return true
        }
        return traverseAndClick(root) { node ->
            val t = node.text?.toString().orEmpty()
            val d = node.contentDescription?.toString().orEmpty()
            labels.any { t.contains(it) || d.contains(it) }
        }
    }

    private fun performClickOnNodes(nodes: List<AccessibilityNodeInfo>): Boolean {
        for (node in nodes) {
            val target = findClickable(node) ?: node
            if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            val parent = node.parent
            if (parent != null && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        return false
    }

    private fun findClickable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var current = node
        while (current != null) {
            if (current.isClickable) return current
            current = current.parent
        }
        return null
    }

    private fun findNodesByDescription(
        root: AccessibilityNodeInfo,
        desc: String
    ): List<AccessibilityNodeInfo> {
        val result = mutableListOf<AccessibilityNodeInfo>()
        traverse(root) { node ->
            val d = node.contentDescription?.toString().orEmpty()
            if (d == desc || d.contains(desc)) result.add(node)
        }
        return result
    }

    private fun findFirstEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        traverse(root) { node ->
            if (found != null) return@traverse
            if (node.isEditable || node.className?.toString()
                    ?.contains("EditText", ignoreCase = true) == true
            ) {
                found = node
            }
        }
        return found
    }

    private fun traverseAndClick(
        root: AccessibilityNodeInfo,
        matcher: (AccessibilityNodeInfo) -> Boolean
    ): Boolean {
        var clicked = false
        traverse(root) { node ->
            if (!clicked && matcher(node)) {
                val target = findClickable(node) ?: node
                clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        }
        return clicked
    }

    private fun traverse(root: AccessibilityNodeInfo, block: (AccessibilityNodeInfo) -> Unit) {
        block(root)
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            traverse(child, block)
        }
    }

    private fun delaySync(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }

    fun parsePatternPoints(context: Context, step: ActionStep): List<Pair<Float, Float>> {
        val data = step.patternData.trim()
        if (data.isEmpty()) return emptyList()

        return when (step.unlockModeEnum()) {
            UnlockMode.PATTERN_COORDS -> parseCoordPattern(data)
            UnlockMode.PATTERN_CELLS -> {
                val dm = context.resources.displayMetrics
                parseCellPattern(data, dm.widthPixels, dm.heightPixels)
            }
            else -> emptyList()
        }
    }

    private fun parseCoordPattern(data: String): List<Pair<Float, Float>> =
        data.split(";").mapNotNull { segment ->
            val parts = segment.trim().split(",")
            if (parts.size != 2) return@mapNotNull null
            val x = parts[0].trim().toFloatOrNull() ?: return@mapNotNull null
            val y = parts[1].trim().toFloatOrNull() ?: return@mapNotNull null
            x to y
        }

    private fun parseCellPattern(
        data: String,
        screenWidth: Int,
        screenHeight: Int
    ): List<Pair<Float, Float>> =
        data.split(",").mapNotNull { token ->
            val cell = token.trim().toIntOrNull() ?: return@mapNotNull null
            cellToCoordinates(cell, screenWidth, screenHeight)
        }

    fun cellToCoordinates(cell: Int, screenWidth: Int, screenHeight: Int): Pair<Float, Float> {
        val index = (cell - 1).coerceIn(0, 8)
        val row = index / 3
        val col = index % 3
        val spacing = min(screenWidth, screenHeight) * 0.11f
        val centerX = screenWidth / 2f
        val centerY = screenHeight * 0.56f
        val startX = centerX - spacing
        val startY = centerY - spacing
        return (startX + col * spacing) to (startY + row * spacing)
    }
}
