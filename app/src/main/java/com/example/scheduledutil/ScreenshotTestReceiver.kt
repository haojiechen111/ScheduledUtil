package com.example.scheduledutil

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.example.scheduledutil.help.ScreenshotHelper

/** adb 测试: am broadcast -a com.example.scheduledutil.TEST_SCREENSHOT */
class ScreenshotTestReceiver : BroadcastReceiver() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        Thread {
            val path = ScreenshotHelper.captureStep(context, 9999, "adb_test")
            val msg = if (path != null) "截图成功: $path" else "截图失败，请先在设置页授权截图"
            RunLogger.info(context, "ScreenshotTest", msg)
            mainHandler.post {
                Toast.makeText(context.applicationContext, msg, Toast.LENGTH_LONG).show()
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION = "com.example.scheduledutil.TEST_SCREENSHOT"
    }
}
