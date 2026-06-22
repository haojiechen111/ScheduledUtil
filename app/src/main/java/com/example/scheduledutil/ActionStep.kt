package com.example.scheduledutil

import org.json.JSONObject
import java.util.UUID

enum class StepType {
    LAUNCH_APP,
    DELAY,
    CLICK_TEXT,
    CLICK_COORD,
    GESTURE,
    SYSTEM_ACTION,
    WAKE_UNLOCK,
    SCREENSHOT;

    fun displayName(): String = when (this) {
        LAUNCH_APP -> "启动应用"
        DELAY -> "等待"
        CLICK_TEXT -> "点击文字"
        CLICK_COORD -> "坐标点击"
        GESTURE -> "记忆手势"
        SYSTEM_ACTION -> "系统操作"
        WAKE_UNLOCK -> "亮屏解锁"
        SCREENSHOT -> "截图"
    }

    companion object {
        fun fromString(value: String): StepType =
            entries.find { it.name == value } ?: CLICK_TEXT
    }
}

data class ActionStep(
    val id: String = UUID.randomUUID().toString(),
    val type: StepType = StepType.CLICK_TEXT,
    val label: String = "",
    val packageName: String = "",
    val delayMs: Long = 3000L,
    val clickText: String = "",
    val viewId: String = "",
    val fallbackX: Float = 0f,
    val fallbackY: Float = 0f,
    val useFallback: Boolean = false,
    val timeoutMs: Long = 15000L,
    val systemAction: String = SystemActionKind.HOME.name,
    val unlockMode: String = UnlockMode.WAKE_ONLY.name,
    val unlockSecret: String = "",
    val patternData: String = "",
    val unlockWaitMs: Long = 1200L,
    val patternDurationMs: Long = 800L,
) {

    fun systemActionKind(): SystemActionKind = SystemActionKind.fromString(systemAction)

    fun unlockModeEnum(): UnlockMode = UnlockMode.fromString(unlockMode)

    fun summary(): String = when (type) {
        StepType.LAUNCH_APP -> "启动 $packageName · 后等待 ${delayMs}ms"
        StepType.DELAY -> "等待 ${delayMs}ms"
        StepType.CLICK_TEXT -> buildString {
            append("点击「$clickText」")
            if (viewId.isNotBlank()) append(" · $viewId")
            if (useFallback) append(" · 坐标($fallbackX,$fallbackY)")
            append(" · 后等待 ${delayMs}ms")
        }
        StepType.SYSTEM_ACTION -> "${systemActionKind().displayName()} · 后等待 ${delayMs}ms"
        StepType.WAKE_UNLOCK -> buildString {
            append(unlockModeEnum().displayName())
            when (unlockModeEnum()) {
                UnlockMode.PIN, UnlockMode.PASSWORD ->
                    if (unlockSecret.isNotBlank()) append(" · ****")
                UnlockMode.PATTERN_CELLS, UnlockMode.PATTERN_COORDS ->
                    if (patternData.isNotBlank()) append(" · $patternData")
                else -> Unit
            }
            append(" · 后等待 ${delayMs}ms")
        }
        StepType.SCREENSHOT -> buildString {
            append("截图")
            if (label.isNotBlank()) append(" · $label")
            append(" · 后等待 ${delayMs}ms")
        }
        StepType.CLICK_COORD -> buildString {
            append("点击坐标 (${fallbackX.toInt()},${fallbackY.toInt()})")
            append(" · 后等待 ${delayMs}ms")
        }
        StepType.GESTURE -> buildString {
            append("手势")
            if (patternData.isNotBlank()) {
                append(" · ")
                append(com.example.scheduledutil.help.GesturePathCodec.describe(patternData))
            } else {
                append(" · 未录制")
            }
            append(" · ${patternDurationMs}ms · 后等待 ${delayMs}ms")
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.name)
        put("label", label)
        put("packageName", packageName)
        put("delayMs", delayMs)
        put("clickText", clickText)
        put("viewId", viewId)
        put("fallbackX", fallbackX.toDouble())
        put("fallbackY", fallbackY.toDouble())
        put("useFallback", useFallback)
        put("timeoutMs", timeoutMs)
        put("systemAction", systemAction)
        put("unlockMode", unlockMode)
        put("unlockSecret", unlockSecret)
        put("patternData", patternData)
        put("unlockWaitMs", unlockWaitMs)
        put("patternDurationMs", patternDurationMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): ActionStep = ActionStep(
            id = obj.optString("id", UUID.randomUUID().toString()),
            type = StepType.fromString(obj.optString("type", StepType.CLICK_TEXT.name)),
            label = obj.optString("label", ""),
            packageName = obj.optString("packageName", ""),
            delayMs = obj.optLong("delayMs", 3000L),
            clickText = obj.optString("clickText", ""),
            viewId = obj.optString("viewId", ""),
            fallbackX = obj.optDouble("fallbackX", 0.0).toFloat(),
            fallbackY = obj.optDouble("fallbackY", 0.0).toFloat(),
            useFallback = obj.optBoolean("useFallback", false),
            timeoutMs = obj.optLong("timeoutMs", 15000L),
            systemAction = obj.optString("systemAction", SystemActionKind.HOME.name),
            unlockMode = obj.optString("unlockMode", UnlockMode.WAKE_ONLY.name),
            unlockSecret = obj.optString("unlockSecret", ""),
            patternData = obj.optString("patternData", ""),
            unlockWaitMs = obj.optLong("unlockWaitMs", 1200L),
            patternDurationMs = obj.optLong("patternDurationMs", 800L),
        )

        fun wakeUnlockStep(
            mode: UnlockMode = UnlockMode.WAKE_ONLY,
            secret: String = "",
            pattern: String = "",
            delayMs: Long = 1500L
        ): ActionStep = ActionStep(
            type = StepType.WAKE_UNLOCK,
            label = mode.displayName(),
            unlockMode = mode.name,
            unlockSecret = secret,
            patternData = pattern,
            delayMs = delayMs
        )

        fun systemStep(kind: SystemActionKind, delayMs: Long = 500L): ActionStep = ActionStep(
            type = StepType.SYSTEM_ACTION,
            label = kind.displayName(),
            systemAction = kind.name,
            delayMs = delayMs
        )

        fun screenshotStep(label: String = "截图", delayMs: Long = 500L): ActionStep = ActionStep(
            type = StepType.SCREENSHOT,
            label = label,
            delayMs = delayMs
        )

        fun clickCoordStep(x: Float, y: Float, delayMs: Long = 500L): ActionStep = ActionStep(
            type = StepType.CLICK_COORD,
            label = "坐标点击",
            fallbackX = x,
            fallbackY = y,
            delayMs = delayMs
        )

        fun gestureStep(
            patternData: String = "",
            durationMs: Long = 600L,
            delayMs: Long = 500L
        ): ActionStep = ActionStep(
            type = StepType.GESTURE,
            label = "手势",
            patternData = patternData,
            patternDurationMs = durationMs,
            delayMs = delayMs
        )

        /** 深拷贝一份步骤（新 id），避免多任务共享同一对象 */
        fun independentCopy(source: List<ActionStep>): List<ActionStep> =
            source.map { fromJson(it.toJson()).copy(id = UUID.randomUUID().toString()) }

        fun freshDefaultSteps(): List<ActionStep> = independentCopy(defaultSteps())

        fun defaultSteps(): List<ActionStep> = listOf(
            ActionStep(
                type = StepType.LAUNCH_APP,
                label = "打开飞书",
                packageName = "com.ss.android.lark",
                delayMs = 5000L
            ),
            ActionStep(
                type = StepType.CLICK_TEXT,
                label = "工作台",
                clickText = "工作台",
                viewId = "com.ss.android.lark:id/textItem",
                delayMs = 3000L
            ),
            ActionStep(
                type = StepType.CLICK_TEXT,
                label = "假勤",
                clickText = "假勤",
                viewId = "com.ss.android.lark:id/name",
                delayMs = 3000L
            ),
            ActionStep(
                type = StepType.CLICK_TEXT,
                label = "下班打卡",
                clickText = "下班打卡",
                useFallback = true,
                fallbackX = 540f,
                fallbackY = 1300f,
                delayMs = 3000L
            ),
            systemStep(SystemActionKind.HOME, delayMs = 500L),
        )
    }
}
