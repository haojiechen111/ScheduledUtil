package com.example.scheduledutil.ui

import com.example.scheduledutil.TaskConfig
import com.example.scheduledutil.TaskStore

fun TaskConfig.displayTitle(): String =
    label.ifBlank {
        if (scheduleEnabled) timeRangeText() else "立即执行任务"
    }

fun TaskConfig.modeSummary(): String =
    if (scheduleEnabled) {
        buildString {
            append(if (weekdayOnly) "定时 · 仅工作日" else "定时 · 每天")
            if (skipHolidays) append(" · 跳过节假日")
            append(" · ")
            append(timeRangeText())
        }
    } else {
        "仅立即执行 / 远程触发"
    }

/** 如 #1002 上班打卡 */
fun TaskConfig.displayWithCode(): String = "#$requestCode ${displayTitle()}"

fun taskLabelForCode(tasks: List<TaskConfig>, requestCode: Int): String {
    val task = tasks.find { it.requestCode == requestCode }
    return if (task != null) task.displayWithCode() else "#$requestCode"
}

/** 新建任务时将分配的下一个编号 */
fun previewNextTaskCode(tasks: List<TaskConfig>): Int =
    TaskStore.nextRequestCode(tasks)
