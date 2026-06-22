package com.example.scheduledutil

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.scheduledutil.help.AccessibilityHelper
import com.example.scheduledutil.help.HolidayHelper
import com.example.scheduledutil.help.WakeHelper

class TaskReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "TaskReceiver"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        try {
            val requestCode = intent?.getIntExtra("requestCode", 0) ?: 0
            RunLogger.info(context, TAG, "收到定时闹钟广播", requestCode)
            Log.e(TAG, "收到定时任务广播 requestCode=$requestCode")

            val weekdayOnly = intent?.getBooleanExtra("weekdayOnly", true) ?: true
            val skipHolidays = intent?.getBooleanExtra("skipHolidays", true) ?: true
            val skipReason = HolidayHelper.shouldSkipToday(context, weekdayOnly, skipHolidays)
            if (skipReason != null) {
                RunLogger.warn(context, TAG, "$skipReason（已注册下次）", requestCode)
                Log.e(TAG, skipReason)
                reschedule(context, requestCode)
                return
            }

            AccessibilityHelper.tryGrantAndEnable(context)
            if (!AccessibilityHelper.isConnected()) {
                val status = AccessibilityHelper.status(context)
                val message = when (status) {
                    AccessibilityHelper.ServiceStatus.DISABLED ->
                        "无障碍服务未开启，无法自动点击（请点「无障碍设置」开启）"
                    AccessibilityHelper.ServiceStatus.ENABLED_NOT_RUNNING ->
                        "无障碍已开启但服务未运行，将等待连接（请检查是否被系统杀掉）"
                    AccessibilityHelper.ServiceStatus.CONNECTED -> null
                }
                if (message != null) {
                    RunLogger.error(context, TAG, message, requestCode)
                }
            }

            WakeHelper.wakeScreen(context)
            TaskExecutionService.start(context, requestCode, TaskExecutionService.SOURCE_SCHEDULED)
            RunLogger.info(context, TAG, "已启动前台执行服务", requestCode)
            Log.e(TAG, "已启动前台执行服务")

            reschedule(context, requestCode)
        } finally {
            pendingResult.finish()
        }
    }

    private fun reschedule(context: Context, requestCode: Int) {
        val config = TaskStore.load(context).find { it.requestCode == requestCode }
        if (config != null) {
            TaskScheduler.scheduleTask(context, config)
            RunLogger.info(context, TAG, "已注册下一次闹钟", requestCode)
            Log.e(TAG, "已注册下次闹钟 requestCode=$requestCode")
        } else {
            RunLogger.warn(context, TAG, "未找到任务配置，无法注册下次闹钟", requestCode)
        }
    }
}
