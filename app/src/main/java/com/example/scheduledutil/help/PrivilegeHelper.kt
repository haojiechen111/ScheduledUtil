package com.example.scheduledutil.help

import android.content.Context
import android.content.pm.PackageManager
import com.example.scheduledutil.RunLogger

object PrivilegeHelper {

    private const val TAG = "PrivilegeHelper"
    const val PERMISSION_WRITE_SECURE_SETTINGS = "android.permission.WRITE_SECURE_SETTINGS"

    enum class GrantResult {
        ALREADY_GRANTED,
        SUCCESS_ROOT,
        FAILED
    }

    fun hasWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(PERMISSION_WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    fun adbGrantCommand(context: Context): String =
        "adb shell pm grant ${context.packageName} $PERMISSION_WRITE_SECURE_SETTINGS"

    /**
     * 在设备上尝试等价于 adb pm grant 的授权。
     * 成功条件：已 Root，或此前已通过电脑 adb 授权。
     */
    fun tryGrantWriteSecureSettings(context: Context): GrantResult {
        if (hasWriteSecureSettings(context)) return GrantResult.ALREADY_GRANTED

        if (tryRootGrant(context)) {
            RunLogger.info(context, TAG, "已通过 Root 授予 WRITE_SECURE_SETTINGS")
            return GrantResult.SUCCESS_ROOT
        }

        RunLogger.warn(context, TAG, "无法自动授予系统写入权限（需 Root 或电脑 adb 一次）")
        return GrantResult.FAILED
    }

    private fun tryRootGrant(context: Context): Boolean {
        val pkg = context.packageName
        val shellCmd = "pm grant $pkg $PERMISSION_WRITE_SECURE_SETTINGS"
        if (ShellHelper.runSu(shellCmd) && hasWriteSecureSettings(context)) {
            return true
        }
        return false
    }
}
