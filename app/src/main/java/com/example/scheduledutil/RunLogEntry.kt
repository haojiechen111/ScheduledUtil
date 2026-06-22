package com.example.scheduledutil

import org.json.JSONObject

data class RunLogEntry(
    val timestampMs: Long,
    val level: String,
    val tag: String,
    val message: String,
    val requestCode: Int? = null,
) {
    fun displayTime(): String = RunLogStore.formatTime(timestampMs)

    fun lineText(): String {
        val code = requestCode?.let { " #$it" }.orEmpty()
        return "${displayTime()} [$level]$code $tag: $message"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("timestampMs", timestampMs)
        put("level", level)
        put("tag", tag)
        put("message", message)
        if (requestCode != null) put("requestCode", requestCode)
    }

    companion object {
        fun fromJson(obj: JSONObject): RunLogEntry = RunLogEntry(
            timestampMs = obj.getLong("timestampMs"),
            level = obj.getString("level"),
            tag = obj.getString("tag"),
            message = obj.getString("message"),
            requestCode = if (obj.has("requestCode")) obj.getInt("requestCode") else null,
        )
    }
}
