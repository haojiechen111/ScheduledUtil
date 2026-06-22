package com.example.scheduledutil.help

import android.os.Build
import com.example.scheduledutil.TaskConfig

object OemDeviceHelper {

    fun isHuaweiOrHonor(): Boolean {
        val brand = Build.BRAND.orEmpty().lowercase()
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        return brand.contains("huawei") ||
            brand.contains("honor") ||
            manufacturer.contains("huawei") ||
            manufacturer.contains("honor")
    }

    /** 有任务且为华为/荣耀时，建议完成自启动与电池白名单 */
    fun shouldPromptKeepAlive(tasks: List<TaskConfig>): Boolean =
        isHuaweiOrHonor() && tasks.isNotEmpty()
}
