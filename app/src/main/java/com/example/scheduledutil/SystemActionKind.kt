package com.example.scheduledutil

import com.example.scheduledutil.help.SystemActionHelper

enum class SystemActionKind {
    HOME,
    BACK,
    RECENTS,
    NOTIFICATIONS,
    QUICK_SETTINGS;

    fun displayName(): String = when (this) {
        HOME -> "回到桌面"
        BACK -> "返回"
        RECENTS -> "最近任务"
        NOTIFICATIONS -> "下拉通知栏"
        QUICK_SETTINGS -> "打开控制中心"
    }

    fun run() {
        when (this) {
            HOME -> SystemActionHelper.home()
            BACK -> SystemActionHelper.back()
            RECENTS -> SystemActionHelper.recents()
            NOTIFICATIONS -> SystemActionHelper.notifications()
            QUICK_SETTINGS -> SystemActionHelper.quickSettings()
        }
    }

    companion object {
        fun fromString(value: String): SystemActionKind =
            entries.find { it.name == value } ?: HOME
    }
}
