package com.example.scheduledutil.help

import android.content.Context

object OemKeepAliveStore {

    private const val PREFS = "oem_keep_alive"
    private const val KEY_ACKNOWLEDGED = "user_acknowledged"

    fun isAcknowledged(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ACKNOWLEDGED, false)

    fun markAcknowledged(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACKNOWLEDGED, true)
            .apply()
    }
}
