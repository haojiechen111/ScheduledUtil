package com.example.scheduledutil.help


import android.accessibilityservice.AccessibilityService
import com.example.scheduledutil.AutoAccessibilityService

object SystemActionHelper {

    /**
     * 返回首页
     */
    fun home() {

        val service =
            AutoAccessibilityService.instance
                ?: return

        service.performGlobalAction(
            AccessibilityService.GLOBAL_ACTION_HOME
        )
    }

    /**
     * 返回
     */
    fun back() {

        val service =
            AutoAccessibilityService.instance
                ?: return

        service.performGlobalAction(
            AccessibilityService.GLOBAL_ACTION_BACK
        )
    }

    /**
     * 最近任务
     */
    fun recents() {

        val service =
            AutoAccessibilityService.instance
                ?: return

        service.performGlobalAction(
            AccessibilityService.GLOBAL_ACTION_RECENTS
        )
    }

    /**
     * 下拉通知栏
     */
    fun notifications() {

        val service =
            AutoAccessibilityService.instance
                ?: return

        service.performGlobalAction(
            AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        )
    }

    /**
     * 打开控制中心 / 快捷设置
     */
    fun quickSettings() {

        val service =
            AutoAccessibilityService.instance
                ?: return

        service.performGlobalAction(
            AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        )
    }
}