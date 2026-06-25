package com.example.scheduledutil.help

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Rect
import android.os.Build
import com.example.scheduledutil.AutoAccessibilityService

object KeyguardHelper {

    private val SWIPE_LOCK_HINTS = listOf(
        "上滑解锁",
        "滑动解锁",
        "滑动屏幕",
        "向上滑动",
        "Swipe up",
        "Swipe to unlock",
    )

    private val FACE_UNLOCK_HINTS = listOf(
        "双击进行人脸识别",
        "人脸",
        "Face unlock",
    )

    private val LAUNCHER_PACKAGE_HINTS = listOf(
        "launcher",
        "huawei.android.launcher",
        "com.hihonor.android.launcher",
        "com.huawei.android.launcher",
        "com.miui.home",
    )

    /**
     * 锁屏是否仍挡在前面。
     * 无密码「仅上滑」机型上 isDeviceLocked 常为 false，必须同时看 isKeyguardLocked 和界面文案。
     */
    fun isKeyguardShowing(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km != null) {
            @Suppress("DEPRECATION")
            if (km.isKeyguardLocked) return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && km.isDeviceLocked) return true
        }
        return isSwipeLockUiVisible()
    }

    /** @deprecated 语义易混淆；请用 [isKeyguardShowing] */
    fun isDeviceSecured(context: Context): Boolean = isKeyguardShowing(context)

    @Deprecated("Use isKeyguardShowing", ReplaceWith("isKeyguardShowing(context)"))
    fun isKeyguardLocked(context: Context): Boolean = isKeyguardShowing(context)

    fun isKeyguardSecured(context: Context): Boolean = isKeyguardShowing(context)

    fun isLikelyUnlocked(context: Context): Boolean = !isKeyguardShowing(context)

    fun isLauncherForeground(): Boolean {
        val pkg = foregroundPackageName() ?: return false
        if (pkg.contains("systemui", ignoreCase = true)) return false
        return LAUNCHER_PACKAGE_HINTS.any { pkg.contains(it, ignoreCase = true) }
    }

    fun isSwipeLockScreenShowing(context: Context): Boolean = isSwipeLockUiVisible()

    fun isFaceUnlockPromptShowing(context: Context): Boolean {
        val root = AutoAccessibilityService.instance?.rootInActiveWindow ?: return false
        return containsHint(root, FACE_UNLOCK_HINTS)
    }

    /** 锁屏上是否有展开的通知卡片（上滑手势可能误触通知区） */
    fun areLockScreenNotificationsExpanded(): Boolean = countLockScreenNotifications() >= 1

    fun countLockScreenNotifications(): Int {
        val root = AutoAccessibilityService.instance?.rootInActiveWindow ?: return 0
        if (!root.packageName?.toString().orEmpty().contains("systemui", ignoreCase = true)) {
            return 0
        }
        val scroller = findNodeByResourceId(root, "notification_stack_scroller") ?: return 0
        var count = 0
        for (i in 0 until scroller.childCount) {
            val child = scroller.getChild(i) ?: continue
            val rect = Rect()
            child.getBoundsInScreen(rect)
            if (rect.height() > 120 && rect.top > 500) count++
        }
        return count
    }

    fun lockStateDebug(context: Context): String {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val keyguardLocked = if (km != null) {
            @Suppress("DEPRECATION")
            km.isKeyguardLocked
        } else {
            "?"
        }
        val deviceLocked = if (km != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            km.isDeviceLocked
        } else {
            "?"
        }
        return "keyguardLocked=$keyguardLocked deviceLocked=$deviceLocked swipeUi=${isSwipeLockUiVisible()}"
    }

    /** 锁屏是否仍挡在前台（结合 Keyguard + 无障碍界面文案） */
    fun isLockScreenBlocking(context: Context): Boolean {
        if (isLikelyUnlocked(context)) return false
        if (UnlockHelper.isUnlockKeypadVisible()) return false
        return isKeyguardShowing(context)
    }

    private fun isSwipeLockUiVisible(): Boolean {
        val root = AutoAccessibilityService.instance?.rootInActiveWindow ?: return false
        if (!root.packageName?.toString().orEmpty().contains("systemui", ignoreCase = true)) {
            return false
        }
        return containsHint(root, SWIPE_LOCK_HINTS)
    }

    private fun foregroundPackageName(): String? =
        AutoAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString()

    private fun findNodeByResourceId(
        root: android.view.accessibility.AccessibilityNodeInfo,
        resourceSuffix: String
    ): android.view.accessibility.AccessibilityNodeInfo? {
        val id = root.viewIdResourceName
        if (id != null && id.endsWith(resourceSuffix)) return root
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            val found = findNodeByResourceId(child, resourceSuffix)
            if (found != null) return found
        }
        return null
    }

    private fun containsHint(
        root: android.view.accessibility.AccessibilityNodeInfo,
        hints: List<String>
    ): Boolean {
        val selfText = buildString {
            append(root.text?.toString().orEmpty())
            append(root.contentDescription?.toString().orEmpty())
        }
        if (hints.any { selfText.contains(it, ignoreCase = true) }) return true
        for (i in 0 until root.childCount) {
            val child = root.getChild(i) ?: continue
            if (containsHint(child, hints)) return true
        }
        return false
    }
}
