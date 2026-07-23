package com.example.scheduledutil.gesture

import android.content.Context
import com.example.scheduledutil.ActionStep
import org.json.JSONArray

/** 手势录制会话：保证从锁屏/后台返回后仍能回到任务步骤编辑页 */
object GestureRecordSessionStore {

    private const val PREFS = "gesture_record_session"
    private const val KEY_REQUEST_CODE = "request_code"
    private const val KEY_STEP_ID = "step_id"
    private const val KEY_STEPS_SNAPSHOT = "steps_snapshot"
    private const val KEY_PENDING_RETURN = "pending_return"
    private const val KEY_RESULT_MESSAGE = "result_message"
    private const val KEY_FREE_MODE = "free_mode"

    fun begin(context: Context, requestCode: Int, stepId: String, steps: List<ActionStep>) {
        val array = JSONArray()
        steps.forEach { array.put(it.toJson()) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_REQUEST_CODE, requestCode)
            .putString(KEY_STEP_ID, stepId)
            .putString(KEY_STEPS_SNAPSHOT, array.toString())
            .putBoolean(KEY_PENDING_RETURN, false)
            .putBoolean(KEY_FREE_MODE, false)
            .remove(KEY_RESULT_MESSAGE)
            .commit()
    }

    /** 自由模式：无固定 stepId，录制期间连续追加多个手势步骤 */
    fun beginFree(context: Context, requestCode: Int, steps: List<ActionStep>) {
        val array = JSONArray()
        steps.forEach { array.put(it.toJson()) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_REQUEST_CODE, requestCode)
            .putString(KEY_STEP_ID, "")
            .putString(KEY_STEPS_SNAPSHOT, array.toString())
            .putBoolean(KEY_PENDING_RETURN, false)
            .putBoolean(KEY_FREE_MODE, true)
            .remove(KEY_RESULT_MESSAGE)
            .commit()
    }

    fun isFreeMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_FREE_MODE, false)

    fun loadStepsSnapshot(context: Context): List<ActionStep>? {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STEPS_SNAPSHOT, null)
            ?: return null
        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    add(ActionStep.fromJson(array.getJSONObject(i)))
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun markPendingReturn(context: Context, requestCode: Int, message: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_REQUEST_CODE, requestCode)
            .putBoolean(KEY_PENDING_RETURN, true)
            .putString(KEY_RESULT_MESSAGE, message)
            .commit()
    }

    data class PendingReturn(
        val requestCode: Int,
        val stepId: String,
        val message: String
    )

    fun peekPendingReturn(context: Context): PendingReturn? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_PENDING_RETURN, false)) return null
        val code = prefs.getInt(KEY_REQUEST_CODE, -1)
        if (code < 0) return null
        val stepId = prefs.getString(KEY_STEP_ID, "").orEmpty()
        val message = prefs.getString(KEY_RESULT_MESSAGE, "").orEmpty()
        return PendingReturn(code, stepId, message)
    }

    fun peekActiveStepId(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_REQUEST_CODE, -1) < 0) return null
        return prefs.getString(KEY_STEP_ID, null)
    }

    fun peekRequestCode(context: Context): Int? {
        val code = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_REQUEST_CODE, -1)
        return if (code >= 0) code else null
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }
}
