package com.example.scheduledutil.help

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * 枚举本机「可启动」的应用（含 Launcher 入口），供「启动应用」步骤选择。
 * 进程内缓存一次扫描结果，避免每次打开选择器都重新查询 PackageManager。
 */
object AppInfoHelper {

    data class AppEntry(
        val label: String,
        val packageName: String
    )

    @Volatile
    private var cache: List<AppEntry>? = null

    /** 获取可启动应用列表（按应用名排序）。forceRefresh 时重新扫描。 */
    fun getLaunchableApps(context: Context, forceRefresh: Boolean = false): List<AppEntry> {
        cache?.let { if (!forceRefresh) return it }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val self = context.packageName
        val entries = resolved
            .asSequence()
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == self) return@mapNotNull null
                val label = runCatching {
                    info.loadLabel(pm)?.toString()
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
                AppEntry(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
            .toList()

        cache = entries
        return entries
    }

    /** 根据包名反查应用名，找不到时返回包名本身。 */
    fun labelForPackage(context: Context, packageName: String): String {
        if (packageName.isBlank()) return ""
        getLaunchableApps(context).find { it.packageName == packageName }?.let { return it.label }
        return runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        }.getOrNull() ?: packageName
    }
}