package com.example.scheduledutil

import android.content.Context
import android.util.Log

object RunLogger {

    fun info(context: Context, tag: String, message: String, requestCode: Int? = null) {
        log(context, "INFO", tag, message, requestCode, null)
    }

    fun warn(context: Context, tag: String, message: String, requestCode: Int? = null) {
        log(context, "WARN", tag, message, requestCode, null)
    }

    fun error(
        context: Context,
        tag: String,
        message: String,
        requestCode: Int? = null,
        throwable: Throwable? = null
    ) {
        val full = if (throwable != null) {
            "$message (${throwable.javaClass.simpleName}: ${throwable.message})"
        } else {
            message
        }
        log(context, "ERROR", tag, full, requestCode, throwable)
    }

    private fun log(
        context: Context,
        level: String,
        tag: String,
        message: String,
        requestCode: Int?,
        throwable: Throwable?
    ) {
        val line = requestCode?.let { " #$it $message" } ?: message
        when (level) {
            "ERROR" -> if (throwable != null) Log.e(tag, line, throwable) else Log.e(tag, line)
            "WARN" -> Log.w(tag, line)
            else -> Log.i(tag, line)
        }
        RunLogStore.append(
            context.applicationContext,
            RunLogEntry(
                timestampMs = System.currentTimeMillis(),
                level = level,
                tag = tag,
                message = message,
                requestCode = requestCode
            )
        )
    }
}
