package com.example.scheduledutil.feishu

import android.content.Context

data class FeishuConfig(
    val enabled: Boolean = false,
    val appId: String = "",
    val appSecret: String = "",
    val chatId: String = "",
    val pollIntervalSec: Int = 30,
    val defaultTaskCode: Int = 0,
    val lastProcessedTimeMs: Long = 0L,
) {
    fun isConfigured(): Boolean =
        appId.isNotBlank() && appSecret.isNotBlank() && chatId.isNotBlank()
}

object FeishuConfigStore {

    private const val PREFS = "feishu_remote"

    fun load(context: Context): FeishuConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return FeishuConfig(
            enabled = prefs.getBoolean("enabled", false),
            appId = prefs.getString("app_id", "").orEmpty(),
            appSecret = prefs.getString("app_secret", "").orEmpty(),
            chatId = prefs.getString("chat_id", "").orEmpty(),
            pollIntervalSec = prefs.getInt("poll_interval_sec", 30).coerceIn(15, 300),
            defaultTaskCode = prefs.getInt("default_task_code", 0),
            lastProcessedTimeMs = prefs.getLong("last_processed_time_ms", 0L),
        )
    }

    fun save(context: Context, config: FeishuConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("enabled", config.enabled)
            .putString("app_id", config.appId.trim())
            .putString("app_secret", config.appSecret.trim())
            .putString("chat_id", config.chatId.trim())
            .putInt("poll_interval_sec", config.pollIntervalSec.coerceIn(15, 300))
            .putInt("default_task_code", config.defaultTaskCode)
            .putLong("last_processed_time_ms", config.lastProcessedTimeMs)
            .apply()
    }

    /** 启用监听时跳过历史消息，只处理之后的新消息 */
    fun markListeningFromNow(context: Context) {
        val current = load(context)
        save(context, current.copy(lastProcessedTimeMs = System.currentTimeMillis()))
    }
}
