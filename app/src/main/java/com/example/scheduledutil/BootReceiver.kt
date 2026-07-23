package com.example.scheduledutil



import android.content.BroadcastReceiver

import android.content.Context

import android.content.Intent

import android.os.Build

import android.util.Log

import com.example.scheduledutil.help.AccessibilityHelper

import com.example.scheduledutil.help.MediaProjectionHolder



class BootReceiver : BroadcastReceiver() {



    override fun onReceive(context: Context, intent: Intent?) {

        if (intent?.action != Intent.ACTION_BOOT_COMPLETED &&

            intent?.action != Intent.ACTION_LOCKED_BOOT_COMPLETED

        ) {

            return

        }



        val tasks = TaskStore.load(context)

        Log.i("BootReceiver", "开机完成，重新注册定时任务 ${tasks.size} 个")

        RunLogger.info(context, "BootReceiver", "开机完成，重新注册 ${tasks.size} 个定时任务")

        if (tasks.isNotEmpty()) {

            TaskScheduler.scheduleAll(context, tasks)

            ActionStepStore.ensureAllTasksHaveSteps(

                context,

                tasks.map { it.requestCode }

            )

        }

        AccessibilityHelper.tryGrantAndEnable(context)

        MediaProjectionHolder.tryRestoreSession(context)



        // LOCKED_BOOT_COMPLETED 阶段设备尚未解锁（Direct Boot），此时
        // 后台启动前台服务在 Android 12+ 会抛 ForegroundServiceStartNotAllowedException，
        // 因此仅在 BOOT_COMPLETED（用户已解锁）时启动常驻前台服务。

        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {

            KeepAliveService.restartPolling(context)

        }

    }

}

