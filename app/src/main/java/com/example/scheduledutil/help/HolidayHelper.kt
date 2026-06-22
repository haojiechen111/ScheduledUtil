package com.example.scheduledutil.help

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object HolidayHelper {

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private var holidays: Set<String>? = null
    private var workdays: Set<String>? = null

    fun ensureLoaded(context: Context) {
        if (holidays != null) return
        synchronized(this) {
            if (holidays != null) return
            try {
                val json = context.assets.open("holidays_cn.json")
                    .bufferedReader()
                    .use { it.readText() }
                val obj = JSONObject(json)
                holidays = jsonArrayToSet(obj.getJSONArray("holidays"))
                workdays = jsonArrayToSet(obj.getJSONArray("workdays"))
            } catch (_: Exception) {
                holidays = emptySet()
                workdays = emptySet()
            }
        }
    }

    fun todayKey(): String = dateFormat.format(Calendar.getInstance().time)

    fun isPublicHoliday(context: Context, dateKey: String = todayKey()): Boolean {
        ensureLoaded(context)
        return holidays!!.contains(dateKey)
    }

    /** 调休工作日：本为周末但需上班 */
    fun isMakeUpWorkday(context: Context, dateKey: String = todayKey()): Boolean {
        ensureLoaded(context)
        return workdays!!.contains(dateKey)
    }

    /**
     * 定时任务是否应在今天跳过。
     * - [weekdayOnly]：周六日跳过，但调休工作日不跳过
     * - [skipHolidays]：法定节假日跳过（含调休后的长假）
     */
    fun shouldSkipToday(
        context: Context,
        weekdayOnly: Boolean,
        skipHolidays: Boolean
    ): String? {
        val today = todayKey()
        val cal = Calendar.getInstance()
        val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val isWeekend = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY

        if (skipHolidays && isPublicHoliday(context, today)) {
            return "今天是法定节假日，跳过执行"
        }
        if (weekdayOnly && isWeekend && !isMakeUpWorkday(context, today)) {
            return "今天是周末，跳过执行"
        }
        return null
    }

    private fun jsonArrayToSet(array: org.json.JSONArray): Set<String> {
        val set = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            set.add(array.getString(i))
        }
        return set
    }
}
