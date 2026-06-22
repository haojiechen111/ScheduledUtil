package com.example.scheduledutil

enum class UnlockMode {
    WAKE_ONLY,
    PIN,
    PASSWORD,
    PATTERN_CELLS,
    PATTERN_COORDS;

    fun displayName(): String = when (this) {
        WAKE_ONLY -> "仅亮屏"
        PIN -> "数字密码"
        PASSWORD -> "混合密码"
        PATTERN_CELLS -> "手势图案（九宫格点位）"
        PATTERN_COORDS -> "手势图案（屏幕坐标）"
    }

    companion object {
        fun fromString(value: String): UnlockMode =
            entries.find { it.name == value } ?: WAKE_ONLY
    }
}
