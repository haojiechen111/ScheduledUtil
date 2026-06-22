package com.example.scheduledutil.help

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import com.example.scheduledutil.AutoAccessibilityService
import com.example.scheduledutil.ExecutionConfig
import com.example.scheduledutil.RunLogger
import kotlinx.coroutines.delay

object AccessibilityHelper {

    private const val TAG = "AccessibilityHelper"

    private const val ACTION_ACCESSIBILITY_DETAILS_SETTINGS =
        "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
    private const val EXTRA_ACCESSIBILITY_SERVICE_COMPONENT_NAME =
        "android.provider.extra.ACCESSIBILITY_SERVICE_COMPONENT_NAME"

    enum class ServiceStatus {
        CONNECTED,
        ENABLED_NOT_RUNNING,
        DISABLED
    }

    fun serviceComponent(context: Context): ComponentName =
        ComponentName(context, AutoAccessibilityService::class.java)

    fun status(context: Context): ServiceStatus {
        if (AutoAccessibilityService.instance != null) return ServiceStatus.CONNECTED
        return if (isEnabledInSettings(context)) {
            ServiceStatus.ENABLED_NOT_RUNNING
        } else {
            ServiceStatus.DISABLED
        }
    }

    fun statusLabel(context: Context): String = when (status(context)) {
        ServiceStatus.CONNECTED -> "已连接"
        ServiceStatus.ENABLED_NOT_RUNNING -> "已开启但未运行"
        ServiceStatus.DISABLED -> "未开启"
    }

    fun isConnected(): Boolean = AutoAccessibilityService.instance != null

    fun isEnabledInSettings(context: Context): Boolean {
        val expected = serviceComponent(context).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        if (enabled.isBlank()) return false
        return TextUtils.SimpleStringSplitter(':').let { splitter ->
            splitter.setString(enabled)
            splitter.any { it.equals(expected, ignoreCase = true) }
        }
    }

    /**
     * 优先直达「本应用无障碍详情页」（带开关），避免掉进通用无障碍列表要翻找。
     */
    fun openServiceSettings(context: Context): Boolean {
        val component = serviceComponent(context)
        val flat = component.flattenToString()

        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                add(detailsIntent(component, flat))
                add(
                    detailsIntent(component, flat).apply {
                        setPackage("com.android.settings")
                    }
                )
            }
            if (isHuaweiOrHonor()) {
                add(
                    Intent().apply {
                        setClassName(
                            "com.android.settings",
                            "com.android.settings.accessibility.ToggleAccessibilityServicePreferenceFragment"
                        )
                        putExtra(EXTRA_ACCESSIBILITY_SERVICE_COMPONENT_NAME, flat)
                        putExtra(":settings:fragment_args_key", flat)
                    }
                )
                add(
                    Intent().apply {
                        setClassName(
                            "com.android.settings",
                            "com.android.settings.Settings\$AccessibilitySettingsActivity"
                        )
                        putExtra(EXTRA_ACCESSIBILITY_SERVICE_COMPONENT_NAME, flat)
                    }
                )
            }
            add(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    putExtra(EXTRA_ACCESSIBILITY_SERVICE_COMPONENT_NAME, flat)
                    putExtra(":settings:fragment_args_key", flat)
                    putExtra("component_name", flat)
                }
            )
        }

        for (intent in candidates) {
            if (tryStartSettings(context, intent)) {
                RunLogger.info(context, TAG, "已打开无障碍设置: ${intent.component ?: intent.action}")
                return true
            }
        }
        return OemSettingsHelper.openAppDetails(context)
    }

    private fun detailsIntent(component: ComponentName, flat: String): Intent =
        Intent(ACTION_ACCESSIBILITY_DETAILS_SETTINGS).apply {
            putExtra(EXTRA_ACCESSIBILITY_SERVICE_COMPONENT_NAME, flat)
            putExtra(Intent.EXTRA_COMPONENT_NAME, component)
        }

    private fun tryStartSettings(context: Context, intent: Intent): Boolean {
        return try {
            val pm = context.packageManager
            if (intent.resolveActivity(pm) == null) return false
            if (context is Activity) {
                context.startActivity(intent)
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "打开失败: ${intent.component ?: intent.action}", e)
            false
        }
    }

    private fun isHuaweiOrHonor(): Boolean = OemDeviceHelper.isHuaweiOrHonor()

    fun tryGrantAndEnable(context: Context): Boolean {
        PrivilegeHelper.tryGrantWriteSecureSettings(context)
        if (tryEnableProgrammatically(context)) return true
        return tryEnableViaRootSettings(context)
    }

    suspend fun tryAutoClickSettingsSwitch(context: Context): Boolean =
        AccessibilitySettingsAutomator.tryAutoToggleOnSettingsPage(context)

    fun tryEnableViaRootSettings(context: Context): Boolean {
        if (!ShellHelper.canUseRoot()) return false
        val serviceName = serviceComponent(context).flattenToString()
        if (isEnabledInSettings(context)) {
            RunLogger.info(context, TAG, "无障碍已在系统设置中开启(Root检测)")
            return true
        }
        return try {
            val current = ShellHelper.runSuOutput(
                "settings get secure enabled_accessibility_services"
            ).orEmpty().trim()
            val services = current.split(':').filter { it.isNotBlank() }.toMutableSet()
            services.add(serviceName)
            val joined = services.joinToString(":")
            val okServices = ShellHelper.runSu(
                "settings put secure enabled_accessibility_services $joined"
            )
            val okEnabled = ShellHelper.runSu(
                "settings put secure accessibility_enabled 1"
            )
            if (okServices && okEnabled) {
                RunLogger.info(context, TAG, "已通过 Root 写入无障碍开关")
            }
            okServices && okEnabled
        } catch (e: Exception) {
            RunLogger.error(context, TAG, "Root 写入无障碍失败", throwable = e)
            false
        }
    }

    fun tryEnableProgrammatically(context: Context): Boolean {
        if (context.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val serviceName = serviceComponent(context).flattenToString()
        if (isEnabledInSettings(context)) {
            RunLogger.info(context, TAG, "无障碍已在系统设置中开启")
            return true
        }

        return try {
            val current = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val services = current.split(':').filter { it.isNotBlank() }.toMutableSet()
            services.add(serviceName)
            Settings.Secure.putString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                services.joinToString(":")
            )
            Settings.Secure.putInt(
                context.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                1
            )
            RunLogger.info(context, TAG, "已自动写入无障碍开关")
            true
        } catch (e: Exception) {
            RunLogger.error(context, TAG, "自动开启无障碍失败", throwable = e)
            false
        }
    }

    suspend fun waitUntilConnected(
        context: Context,
        timeoutMs: Long = ExecutionConfig.ACCESSIBILITY_WAIT_MS,
        requestCode: Int? = null
    ): Boolean {
        if (isConnected()) return true

        tryGrantAndEnable(context)

        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (isConnected()) {
                RunLogger.info(context, TAG, "无障碍服务已连接", requestCode)
                return true
            }
            delay(ExecutionConfig.ACCESSIBILITY_POLL_MS)
        }

        RunLogger.error(
            context,
            TAG,
            "等待无障碍连接超时（${timeoutMs}ms）",
            requestCode
        )
        return false
    }
}
