package com.example.scheduledutil.feishu

import android.content.Context
import android.util.Log
import com.example.scheduledutil.RunLogger
import com.example.scheduledutil.TaskExecutionService

object FeishuCommandPoller {

    private const val TAG = "FeishuCommandPoller"

    sealed class PollResult {
        data object Skipped : PollResult()
        data object NoCommand : PollResult()
        data class Executed(val taskCode: Int, val text: String) : PollResult()
        data class Error(val message: String) : PollResult()
        data class Connected(val chatName: String? = null) : PollResult()
    }

    fun pollOnce(context: Context): PollResult {
        val config = FeishuConfigStore.load(context)
        if (!config.enabled) return PollResult.Skipped
        if (!config.isConfigured()) {
            return PollResult.Error("请先填写 App ID / Secret / 群 Chat ID")
        }

        return try {
            val token = FeishuApiClient.getTenantAccessToken(config.appId, config.appSecret)
            val messages = FeishuApiClient.listRecentMessages(token, config.chatId)

            val newUserMessages = messages
                .filter { it.fromUser && it.createTimeMs > config.lastProcessedTimeMs }
                .sortedBy { it.createTimeMs }

            if (newUserMessages.isEmpty()) {
                return PollResult.NoCommand
            }

            var latestTime = config.lastProcessedTimeMs
            var executed: PollResult? = null

            for (msg in newUserMessages) {
                latestTime = maxOf(latestTime, msg.createTimeMs)
                val taskCode = FeishuCommandParser.parseTaskCode(msg.text, config.defaultTaskCode)
                if (taskCode != null) {
                    RunLogger.info(context, TAG, "飞书指令: 「${msg.text}」→ 任务 #$taskCode")
                    TaskExecutionService.start(context.applicationContext, taskCode)
                    executed = PollResult.Executed(taskCode, msg.text)
                }
            }

            FeishuConfigStore.save(context, config.copy(lastProcessedTimeMs = latestTime))

            executed ?: PollResult.NoCommand
        } catch (e: FeishuApiClient.FeishuApiException) {
            Log.w(TAG, "飞书 API 错误", e)
            PollResult.Error(e.message ?: "飞书 API 错误")
        } catch (e: Exception) {
            Log.w(TAG, "飞书轮询失败", e)
            PollResult.Error(e.message ?: "网络错误")
        }
    }

    fun testConnection(context: Context): PollResult {
        val config = FeishuConfigStore.load(context)
        if (!config.isConfigured()) {
            return PollResult.Error("请先填写 App ID / Secret")
        }
        return try {
            FeishuApiClient.getTenantAccessToken(config.appId, config.appSecret)
            if (config.chatId.isBlank()) {
                val chats = FeishuApiClient.listChats(
                    FeishuApiClient.getTenantAccessToken(config.appId, config.appSecret)
                )
                if (chats.isEmpty()) {
                    PollResult.Error("Token 正常，但未找到机器人所在的群。请先建群并拉机器人")
                } else {
                    PollResult.Error("Token 正常。可用群: ${chats.joinToString { it.name }}")
                }
            } else {
                pollOnce(context).let {
                    if (it is PollResult.Error) it else PollResult.Connected()
                }
            }
        } catch (e: Exception) {
            PollResult.Error(e.message ?: "连接失败")
        }
    }
}
