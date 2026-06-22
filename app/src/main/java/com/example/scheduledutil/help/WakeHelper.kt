package com.example.scheduledutil.help

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import android.util.Log

object WakeHelper {

    private const val TAG = "WakeHelper"

    @SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    fun wakeScreen(context: Context) {
        try {
            val powerManager =
                context.getSystemService(Context.POWER_SERVICE) as PowerManager

            val wakeLock = powerManager.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                        or PowerManager.ACQUIRE_CAUSES_WAKEUP
                        or PowerManager.ON_AFTER_RELEASE,
                "ScheduledUtil:WakeScreen"
            )
            wakeLock.acquire(15_000L)
            Log.e(TAG, "屏幕已唤醒")
        } catch (e: Exception) {
            Log.e(TAG, "唤醒屏幕失败", e)
        }
    }
}
