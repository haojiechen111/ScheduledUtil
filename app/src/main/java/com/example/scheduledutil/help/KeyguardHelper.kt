package com.example.scheduledutil.help

import android.app.KeyguardManager
import android.content.Context
import com.example.scheduledutil.AutoAccessibilityService

object KeyguardHelper {

    private val LOCK_SCREEN_HINTS = listOf(
        "上滑解锁",
        "滑动解锁",
        "滑动屏幕",
        "向上滑动",
        "Swipe up",
        "Swipe to unlock",
        "双击进行人脸识别",
        "人脸",
        "Face unlock",
    )

    fun isKeyguardLocked(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return false
        return km.isKeyguardLocked
    }

    /** 锁屏是否仍挡在前台（结合 Keyguard + 无障碍界面文案） */
    fun isLockScreenBlocking(context: Context): Boolean {
        if (!isKeyguardLocked(context)) return false
        val service = AutoAccessibilityService.instance ?: return true
        val root = service.rootInActiveWindow ?: return true
        return containsLockHint(root) || isKeyguardLocked(context)
    }

    private fun containsLockHint(root: android.view.accessibility.AccessibilityNodeInfo): Boolean {
        val selfText = buildString {
            append(root.text?.toString().orEmpty())
            append(root.contentDescription?.toString().orEmpty())
        }
        if (LOCK_SCREEN_HINTS.any { selfText.contains(it, ignoreCase = true) }) return true
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            if (containsLockHint(child)) return true
        }
        return false
    }
}
