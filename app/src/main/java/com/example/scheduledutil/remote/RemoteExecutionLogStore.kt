package com.example.scheduledutil.remote

import android.content.Context
import com.example.scheduledutil.RunLogStore
import org.json.JSONArray
import org.json.JSONObject

enum class RemoteExecutionStatus {
    RECEIVED,
    SUCCESS,
    FAILED,
}

data class RemoteExecutionEntry(
    val timestampMs: Long,
    val taskCode: Int,
    val status: RemoteExecutionStatus,
    val message: String,
) {
    fun lineText(): String {
        val time = RunLogStore.formatTime(timestampMs)
        val label = when (status) {
            RemoteExecutionStatus.RECEIVED -> "收到"
            RemoteExecutionStatus.SUCCESS -> "成功"
            RemoteExecutionStatus.FAILED -> "失败"
        }
        return "$time  $label  #$taskCode  $message"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("timestampMs", timestampMs)
        put("taskCode", taskCode)
        put("status", status.name)
        put("message", message)
    }

    companion object {
        fun fromJson(obj: JSONObject): RemoteExecutionEntry = RemoteExecutionEntry(
            timestampMs = obj.getLong("timestampMs"),
            taskCode = obj.getInt("taskCode"),
            status = RemoteExecutionStatus.valueOf(obj.getString("status")),
            message = obj.optString("message", ""),
        )
    }
}

object RemoteExecutionLogStore {

    private const val PREFS = "remote_execution_log"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 80
    private val lock = Any()

    fun append(context: Context, entry: RemoteExecutionEntry) {
        synchronized(lock) {
            val list = loadInternal(context).toMutableList()
            list.add(0, entry)
            while (list.size > MAX_ENTRIES) list.removeAt(list.lastIndex)
            saveInternal(context, list)
        }
    }

    fun load(context: Context): List<RemoteExecutionEntry> =
        synchronized(lock) { loadInternal(context) }

    fun clear(context: Context) {
        synchronized(lock) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ENTRIES)
                .apply()
        }
    }

    private fun loadInternal(context: Context): List<RemoteExecutionEntry> {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    add(RemoteExecutionEntry.fromJson(array.getJSONObject(i)))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveInternal(context: Context, list: List<RemoteExecutionEntry>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES, array.toString())
            .apply()
    }
}
