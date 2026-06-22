package com.example.scheduledutil.help

import android.accessibilityservice.AccessibilityService
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import com.example.scheduledutil.AppSettingsStore
import com.example.scheduledutil.AutoAccessibilityService
import com.example.scheduledutil.RunLogger
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object ScreenshotHelper {

    private const val TAG = "ScreenshotHelper"
    private val timeFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 执行步骤中的主动截图 */
    fun captureStep(
        context: Context,
        requestCode: Int?,
        stepLabel: String
    ): String? = captureInternal(context, requestCode, stepLabel, "Steps", "步骤截图")

    /** 步骤失败时按设置自动截图 */
    fun captureOnFailure(
        context: Context,
        requestCode: Int?,
        stepLabel: String
    ): String? {
        if (!AppSettingsStore.load(context).screenshotOnFailure) return null
        return captureInternal(context, requestCode, stepLabel, "Failures", "失败截图")
    }

    private fun captureInternal(
        context: Context,
        requestCode: Int?,
        stepLabel: String,
        subDir: String,
        logPrefix: String
    ): String? {
        repeat(3) { attempt ->
            if (attempt > 0) {
                RunLogger.info(context, TAG, "截屏重试 ${attempt + 1}/3", requestCode)
                Thread.sleep(900)
            }
            val path = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val service = AutoAccessibilityService.instance
                if (service == null) {
                    RunLogger.warn(context, TAG, "无障碍未连接，尝试 MediaProjection 截屏", requestCode)
                    captureViaMediaProjection(context, requestCode, stepLabel, subDir, logPrefix)
                } else {
                    captureOnce(service, context, requestCode, stepLabel, subDir, logPrefix)
                        ?: captureViaMediaProjection(context, requestCode, stepLabel, subDir, logPrefix)
                }
            } else {
                captureViaMediaProjection(context, requestCode, stepLabel, subDir, logPrefix)
            }
            if (path != null) return path
        }
        RunLogger.error(context, TAG, "截屏在 3 次尝试后仍失败", requestCode)
        return null
    }

    private fun captureViaMediaProjection(
        context: Context,
        requestCode: Int?,
        stepLabel: String,
        subDir: String,
        logPrefix: String
    ): String? {
        if (!MediaProjectionHolder.ensureReady(context)) {
            RunLogger.warn(
                context,
                TAG,
                "未授权屏幕录制，请到设置页点「授权截图」",
                requestCode
            )
            return null
        }
        var bitmap = MediaProjectionScreenshot.capture(context)
        if (bitmap == null && MediaProjectionHolder.ensureReady(context)) {
            bitmap = MediaProjectionScreenshot.capture(context)
        }
        if (bitmap == null) {
            RunLogger.warn(context, TAG, "MediaProjection 截屏失败", requestCode)
            return null
        }
        return try {
            val path = saveBitmap(context, bitmap, requestCode, stepLabel, subDir)
            if (path != null) {
                RunLogger.info(context, TAG, "$logPrefix 已保存: $path", requestCode)
            }
            path
        } finally {
            bitmap.recycle()
        }
    }

    private fun captureOnce(
        service: AccessibilityService,
        context: Context,
        requestCode: Int?,
        stepLabel: String,
        subDir: String,
        logPrefix: String
    ): String? {
        val resultRef = AtomicReference<String?>(null)
        val latch = CountDownLatch(1)

        val runnable = Runnable {
            service.takeScreenshot(
                android.view.Display.DEFAULT_DISPLAY,
                mainHandler::post,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                        try {
                            val hardware = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )
                            screenshot.hardwareBuffer.close()
                            if (hardware == null) {
                                RunLogger.warn(context, TAG, "截屏位图为空", requestCode)
                                return
                            }
                            val bitmap = toSoftwareBitmap(hardware)
                            val path = saveBitmap(context, bitmap, requestCode, stepLabel, subDir)
                            bitmap.recycle()
                            resultRef.set(path)
                            if (path != null) {
                                RunLogger.info(context, TAG, "$logPrefix 已保存: $path", requestCode)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "保存截图失败", e)
                            RunLogger.warn(context, TAG, "保存截图失败: ${e.message}", requestCode)
                        } finally {
                            latch.countDown()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        RunLogger.warn(
                            context,
                            TAG,
                            "截屏失败: ${describeScreenshotError(errorCode)}",
                            requestCode
                        )
                        latch.countDown()
                    }
                }
            )
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            runnable.run()
        } else {
            mainHandler.post(runnable)
        }

        latch.await(8, TimeUnit.SECONDS)
        return resultRef.get()
    }

    private fun describeScreenshotError(code: Int): String = when (code) {
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR -> "内部错误($code)"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS ->
            "无障碍无截屏权限($code)，请关闭后重新开启无障碍服务"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT -> "截屏间隔太短($code)"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY -> "无效显示($code)"
        AccessibilityService.ERROR_TAKE_SCREENSHOT_INVALID_WINDOW -> "无效窗口($code)"
        else -> "未知错误($code)"
    }

    private fun toSoftwareBitmap(bitmap: Bitmap): Bitmap =
        if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false).also { bitmap.recycle() }
        } else {
            bitmap
        }

    private fun saveBitmap(
        context: Context,
        bitmap: Bitmap,
        requestCode: Int?,
        stepLabel: String,
        albumSubDir: String
    ): String? {
        val displayName = buildFileName(requestCode, stepLabel)
        saveToMediaStore(context, bitmap, displayName, albumSubDir)?.let { return it }
        return saveToAppPictures(context, bitmap, displayName, albumSubDir)
    }

    private fun buildFileName(requestCode: Int?, stepLabel: String): String {
        val code = requestCode?.let { "_$it" }.orEmpty()
        val safeLabel = stepLabel.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(24)
        return "${timeFormat.format(Date())}${code}_$safeLabel.jpg"
    }

    private fun saveToMediaStore(
        context: Context,
        bitmap: Bitmap,
        displayName: String,
        albumSubDir: String
    ): String? {
        val relativePath = "Pictures/ScheduledUtil/$albumSubDir"
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: return null

        return try {
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)) {
                    throw IllegalStateException("bitmap.compress 返回 false")
                }
            } ?: throw IllegalStateException("无法打开输出流")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val published = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, published, null, null)
            }

            "$relativePath/$displayName"
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            Log.w(TAG, "MediaStore 写入失败", e)
            null
        }
    }

    /** MediaStore 失败时的备用保存 */
    private fun saveToAppPictures(
        context: Context,
        bitmap: Bitmap,
        displayName: String,
        albumSubDir: String
    ): String? {
        val baseDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), albumSubDir)
        } else {
            File(
                android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_PICTURES
                ),
                "ScheduledUtil/$albumSubDir"
            )
        }
        if (!baseDir.exists() && !baseDir.mkdirs()) {
            RunLogger.warn(context, TAG, "无法创建目录: ${baseDir.absolutePath}")
            return null
        }
        val file = File(baseDir, displayName)
        return try {
            FileOutputStream(file).use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)) {
                    throw IllegalStateException("bitmap.compress 返回 false")
                }
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(file.absolutePath),
                    arrayOf("image/jpeg"),
                    null
                )
            }
            RunLogger.info(context, TAG, "已备用保存: ${file.absolutePath}")
            file.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "备用路径写入失败", e)
            RunLogger.warn(context, TAG, "备用保存失败: ${e.message}")
            null
        }
    }
}
