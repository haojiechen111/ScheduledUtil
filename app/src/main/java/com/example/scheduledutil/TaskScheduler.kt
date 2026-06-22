package com.example.scheduledutil

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.scheduledutil.help.AlarmPermissionHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

object TaskScheduler {

    private const val TAG = "TaskScheduler"
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    @SuppressLint("ScheduleExactAlarm")
    fun scheduleTask(context: Context, config: TaskConfig) {
        if (!config.scheduleEnabled) {
            cancelTask(context, config.requestCode)
            RunLogger.info(context, TAG, "任务未启用定时，已跳过闹钟注册", config.requestCode)
            return
        }

        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val intent = Intent(context, TaskReceiver::class.java).apply {
            putExtra("requestCode", config.requestCode)
            putExtra("weekdayOnly", config.weekdayOnly)
            putExtra("skipHolidays", config.skipHolidays)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            config.requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val startTotalMinute = config.startHour * 60 + config.startMinute
        val endTotalMinute = config.endHour * 60 + config.endMinute

        val randomMinute = if (startTotalMinute == endTotalMinute) {
            startTotalMinute
        } else {
            Random.nextInt(startTotalMinute, endTotalMinute)
        }

        val hour = randomMinute / 60
        val minute = randomMinute % 60

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (before(Calendar.getInstance())) {
                add(Calendar.DAY_OF_MONTH, 1)
            }
        }

        val triggerAt = calendar.timeInMillis
        val showIntent = PendingIntent.getActivity(
            context,
            config.requestCode + 50_000,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // setAlarmClock：系统级闹钟，灭屏时唤醒能力最强（华为/荣耀推荐）
        val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerAt, showIntent)
        alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)

        val msg =
            "注册闹钟 任务#${config.requestCode} ${"%02d".format(hour)}:${"%02d".format(minute)} " +
                    "下次触发=${timeFormat.format(Date(triggerAt))} " +
                    "仅工作日=${config.weekdayOnly} 跳过节假日=${config.skipHolidays} " +
                    "精确闹钟=${AlarmPermissionHelper.canScheduleExactAlarms(context)}"
        Log.e(TAG, msg)
        RunLogger.info(context, TAG, msg, config.requestCode)
    }

    fun cancelTask(context: Context, requestCode: Int) {
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, TaskReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
        Log.e(TAG, "已取消任务[$requestCode]")
        RunLogger.info(context, TAG, "已取消闹钟任务", requestCode)
    }

    fun scheduleAll(context: Context, tasks: List<TaskConfig>) {
        tasks.forEach { scheduleTask(context, it) }
    }
}
