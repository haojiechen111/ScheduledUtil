package com.example.scheduledutil.help

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * 保持 VirtualDisplay 常驻，避免每次截图创建/销毁导致 MediaProjection 被系统收回。
 */
internal object MediaProjectionCaptureSession {

    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var displayWidth = 0
    private var displayHeight = 0
    fun release() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        displayWidth = 0
        displayHeight = 0
    }

    fun capture(context: Context, projection: MediaProjection): Bitmap? {
        if (!ensureSession(context, projection)) return null
        val reader = imageReader ?: return null

        repeat(12) { attempt ->
            if (attempt > 0) Thread.sleep(80)
            val image = reader.acquireLatestImage()
            if (image != null) {
                return try {
                    imageToBitmap(image, displayWidth, displayHeight)
                } finally {
                    image.close()
                }
            }
        }
        return null
    }

    private fun ensureSession(context: Context, projection: MediaProjection): Boolean {
        val metrics = readDisplayMetrics(context)
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        if (virtualDisplay != null &&
            imageReader != null &&
            displayWidth == width &&
            displayHeight == height
        ) {
            return true
        }

        release()
        return try {
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3)
            val handler = Handler(Looper.getMainLooper())
            val display = projection.createVirtualDisplay(
                "ScheduledUtilCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
            imageReader = reader
            virtualDisplay = display
            displayWidth = width
            displayHeight = height
            Thread.sleep(120)
            true
        } catch (_: Exception) {
            release()
            false
        }
    }

    private fun readDisplayMetrics(context: Context): DisplayMetrics {
        val wm = context.getSystemService(WindowManager::class.java)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        return metrics
    }

    private fun imageToBitmap(image: Image, width: Int, height: Int): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val padded = Bitmap.createBitmap(
            width + rowPadding / pixelStride,
            height,
            Bitmap.Config.ARGB_8888
        )
        padded.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) {
            padded
        } else {
            Bitmap.createBitmap(padded, 0, 0, width, height).also {
                if (it !== padded) padded.recycle()
            }
        }
    }
}
