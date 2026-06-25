package com.example.scheduledutil.help

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import android.util.Log

object WakeHelper {

    private const val TAG = "WakeHelper"

    private var holdLock: PowerManager.WakeLock? = null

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
            Log.i(TAG, "屏幕已唤醒")
        } catch (e: Exception) {
            Log.e(TAG, "唤醒屏幕失败", e)
        }
    }

    /** 解锁全程保持亮屏，避免夜间定时触发时滑到一半灭屏 */
    @SuppressLint("WakelockTimeout")
    @Suppress("DEPRECATION")
    fun holdScreenOn(context: Context) {
        try {
            releaseHold()
            val powerManager =
                context.getSystemService(Context.POWER_SERVICE) as PowerManager
            holdLock = powerManager.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                        or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "ScheduledUtil:UnlockHold"
            ).also { it.acquire(60_000L) }
        } catch (e: Exception) {
            Log.e(TAG, "保持亮屏失败", e)
        }
    }

    fun releaseHold() {
        try {
            holdLock?.let { lock ->
                if (lock.isHeld) lock.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "释放亮屏锁失败", e)
        } finally {
            holdLock = null
        }
    }
}
