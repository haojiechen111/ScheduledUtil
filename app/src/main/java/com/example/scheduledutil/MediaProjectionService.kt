package com.example.scheduledutil

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import com.example.scheduledutil.help.MediaProjectionHolder
import com.example.scheduledutil.help.MediaProjectionStore

/**
 * 截图授权前台服务：getMediaProjection 前必须先 startForeground；
 * 用户刚授权时在 Activity 中绑定，冷启动时从本地恢复。
 */
class MediaProjectionService : Service() {

    @Volatile
    var isForegroundActive: Boolean = false
        private set

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    @SuppressLint("ForegroundServiceType")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_PREPARE -> prepareForeground()
            ACTION_RESTORE -> restoreFromStore()
            else -> {
                stopSelf()
                START_NOT_STICKY
            }
        }
    }

    private fun prepareForeground(): Int {
        startForegroundIfNeeded()
        isForegroundActive = true
        sendBroadcast(Intent(ACTION_FOREGROUND_READY).setPackage(packageName))
        return START_STICKY
    }

    private fun restoreFromStore(): Int {
        val saved = MediaProjectionStore.load(this) ?: run {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundIfNeeded()
        isForegroundActive = true
        return bindProjectionFromStore(saved.first, saved.second)
    }

    private fun bindProjectionFromStore(resultCode: Int, data: Intent): Int {
        return try {
            val mgr = getSystemService(MediaProjectionManager::class.java)
            val projection = mgr.getMediaProjection(resultCode, data)
            MediaProjectionHolder.attach(projection, this)
            sendBroadcast(Intent(ACTION_READY).setPackage(packageName))
            START_STICKY
        } catch (e: Exception) {
            RunLogger.error(applicationContext, TAG, "恢复截图授权失败: ${e.message}", throwable = e)
            MediaProjectionStore.clear(this)
            MediaProjectionHolder.detach(silent = true)
            stopSelf()
            START_NOT_STICKY
        }
    }

    @SuppressLint("ForegroundServiceType")
    private fun startForegroundIfNeeded() {
        if (isForegroundActive) return
        ensureChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
        isForegroundActive = true
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        isForegroundActive = false
        if (MediaProjectionHolder.isHeldBy(this)) {
            MediaProjectionHolder.detach(silent = true)
        }
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "截图服务",
            NotificationManager.IMPORTANCE_LOW
        )
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("截图已授权")
                .setContentText("保持后台即可复用，无需每次打开都授权")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("截图已授权")
                .setContentText("保持后台即可复用")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .build()
        }
    }

    companion object {
        private const val TAG = "MediaProjectionService"

        @Volatile
        var instance: MediaProjectionService? = null
            private set

        const val ACTION_READY = "com.example.scheduledutil.MEDIA_PROJECTION_READY"
        const val ACTION_FOREGROUND_READY = "com.example.scheduledutil.MEDIA_PROJECTION_FG_READY"
        private const val ACTION_PREPARE = "prepare_foreground"
        private const val ACTION_RESTORE = "restore_saved_grant"
        private const val CHANNEL_ID = "media_projection"
        private const val NOTIFICATION_ID = 3001

        fun startPrepare(context: Context) {
            val intent = Intent(context, MediaProjectionService::class.java).apply {
                action = ACTION_PREPARE
            }
            startServiceInternal(context, intent)
        }

        fun startRestore(context: Context) {
            if (MediaProjectionHolder.isReady()) return
            val intent = Intent(context, MediaProjectionService::class.java).apply {
                action = ACTION_RESTORE
            }
            startServiceInternal(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MediaProjectionService::class.java))
        }

        private fun startServiceInternal(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
