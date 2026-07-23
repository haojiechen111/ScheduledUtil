package com.example.scheduledutil



import android.annotation.SuppressLint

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

import androidx.annotation.RequiresApi

import com.example.scheduledutil.remote.RemoteCommandClient

import com.example.scheduledutil.remote.RemoteConfigStore

import kotlinx.coroutines.CoroutineScope

import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.Job

import kotlinx.coroutines.SupervisorJob

import kotlinx.coroutines.cancel

import kotlinx.coroutines.delay

import kotlinx.coroutines.isActive

import kotlinx.coroutines.launch



class KeepAliveService : Service() {



    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var pollJob: Job? = null



    companion object {

        private const val TAG = "KeepAliveService"



        fun restartPolling(context: Context) {

            val intent = Intent(context, KeepAliveService::class.java)

            try {

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

                    context.startForegroundService(intent)

                } else {

                    context.startService(intent)

                }

            } catch (e: Exception) {

                Log.w(TAG, "启动 KeepAliveService 失败", e)

            }

        }

    }



    @RequiresApi(Build.VERSION_CODES.O)

    override fun onCreate() {

        super.onCreate()

        updateNotification()

        startPollingIfEnabled()

    }



    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {

            updateNotification()

        }

        startPollingIfEnabled()

        return START_STICKY

    }



    override fun onTaskRemoved(rootIntent: Intent?) {

        super.onTaskRemoved(rootIntent)

        restartPolling(applicationContext)

    }



    override fun onDestroy() {

        pollJob?.cancel()

        scope.cancel()

        super.onDestroy()

    }



    private fun startPollingIfEnabled() {

        pollJob?.cancel()

        val config = RemoteConfigStore.load(this)

        if (!config.enabled || !config.isConfigured()) return



        pollJob = scope.launch {

            var errorBackoffMs = 0L

            while (isActive) {

                val result = RemoteCommandClient.pollOnce(applicationContext)

                val intervalSec = RemoteConfigStore.load(applicationContext)

                    .pollIntervalSec

                    .coerceIn(15, 300)

                val baseDelayMs = intervalSec * 1000L



                errorBackoffMs = when (result) {

                    is RemoteCommandClient.PollResult.Error -> {

                        (errorBackoffMs.takeIf { it > 0 } ?: 5_000L)

                            .coerceAtMost(baseDelayMs)

                            .let { (it * 2).coerceAtMost(60_000L) }

                    }

                    else -> 0L

                }



                delay(baseDelayMs + errorBackoffMs)

            }

        }

    }



    @SuppressLint("ForegroundServiceType")

    private fun updateNotification() {

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return



        val channelId = "auto_clicker"

        val channel = NotificationChannel(

            channelId,

            "ScheduledUtil 常驻",

            NotificationManager.IMPORTANCE_LOW

        )

        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)



        val config = RemoteConfigStore.load(this)

        val subText = if (config.enabled && config.isConfigured()) {

            "远程监听中 · 每 ${config.pollIntervalSec}s"

        } else {

            "定时任务运行中"

        }



        val notification = Notification.Builder(this, channelId)

            .setContentTitle("ScheduledUtil")

            .setContentText(subText)

            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)

            .setOngoing(true)

            .build()



        // Android 14 (API 34) 起 dataSync 前台服务需显式声明类型

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {

            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        } else {

            startForeground(1, notification)

        }

    }



    override fun onBind(intent: Intent?): IBinder? = null

}

