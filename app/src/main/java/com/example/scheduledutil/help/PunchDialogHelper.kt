package com.example.scheduledutil.help

import android.content.Context
import com.example.scheduledutil.GestureHelper
import com.example.scheduledutil.NodeHelper
import com.example.scheduledutil.RunLogger
import kotlinx.coroutines.delay

/**
 * 飞书打卡底部弹窗（如「早退打卡」）：中线以上为蒙层，点蒙层关闭。
 *
 * 打卡步骤内最多处理 2 次弹窗，不循环重试：
 * 1. 第 1 次：关弹窗 → 点击打卡（仅一次）
 * 2. 第 2 次：关弹窗 → 本步骤结束，继续后续流程
 */
object PunchDialogHelper {

    private const val TAG = "PunchDialogHelper"

    private val BOTTOM_SHEET_HINTS = listOf(
        "早退打卡",
        "迟到打卡",
    )

    fun hasBottomSheetDialog(): Boolean =
        BOTTOM_SHEET_HINTS.any { NodeHelper.containsText(it) }

    fun findBottomSheetHint(): String? =
        BOTTOM_SHEET_HINTS.firstOrNull { NodeHelper.containsText(it) }

    /**
     * 打卡步骤内处理一次弹窗。
     * @param punchAfterDismiss 第 1 次关弹窗后是否执行打卡手势
     * @return [PunchDialogOutcome] 告知调用方下一步
     */
    suspend fun handleInPunchStep(
        context: Context,
        requestCode: Int?,
        dismissalCount: Int,
        punchAfterDismiss: suspend () -> Boolean
    ): PunchDialogOutcome {
        val hint = findBottomSheetHint() ?: return PunchDialogOutcome.NO_DIALOG

        val nextCount = dismissalCount + 1
        RunLogger.info(
            context,
            TAG,
            "弹窗第 $nextCount 次：检测到「$hint」，点击上蒙层关闭",
            requestCode
        )
        dismissBottomSheetOnce(context, requestCode, hint)
        delay(400)

        if (nextCount >= 2) {
            RunLogger.warn(
                context,
                TAG,
                "弹窗第 2 次已关闭，跳过打卡验证，继续后续步骤",
                requestCode
            )
            return PunchDialogOutcome.STOP_STEP_CONTINUE_FLOW
        }

        if (!punchAfterDismiss()) {
            RunLogger.error(context, TAG, "关弹窗后打卡手势失败", requestCode)
            return PunchDialogOutcome.PUNCH_FAILED
        }
        RunLogger.info(context, TAG, "关弹窗后已点击打卡", requestCode)
        return PunchDialogOutcome.PUNCHED
    }

    /** 点击一次主蒙层位置；必要时再补一次，不多点 */
    private suspend fun dismissBottomSheetOnce(
        context: Context,
        requestCode: Int?,
        hint: String
    ) {
        val points = NodeHelper.upperScrimTapPoints()
        val primary = points.firstOrNull() ?: (540f to 650f)
        RunLogger.info(
            context,
            TAG,
            "点击蒙层: (${primary.first.toInt()}, ${primary.second.toInt()})",
            requestCode
        )
        GestureHelper.click(primary.first, primary.second)
        delay(550)
        if (!NodeHelper.containsText(hint)) return

        val backup = points.getOrNull(1)
        if (backup != null) {
            RunLogger.info(
                context,
                TAG,
                "蒙层未关闭，补点: (${backup.first.toInt()}, ${backup.second.toInt()})",
                requestCode
            )
            GestureHelper.click(backup.first, backup.second)
            delay(550)
        }
    }

    enum class PunchDialogOutcome {
        NO_DIALOG,
        PUNCHED,
        PUNCH_FAILED,
        /** 第 2 次弹窗：关闭后结束打卡步骤，继续后面流程 */
        STOP_STEP_CONTINUE_FLOW,
    }
}
