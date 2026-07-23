package com.example.scheduledutil

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.example.scheduledutil.help.WakeHelper
import com.example.scheduledutil.remote.RemoteExecutionEntry
import com.example.scheduledutil.remote.RemoteExecutionLogStore
import com.example.scheduledutil.remote.RemoteExecutionStatus
import com.example.scheduledutil.task.ActionExecutor
import kotlinx.coroutines.runBlocking

import java.util.concurrent.atomic.AtomicBoolean

class TaskExecutionService : Service() {

    companion object {
        private const val TAG = "TaskExecutionService"
        private const val CHANNEL_ID = "task_execution_v2"
        private const val NOTIFICATION_ID = 2001

        const val EXTRA_REQUEST_CODE = "requestCode"
        const val EXTRA_SOURCE = "source"
        const val SOURCE_SCHEDULED = "scheduled"
        const val SOURCE_REMOTE = "remote"

        private val running = AtomicBoolean(false)

        fun start(context: Context, requestCode: Int, source: String = SOURCE_SCHEDULED) {
            tryStart(context, requestCode, source)
        }

        /** @return false 表示已有任务在执行（远程场景会由调用方 requeue） */
        fun tryStart(context: Context, requestCode: Int, source: String = SOURCE_SCHEDULED): Boolean {
            if (!running.compareAndSet(false, true)) {
                RunLogger.warn(context, TAG, "已有任务在执行，跳过 #$requestCode", requestCode)
                return false
            }
            val intent = Intent(context, TaskExecutionService::class.java)
                .putExtra(EXTRA_REQUEST_CODE, requestCode)
                .putExtra(EXTRA_SOURCE, source)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                running.set(false)
                RunLogger.error(context, TAG, "启动执行服务失败", requestCode, e)
                return false
            }
            return true
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 关键：通过 startForegroundService() 拉起后，必须在 5 秒内调用
        // startForeground()，否则系统抛 RemoteServiceException 崩溃。
        // 因此无论 requestCode 是否合法，都先进前台再决定是否停止。
        startForegroundCompat(buildNotification("正在准备任务…"))

        val requestCode = intent?.getIntExtra(EXTRA_REQUEST_CODE, -1) ?: -1
        val source = intent?.getStringExtra(EXTRA_SOURCE) ?: SOURCE_SCHEDULED
        if (requestCode < 0) {
            running.set(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
            stopSelf()
            return START_NOT_STICKY
        }

        val isRemote = source == SOURCE_REMOTE
        startForegroundCompat(buildNotification("正在执行任务 #$requestCode…"))

        WakeHelper.wakeScreen(applicationContext)
        val sourceLabel = if (isRemote) "远程触发" else "定时闹钟"
        RunLogger.info(applicationContext, TAG, "前台服务开始执行（$sourceLabel）", requestCode)
        Log.e(TAG, "前台服务开始执行 requestCode=$requestCode source=$source")

        Thread {
            var success = false
            var resultMessage = "执行完成"
            try {
                val steps = ActionStepStore.loadForTask(applicationContext, requestCode)
                RunLogger.info(
                    applicationContext,
                    TAG,
                    "加载 ${steps.size} 个执行步骤",
                    requestCode
                )
                success = runBlocking {
                    ActionExecutor.runSteps(applicationContext, steps, requestCode)
                }
                if (success) {
                    RunLogger.info(applicationContext, TAG, "任务执行完成", requestCode)
                    Log.e(TAG, "任务执行完成 requestCode=$requestCode")
                    resultMessage = "全部步骤执行完成"
                } else {
                    resultMessage = "部分步骤失败或已中止"
                    RunLogger.warn(applicationContext, TAG, resultMessage, requestCode)
                }
            } catch (e: Exception) {
                success = false
                resultMessage = e.message ?: "执行异常"
                RunLogger.error(applicationContext, TAG, "任务执行异常", requestCode, e)
                Log.e(TAG, "任务执行异常 requestCode=$requestCode", e)
            } finally {
                running.set(false)
                if (isRemote) {
                    RemoteExecutionLogStore.append(
                        applicationContext,
                        RemoteExecutionEntry(
                            timestampMs = System.currentTimeMillis(),
                            taskCode = requestCode,
                            status = if (success) {
                                RemoteExecutionStatus.SUCCESS
                            } else {
                                RemoteExecutionStatus.FAILED
                            },
                            message = resultMessage
                        )
                    )
                }
                val doneText = if (success) {
                    "任务 #$requestCode 执行完成"
                } else {
                    "任务 #$requestCode 执行失败"
                }
                notifyDone(doneText)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
            }
        }.start()

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        // Android 14 (API 34) 起，dataSync 类型前台服务必须在 startForeground
        // 时显式传入 FOREGROUND_SERVICE_TYPE，否则会抛异常。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notifyDone(text: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val notification = buildNotification(text, ongoing = false)
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID + 1, notification)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "定时任务执行",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "到点自动执行无障碍流程"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String, ongoing: Boolean = true): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("ScheduledUtil")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("ScheduledUtil")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setOngoing(ongoing)
                .build()
        }
    }
}
