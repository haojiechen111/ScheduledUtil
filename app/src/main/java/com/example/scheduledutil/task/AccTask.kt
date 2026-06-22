package com.example.scheduledutil.task

import android.content.Context
import android.util.Log
import com.example.scheduledutil.NodeHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object AccTask {
    private const val TAG = "AccTask"

    fun start(context: Context) {

        CoroutineScope(Dispatchers.Default).launch {

            try {
                Log.e(TAG, "开始执行无障碍点击")
                delay(8000)

                // =========================
                // 2 点击工作台
                // =========================

                waitAndClick("工作台")

                delay(3000)

                // =========================
                // 3 点击假勤
                // =========================

                waitAndClick("假勤")

                delay(3000)

                // =========================
                // 4 点击打卡
                // =========================

                waitAndClick("打卡")

                Log.e(TAG, "飞书打卡完成")

            } catch (e: Exception) {

                e.printStackTrace()
            }
        }
    }

    /**
     * 等待文本出现并点击
     */
    private suspend fun waitAndClick(
        text: String,
        timeout: Long = 15000
    ) {

        val start = System.currentTimeMillis()

        while (System.currentTimeMillis() - start < timeout) {

            val success =
                NodeHelper.clickText(text,"")

            if (success) {

                Log.e(TAG, "点击成功: $text")

                return
            }

            delay(1000)
        }

        Log.e(TAG, "等待超时: $text")
    }
}