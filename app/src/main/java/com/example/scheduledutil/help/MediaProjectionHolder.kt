package com.example.scheduledutil.help

import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import com.example.scheduledutil.MediaProjectionService
import com.example.scheduledutil.RunLogger

object MediaProjectionHolder {

    private const val TAG = "MediaProjection"

    @Volatile
    private var projection: MediaProjection? = null

    @Volatile
    private var hostToken: MediaProjectionService? = null

    @Volatile
    private var suppressStopCleanup = false

    private var stopCallback: MediaProjection.Callback? = null

    fun isReady(): Boolean = projection != null

    /** 截图前若会话丢失，尝试从本地授权恢复 */
    fun ensureReady(context: Context, waitMs: Long = 1500L): Boolean {
        if (isReady()) return true
        if (!MediaProjectionStore.hasSaved(context)) return false
        tryRestoreSession(context)
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline) {
            if (isReady()) return true
            Thread.sleep(100)
        }
        return isReady()
    }

    fun isHeldBy(token: MediaProjectionService): Boolean = hostToken === token

    fun createCaptureIntent(context: Context): Intent {
        val mgr = context.getSystemService(MediaProjectionManager::class.java)
        return mgr.createScreenCaptureIntent()
    }

    /** 点「授权截图」前先启动前台服务壳（getMediaProjection 要求前台服务已运行） */
    fun prepareForGrant(context: Context) {
        MediaProjectionService.startPrepare(context)
    }

    /**
     * 用户点「允许」后必须立刻在 Activity 中绑定；
     * 授权 Intent 有效期极短，不能等服务启动后再延迟调用。
     */
    fun completeGrantFromActivity(context: Context, resultCode: Int, data: Intent): Boolean {
        if (resultCode != android.app.Activity.RESULT_OK) return false
        val service = MediaProjectionService.instance
        if (service == null || !service.isForegroundActive) {
            RunLogger.error(context, TAG, "截图前台服务未就绪，请重试")
            return false
        }
        if (isReady()) return true
        return try {
            val mgr = context.getSystemService(MediaProjectionManager::class.java)
            val proj = mgr.getMediaProjection(resultCode, data)
            attach(proj, service)
            MediaProjectionStore.save(context, resultCode, data)
            context.sendBroadcast(
                Intent(MediaProjectionService.ACTION_READY).setPackage(context.packageName)
            )
            true
        } catch (e: Exception) {
            RunLogger.error(context, TAG, "截图授权绑定失败: ${e.message}", throwable = e)
            false
        }
    }

    /** App 启动时尝试用已保存的授权恢复截图服务 */
    fun tryRestoreSession(context: Context) {
        if (isReady()) return
        if (!MediaProjectionStore.hasSaved(context)) return
        // Android 14 (API 34)+ 起，系统禁止复用旧的 MediaProjection token，
        // getMediaProjection(旧token) 会抛 SecurityException，且以 mediaProjection
        // 类型启动前台服务时若无有效投影也会失败，进而触发 RemoteServiceException 崩溃。
        // 因此高版本上不做自动恢复，改为等待用户重新授权。
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            MediaProjectionStore.clear(context)
            RunLogger.warn(context, TAG, "系统限制：截图授权无法自动恢复，请重新授权一次")
            return
        }
        MediaProjectionService.startRestore(context)
    }

    fun attach(mediaProjection: MediaProjection?, host: MediaProjectionService) {
        detach(silent = true)
        MediaProjectionCaptureSession.release()
        projection = mediaProjection
        hostToken = host
        if (mediaProjection == null) return
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                if (suppressStopCleanup) {
                    suppressStopCleanup = false
                    return
                }
                handleProjectionStopped(host.applicationContext)
            }
        }
        stopCallback = callback
        mediaProjection.registerCallback(callback, null)
    }

    fun detach(silent: Boolean = false) {
        suppressStopCleanup = silent
        MediaProjectionCaptureSession.release()
        val current = projection
        val callback = stopCallback
        if (current != null && callback != null) {
            current.unregisterCallback(callback)
        }
        current?.stop()
        projection = null
        hostToken = null
        stopCallback = null
    }

    fun clear(context: Context) {
        detach(silent = true)
        MediaProjectionStore.clear(context)
        MediaProjectionService.stop(context)
    }

    private fun handleProjectionStopped(context: Context) {
        MediaProjectionCaptureSession.release()
        projection = null
        hostToken = null
        stopCallback = null
        if (MediaProjectionStore.hasSaved(context)) {
            RunLogger.warn(context, TAG, "截图会话中断，正在自动恢复…")
            MediaProjectionService.startRestore(context)
        } else {
            MediaProjectionService.stop(context)
        }
    }

    fun projection(): MediaProjection? = projection
}
