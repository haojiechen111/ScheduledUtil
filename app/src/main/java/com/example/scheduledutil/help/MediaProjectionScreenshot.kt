package com.example.scheduledutil.help

import android.content.Context
import android.graphics.Bitmap

object MediaProjectionScreenshot {

    fun capture(context: Context): Bitmap? {
        val projection = MediaProjectionHolder.projection() ?: return null
        return MediaProjectionCaptureSession.capture(context, projection)
    }
}
