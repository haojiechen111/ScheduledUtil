package com.example.scheduledutil

import org.json.JSONObject

data class TaskConfig(

    // 唯一任务ID
    val requestCode: Int,

    // 开始时间
    val startHour: Int,
    val startMinute: Int,

    // 结束时间（固定时间就相同）
    val endHour: Int,
    val endMinute: Int,

    // 是否工作日
    val weekdayOnly: Boolean = true,

    /** 跳过法定节假日（含调休长假） */
    val skipHolidays: Boolean = true,

    /** 启用闹钟定时；关闭则仅支持 App 内立即执行与远程触发 */
    val scheduleEnabled: Boolean = true,

    val label: String = ""
) {

    fun timeRangeText(): String {
        val start = "%02d:%02d".format(startHour, startMinute)
        val end = "%02d:%02d".format(endHour, endMinute)
        return if (start == end) start else "$start ~ $end"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("requestCode", requestCode)
        put("startHour", startHour)
        put("startMinute", startMinute)
        put("endHour", endHour)
        put("endMinute", endMinute)
        put("weekdayOnly", weekdayOnly)
        put("skipHolidays", skipHolidays)
        put("scheduleEnabled", scheduleEnabled)
        put("label", label)
    }

    companion object {
        fun fromJson(obj: JSONObject): TaskConfig = TaskConfig(
            requestCode = obj.getInt("requestCode"),
            startHour = obj.getInt("startHour"),
            startMinute = obj.getInt("startMinute"),
            endHour = obj.getInt("endHour"),
            endMinute = obj.getInt("endMinute"),
            weekdayOnly = obj.optBoolean("weekdayOnly", true),
            skipHolidays = obj.optBoolean("skipHolidays", true),
            scheduleEnabled = obj.optBoolean("scheduleEnabled", true),
            label = obj.optString("label", "")
        )
    }
}