package com.example.scheduledutil.help

object GesturePathCodec {

    fun encode(points: List<Pair<Float, Float>>): String =
        points.joinToString(";") { "${it.first.toInt()},${it.second.toInt()}" }

    fun parse(data: String): List<Pair<Float, Float>> =
        data.split(";").mapNotNull { segment ->
            val parts = segment.trim().split(",")
            if (parts.size != 2) return@mapNotNull null
            val x = parts[0].trim().toFloatOrNull() ?: return@mapNotNull null
            val y = parts[1].trim().toFloatOrNull() ?: return@mapNotNull null
            x to y
        }

    fun describe(data: String): String {
        val points = parse(data)
        return when {
            points.isEmpty() -> "未录制"
            points.size == 1 ->
                "点击 (${points[0].first.toInt()}, ${points[0].second.toInt()})"
            else -> "滑动 ${points.size} 点"
        }
    }
}
