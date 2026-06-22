package com.example.scheduledutil.remote

import android.content.Context

data class RemotePollDiagnostics(
    val lastPollAtMs: Long = 0,
    val lastSummary: String = "",
    val lastHttpCode: Int = 0,
    val consecutiveFailures: Int = 0,
)

object RemotePollDiagnosticsStore {

    private const val PREFS = "remote_poll_diagnostics"

    fun record(context: Context, summary: String, httpCode: Int = 0, isError: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val prevFailures = prefs.getInt("consecutive_failures", 0)
        val failures = if (isError) prevFailures + 1 else 0
        prefs.edit()
            .putLong("last_poll_at_ms", System.currentTimeMillis())
            .putString("last_summary", summary)
            .putInt("last_http_code", httpCode)
            .putInt("consecutive_failures", failures)
            .apply()
    }

    fun load(context: Context): RemotePollDiagnostics {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return RemotePollDiagnostics(
            lastPollAtMs = prefs.getLong("last_poll_at_ms", 0L),
            lastSummary = prefs.getString("last_summary", "").orEmpty(),
            lastHttpCode = prefs.getInt("last_http_code", 0),
            consecutiveFailures = prefs.getInt("consecutive_failures", 0),
        )
    }
}
