package com.example.scheduledutil

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object TaskStore {

    private const val PREFS = "scheduled_tasks"
    private const val KEY_TASKS = "tasks"

    fun load(context: Context): List<TaskConfig> {
        val json = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TASKS, null)
            ?: return emptyList()

        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    add(TaskConfig.fromJson(array.getJSONObject(i)))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(context: Context, tasks: List<TaskConfig>) {
        val array = JSONArray()
        tasks.forEach { array.put(it.toJson()) }
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TASKS, array.toString())
            .apply()
    }

    fun nextRequestCode(tasks: List<TaskConfig>): Int =
        (tasks.maxOfOrNull { it.requestCode } ?: 1000) + 1

    fun exists(context: Context, requestCode: Int): Boolean =
        load(context).any { it.requestCode == requestCode }
}
