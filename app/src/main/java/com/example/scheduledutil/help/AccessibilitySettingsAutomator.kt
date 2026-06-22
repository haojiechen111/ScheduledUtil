package com.example.scheduledutil.help

import android.content.Context
import com.example.scheduledutil.R
import kotlinx.coroutines.delay

/**
 * 在已 Root 的设备上，尝试通过 uiautomator 定位无障碍开关并模拟点击。
 * 无 Root 时无法代替用户点击系统设置页。
 */
internal object AccessibilitySettingsAutomator {

    private val boundsPattern = Regex(
        """text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]""""
    )
    private val classBoundsPattern = Regex(
        """class="([^"]+)"[^>]*(?:text="([^"]*)")?[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]""""
    )

    suspend fun tryAutoToggleOnSettingsPage(context: Context): Boolean {
        if (!ShellHelper.canUseRoot()) return false

        val dumpPath = "/data/local/tmp/scheduledutil_a11y_ui.xml"
        if (!ShellHelper.runSu("uiautomator dump $dumpPath")) return false
        delay(300)
        val xml = ShellHelper.runSuOutput("cat $dumpPath") ?: return false

        val appLabel = context.getString(R.string.app_name)
        val center = findServiceSwitchCenter(xml, appLabel)
            ?: findFirstSwitchCenter(xml)
            ?: fallbackSwitchCenter(xml)

        if (center == null) return false
        return ShellHelper.runSu("input tap ${center.first} ${center.second}")
    }

    private fun findServiceSwitchCenter(xml: String, appLabel: String): Pair<Int, Int>? {
        val appRows = boundsPattern.findAll(xml)
            .mapNotNull { match ->
                val text = match.groupValues[1]
                if (!text.contains(appLabel, ignoreCase = true) &&
                    !text.contains("ScheduledUtil", ignoreCase = true)
                ) {
                    return@mapNotNull null
                }
                val x1 = match.groupValues[2].toInt()
                val y1 = match.groupValues[3].toInt()
                val x2 = match.groupValues[4].toInt()
                val y2 = match.groupValues[5].toInt()
                RowBox(x1, y1, x2, y2, text)
            }
            .toList()
        if (appRows.isEmpty()) return null

        val switches = classBoundsPattern.findAll(xml)
            .mapNotNull { match ->
                val className = match.groupValues[1]
                if (!className.contains("Switch", ignoreCase = true) &&
                    !className.contains("CheckBox", ignoreCase = true) &&
                    !className.contains("Toggle", ignoreCase = true)
                ) {
                    return@mapNotNull null
                }
                val x1 = match.groupValues[3].toInt()
                val y1 = match.groupValues[4].toInt()
                val x2 = match.groupValues[5].toInt()
                val y2 = match.groupValues[6].toInt()
                RowBox(x1, y1, x2, y2, className)
            }
            .toList()

        for (row in appRows) {
            val switch = switches.firstOrNull { switch ->
                verticalOverlap(row, switch) && switch.centerX > row.centerX
            } ?: switches.firstOrNull { verticalOverlap(row, it) }
            if (switch != null) return switch.centerX to switch.centerY
            return (row.x2 - 80).coerceAtLeast(row.centerX) to row.centerY
        }
        return null
    }

    private fun findFirstSwitchCenter(xml: String): Pair<Int, Int>? {
        val match = classBoundsPattern.findAll(xml).firstOrNull { m ->
            val className = m.groupValues[1]
            className.contains("Switch", ignoreCase = true) ||
                className.contains("Toggle", ignoreCase = true)
        } ?: return null
        val x1 = match.groupValues[3].toInt()
        val y1 = match.groupValues[4].toInt()
        val x2 = match.groupValues[5].toInt()
        val y2 = match.groupValues[6].toInt()
        return ((x1 + x2) / 2) to ((y1 + y2) / 2)
    }

    /** 荣耀等机型：详情页开关常在右侧中部 */
    private fun fallbackSwitchCenter(xml: String): Pair<Int, Int>? {
        val width = boundsPattern.findAll(xml)
            .map { it.groupValues[4].toInt() }
            .maxOrNull() ?: 1080
        val height = boundsPattern.findAll(xml)
            .map { it.groupValues[5].toInt() }
            .maxOrNull() ?: 2340
        val candidates = listOf(
            (width * 0.88).toInt() to (height * 0.22).toInt(),
            (width * 0.88).toInt() to (height * 0.30).toInt(),
            (width * 0.85).toInt() to (height * 0.40).toInt(),
        )
        return candidates.firstOrNull()
    }

    private fun verticalOverlap(a: RowBox, b: RowBox): Boolean =
        a.y1 <= b.y2 && b.y1 <= a.y2

    private data class RowBox(
        val x1: Int,
        val y1: Int,
        val x2: Int,
        val y2: Int,
        val label: String
    ) {
        val centerX: Int get() = (x1 + x2) / 2
        val centerY: Int get() = (y1 + y2) / 2
    }
}
