package com.example.scheduledutil

import com.example.scheduledutil.help.SystemActionHelper

enum class SystemActionKind {
    HOME,
    BACK,
    RECENTS,
    NOTIFICATIONS;

    fun displayName(): String = when (this) {
        HOME -> "回到桌面"
        BACK -> "返回"
        RECENTS -> "最近任务"
        NOTIFICATIONS -> "下拉通知栏"
    }

    fun run() {
        when (this) {
            HOME -> SystemActionHelper.home()
            BACK -> SystemActionHelper.back()
            RECENTS -> SystemActionHelper.recents()
            NOTIFICATIONS -> SystemActionHelper.notifications()
        }
    }

    companion object {
        fun fromString(value: String): SystemActionKind =
            entries.find { it.name == value } ?: HOME
    }
}
