package com.example.scheduledutil

import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay

object AppLauncher {

    private const val TAG = "AppLauncher"

    fun launchApp(context: Context, packageName: String): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent == null) {
                Log.e(TAG, "未找到应用: $packageName")
                false
            } else {
                intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                context.startActivity(intent)
                Log.i(TAG, "启动应用: $packageName")
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "启动应用失败: $packageName", e)
            false
        }
    }

    /**
     * 等待目标应用进入前台且界面出现指定文字（如「工作台」），避免冷启动未完成就点击。
     */
    suspend fun waitUntilReady(
        packageName: String,
        hintTexts: List<String>,
        timeoutMs: Long
    ): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (isPackageForeground(packageName)) {
                if (hintTexts.isEmpty() || hintTexts.any { NodeHelper.containsText(it) }) {
                    Log.i(TAG, "应用已就绪: $packageName hints=$hintTexts")
                    return true
                }
            }
            delay(500)
        }
        val fg = isPackageForeground(packageName)
        Log.w(TAG, "等待应用就绪超时: $packageName 前台=$fg hints=$hintTexts")
        return fg
    }

    private fun isPackageForeground(packageName: String): Boolean {
        val service = AutoAccessibilityService.instance ?: return false
        val roots = mutableListOf<AccessibilityNodeInfo>()
        service.rootInActiveWindow?.let { roots.add(it) }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
            service.windows?.forEach { it.root?.let { r -> roots.add(r) } }
        }
        return roots.any { it.packageName?.toString() == packageName }
    }
}
