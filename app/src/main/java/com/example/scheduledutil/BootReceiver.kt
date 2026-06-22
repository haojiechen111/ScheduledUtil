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



        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            try {

                context.startForegroundService(Intent(context, KeepAliveService::class.java))

            } catch (e: Exception) {

                Log.w("BootReceiver", "开机启动 KeepAliveService 失败（Android 12+ 可能需先打开 App）", e)

            }

        }

        KeepAliveService.restartPolling(context)

    }

}

