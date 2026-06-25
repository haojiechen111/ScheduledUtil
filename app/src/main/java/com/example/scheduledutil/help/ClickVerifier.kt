package com.example.scheduledutil.help

import android.content.Context
import com.example.scheduledutil.NodeHelper
import com.example.scheduledutil.RunLogger
import kotlinx.coroutines.delay

object ClickVerifier {

    private const val TAG = "ClickVerifier"

    fun hasVerification(goneText: String, appearTexts: List<String>): Boolean =
        goneText.isNotBlank() || appearTexts.isNotEmpty()

    suspend fun waitUntilVisible(
        context: Context,
        text: String,
        timeoutMs: Long,
        requestCode: Int? = null
    ): Boolean {
        if (text.isBlank()) return true
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (NodeHelper.containsText(text)) {
                RunLogger.info(context, TAG, "目标已出现: 「$text」", requestCode)
                return true
            }
            delay(400)
        }
        RunLogger.warn(context, TAG, "等待「$text」出现超时 (${timeoutMs}ms)", requestCode)
        return false
    }

    /**
     * 点击后验证：优先看目标文案是否消失，其次看是否出现成功文案。
     */
    suspend fun waitUntilEffect(
        context: Context,
        goneText: String,
        appearTexts: List<String>,
        timeoutMs: Long,
        requestCode: Int? = null,
    ): Boolean {
        if (!hasVerification(goneText, appearTexts)) return true

        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (goneText.isNotBlank() && !NodeHelper.containsText(goneText)) {
                RunLogger.info(context, TAG, "点击已生效: 「$goneText」已消失", requestCode)
                return true
            }
            val appeared = appearTexts.firstOrNull { NodeHelper.containsText(it) }
            if (appeared != null) {
                RunLogger.info(context, TAG, "点击已生效: 出现「$appeared」", requestCode)
                return true
            }
            delay(400)
        }

        val hint = buildString {
            if (goneText.isNotBlank()) append("「$goneText」仍在页面上")
            if (appearTexts.isNotEmpty()) {
                if (isNotEmpty()) append("；")
                append("未出现 ${appearTexts.joinToString("/")}")
            }
        }
        RunLogger.error(context, TAG, "点击未生效: $hint", requestCode)
        return false
    }
}
