package com.example.scheduledutil.help

import android.content.Context
import kotlinx.coroutines.delay

object AccessibilitySetup {

    private const val PREFS = "accessibility_setup"
    private const val KEY_GUIDED_ONCE = "guided_once"

    data class SetupResult(
        val success: Boolean,
        val message: String
    )

    /**
     * 一键开启：先瞬时尝试静默授权，再立刻打开本应用无障碍详情页（非通用列表）。
     */
    suspend fun enableAccessibility(
        context: Context,
        userInitiated: Boolean
    ): SetupResult {
        if (AccessibilityHelper.isConnected()) {
            return SetupResult(true, "无障碍已开启")
        }

        trySilentEnable(context)?.let { return it }

        val shouldOpenUi = userInitiated || !hasGuidedOnce(context)
        if (!shouldOpenUi) {
            return SetupResult(false, "无障碍未开启，请到设置页一键开启")
        }

        val opened = AccessibilityHelper.openServiceSettings(context)
        markGuided(context)

        if (ShellHelper.canUseRoot()) {
            delay(350)
            AccessibilityHelper.tryAutoClickSettingsSwitch(context)
            trySilentEnable(context, maxAttempts = 15)?.let { return it }
        }

        return when {
            AccessibilityHelper.isConnected() ->
                SetupResult(true, "无障碍已开启")
            AccessibilityHelper.isEnabledInSettings(context) ->
                SetupResult(true, "无障碍开关已打开，稍候将自动连接")
            opened ->
                SetupResult(false, "请在当前页打开 ScheduledUtil 开关")
            else ->
                SetupResult(false, "无法打开无障碍设置，请到系统设置中手动开启")
        }
    }

    /** 仅静默尝试（不打开设置页），用于后台恢复 */
    suspend fun trySilentEnable(
        context: Context,
        maxAttempts: Int = 8
    ): SetupResult? {
        AccessibilityHelper.tryGrantAndEnable(context)
        repeat(maxAttempts) {
            if (AccessibilityHelper.isConnected()) {
                return SetupResult(true, "无障碍已开启")
            }
            delay(100)
        }
        if (AccessibilityHelper.isEnabledInSettings(context)) {
            return SetupResult(
                true,
                "无障碍开关已打开，服务连接中"
            )
        }
        return null
    }

    /** 立刻跳转系统页，不等待静默授权 */
    fun openSettingsImmediately(context: Context): Boolean {
        markGuided(context)
        return AccessibilityHelper.openServiceSettings(context)
    }

    private fun hasGuidedOnce(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_GUIDED_ONCE, false)

    private fun markGuided(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_GUIDED_ONCE, true)
            .apply()
    }
}
