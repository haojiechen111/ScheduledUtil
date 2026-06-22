package com.example.scheduledutil

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ActionStepStore {

    private const val PREFS = "action_steps"
    private const val KEY_BY_TASK = "steps_by_task"
    private const val LEGACY_KEY = "steps"

    /**
     * 将旧版全局步骤迁移为每个任务各一份独立副本
     */
    fun migrate(context: Context, taskRequestCodes: List<Int>) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_BY_TASK) || taskRequestCodes.isEmpty()) return

        val legacyJson = prefs.getString(LEGACY_KEY, null) ?: return
        val legacySteps = parseStepsArray(legacyJson)
        if (legacySteps.isEmpty()) return

        val map = mutableMapOf<Int, List<ActionStep>>()
        taskRequestCodes.forEach { code ->
            map[code] = ActionStep.independentCopy(legacySteps)
        }
        saveAll(context, map)
        prefs.edit().remove(LEGACY_KEY).apply()
    }

    fun hasTask(context: Context, requestCode: Int): Boolean =
        loadAllMap(context).containsKey(requestCode)

    fun loadForTask(context: Context, requestCode: Int): List<ActionStep> {
        val stored = loadAllMap(context)[requestCode]
        return if (stored != null) {
            ActionStep.independentCopy(stored)
        } else {
            ActionStep.freshDefaultSteps()
        }
    }

    fun saveForTask(context: Context, requestCode: Int, steps: List<ActionStep>) {
        val map = loadAllMap(context).toMutableMap()
        map[requestCode] = steps
        saveAll(context, map)
    }

    /** 同步写入，避免手势录制等场景读到未落盘的数据 */
    fun saveForTaskSync(context: Context, requestCode: Int, steps: List<ActionStep>) {
        val map = loadAllMap(context).toMutableMap()
        map[requestCode] = steps
        saveAll(context, map, sync = true)
    }

    fun deleteForTask(context: Context, requestCode: Int) {
        val map = loadAllMap(context).toMutableMap()
        map.remove(requestCode)
        saveAll(context, map)
    }

    fun ensureAllTasksHaveSteps(context: Context, requestCodes: List<Int>) {
        val map = loadAllMap(context).toMutableMap()
        var changed = false
        requestCodes.forEach { code ->
            if (!map.containsKey(code)) {
                map[code] = ActionStep.freshDefaultSteps()
                changed = true
            }
        }
        if (changed) saveAll(context, map)
    }

    private fun loadAllMap(context: Context): Map<Int, List<ActionStep>> {
        val json = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_BY_TASK, null)
            ?: return emptyMap()

        return try {
            val root = JSONObject(json)
            buildMap {
                root.keys().forEach { key ->
                    val code = key.toIntOrNull() ?: return@forEach
                    val array = root.getJSONArray(key)
                    put(code, parseStepsFromArray(array))
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun saveAll(context: Context, map: Map<Int, List<ActionStep>>, sync: Boolean = false) {
        val root = JSONObject()
        map.forEach { (code, steps) ->
            val array = JSONArray()
            steps.forEach { array.put(it.toJson()) }
            root.put(code.toString(), array)
        }
        val editor = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BY_TASK, root.toString())
        if (sync) editor.commit() else editor.apply()
    }

    private fun parseStepsArray(json: String): List<ActionStep> =
        try {
            parseStepsFromArray(JSONArray(json))
        } catch (_: Exception) {
            emptyList()
        }

    private fun parseStepsFromArray(array: JSONArray): List<ActionStep> =
        buildList {
            for (i in 0 until array.length()) {
                add(ActionStep.fromJson(array.getJSONObject(i)))
            }
        }
}
