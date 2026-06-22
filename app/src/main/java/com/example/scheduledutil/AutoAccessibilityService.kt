package com.example.scheduledutil

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import android.view.accessibility.AccessibilityEvent

@SuppressLint("AccessibilityPolicy")

class AutoAccessibilityService : AccessibilityService() {

    companion object {

        var instance: AutoAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()

        instance = this

        Log.e("AutoService", "无障碍服务已连接")
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    @SuppressLint("SwitchIntDef")
    override fun onAccessibilityEvent(
        event: AccessibilityEvent?
    ) {

        event ?: return

        // =========================
        // 页面变化监听
        // =========================

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {

                Log.e(
                    "AutoService",
                    "页面发生变化"
                )

                // 打印当前页面节点树
                NodePrinter.printNodeTree()
            }
        }
    }

    override fun onInterrupt() {

    }
}