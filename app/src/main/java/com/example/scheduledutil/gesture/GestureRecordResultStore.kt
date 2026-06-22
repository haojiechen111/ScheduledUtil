package com.example.scheduledutil.gesture

data class GestureRecordResult(
    val stepId: String,
    val patternData: String,
    val durationMs: Long,
    val pointCount: Int
)

object GestureRecordResultStore {

    @Volatile
    private var pending: GestureRecordResult? = null

    fun setResult(stepId: String, patternData: String, durationMs: Long, pointCount: Int) {
        pending = GestureRecordResult(stepId, patternData, durationMs, pointCount)
    }

    fun consume(): GestureRecordResult? {
        val result = pending
        pending = null
        return result
    }
}
