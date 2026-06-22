package com.example.scheduledutil.feishu

object FeishuCommandParser {

    fun parseTaskCode(text: String, defaultTaskCode: Int): Int? {
        val cleaned = text
            .replace(Regex("@_\\S+"), "")
            .trim()
        if (cleaned.isBlank()) return null

        Regex("(?:执行|立即|run|打卡|任务)\\s*#?\\s*(\\d{3,6})", RegexOption.IGNORE_CASE)
            .find(cleaned)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.let { return it }

        Regex("\\b(10\\d{2,4})\\b").find(cleaned)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            return it
        }

        if (Regex("打卡|立即执行|执行任务", RegexOption.IGNORE_CASE).containsMatchIn(cleaned)) {
            if (defaultTaskCode > 0) return defaultTaskCode
        }
        return null
    }
}
