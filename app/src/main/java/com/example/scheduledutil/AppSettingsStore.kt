package com.example.scheduledutil

import android.content.Context

data class AppSettings(
    val screenshotOnFailure: Boolean = true,
)

object AppSettingsStore {

    private const val PREFS = "app_settings"

    fun load(context: Context): AppSettings {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return AppSettings(
            screenshotOnFailure = prefs.getBoolean("screenshot_on_failure", true),
        )
    }

    fun save(context: Context, settings: AppSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean("screenshot_on_failure", settings.screenshotOnFailure)
            .apply()
    }
}
