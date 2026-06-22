package com.example.scheduledutil.help

import android.content.Context
import android.os.Build

object ScreenshotAuthHelper {

    /** Android 10 及以下步骤截图依赖 MediaProjection */
    fun isRequiredOnDevice(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.R

    fun isReady(context: Context): Boolean = MediaProjectionHolder.isReady()

    fun statusLabel(context: Context): String = when {
        isReady(context) -> "已授权"
        MediaProjectionStore.hasSaved(context) -> "恢复中"
        else -> "未授权"
    }

    fun shouldPromptOnStartup(context: Context): Boolean {
        tryRestoreQuietly(context)
        return !isReady(context)
    }

    fun tryRestoreQuietly(context: Context) {
        if (!MediaProjectionHolder.isReady() && MediaProjectionStore.hasSaved(context)) {
            MediaProjectionHolder.tryRestoreSession(context)
        }
    }

    fun requestGrant(context: Context, launchIntent: (android.content.Intent) -> Unit) {
        MediaProjectionHolder.prepareForGrant(context)
        launchIntent(MediaProjectionHolder.createCaptureIntent(context))
    }
}
