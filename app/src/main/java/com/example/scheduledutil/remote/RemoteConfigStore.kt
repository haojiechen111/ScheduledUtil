package com.example.scheduledutil.remote

import android.content.Context
import java.net.URLEncoder

data class RemoteConfig(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val deviceId: String = "",
    val token: String = "",
    val pollIntervalSec: Int = 30,
    val defaultTaskCode: Int = 0,
) {
    fun isConfigured(): Boolean =
        baseUrl.isNotBlank() && deviceId.isNotBlank() && token.isNotBlank()

    fun pollUrl(): String {
        val base = baseUrl.trim().removeSuffix("/")
        return "$base/poll?device=${encode(deviceId)}&token=${encode(token)}"
    }

    fun triggerUrl(taskCode: Int): String? {
        if (!isConfigured() || taskCode <= 0) return null
        val base = baseUrl.trim().removeSuffix("/")
        return "$base/trigger?device=${encode(deviceId)}&token=${encode(token)}&task=$taskCode"
    }

    fun requeueUrl(taskCode: Int, triggeredAt: Long): String? {
        if (!isConfigured() || taskCode <= 0) return null
        val base = baseUrl.trim().removeSuffix("/")
        val tsPart = if (triggeredAt > 0) "&ts=$triggeredAt" else ""
        return "$base/requeue?device=${encode(deviceId)}&token=${encode(token)}&task=$taskCode$tsPart"
    }

    fun healthUrl(): String? {
        if (baseUrl.isBlank()) return null
        return "${baseUrl.trim().removeSuffix("/")}/health"
    }

    fun peekUrl(): String? {
        if (!isConfigured()) return null
        val base = baseUrl.trim().removeSuffix("/")
        return "$base/peek?device=${encode(deviceId)}&token=${encode(token)}"
    }

    fun selftestUrl(taskCode: Int): String? {
        if (!isConfigured() || taskCode <= 0) return null
        val base = baseUrl.trim().removeSuffix("/")
        return "$base/selftest?device=${encode(deviceId)}&token=${encode(token)}&task=$taskCode"
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())
}

object RemoteConfigStore {

    private const val PREFS = "remote_control"

    fun load(context: Context): RemoteConfig {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var deviceId = prefs.getString("device_id", null)
        if (deviceId.isNullOrBlank()) {
            deviceId = "phone-${java.util.UUID.randomUUID().toString().take(8)}"
            prefs.edit().putString("device_id", deviceId).apply()
        }
        return RemoteConfig(
            enabled = prefs.getBoolean("enabled", false),
            baseUrl = prefs.getString("base_url", "").orEmpty(),
            deviceId = deviceId,
            token = prefs.getString("token", "").orEmpty(),
            pollIntervalSec = prefs.getInt("poll_interval_sec", 30).coerceIn(15, 300),
            defaultTaskCode = prefs.getInt("default_task_code", 0),
        )
    }

    fun save(context: Context, config: RemoteConfig) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("enabled", config.enabled)
            .putString("base_url", config.baseUrl.trim())
            .putString("device_id", config.deviceId.trim())
            .putString("token", config.token.trim())
            .putInt("poll_interval_sec", config.pollIntervalSec.coerceIn(15, 300))
            .putInt("default_task_code", config.defaultTaskCode)
            .apply()
    }
}
