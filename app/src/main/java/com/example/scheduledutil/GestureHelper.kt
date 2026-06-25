package com.example.scheduledutil

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object GestureHelper {

    private const val TAG = "GestureHelper"

    private val mainHandler = Handler(Looper.getMainLooper())

    fun click(x: Float, y: Float) {
        drawPath(listOf(x to y), durationMs = 100L)
    }

    /** 模拟双击（如锁屏「双击进行人脸识别」提示） */
    fun doubleClick(x: Float, y: Float, gapMs: Long = 120L) {
        click(x, y)
        try {
            Thread.sleep(gapMs)
        } catch (_: InterruptedException) {
        }
        click(x, y)
    }

    fun drawPath(points: List<Pair<Float, Float>>, durationMs: Long = 600L) {
        if (points.isEmpty()) return
        val service = AutoAccessibilityService.instance ?: return
        dispatchGesture(service, points, durationMs, null)
    }

    suspend fun drawPathAndWait(
        points: List<Pair<Float, Float>>,
        durationMs: Long = 600L
    ): Boolean {
        if (points.isEmpty()) return false
        val service = AutoAccessibilityService.instance ?: return false
        return suspendCancellableCoroutine { cont ->
            val dispatched = dispatchGesture(service, points, durationMs) { success ->
                if (cont.isActive) cont.resume(success)
            }
            if (!dispatched && cont.isActive) {
                Log.w(TAG, "dispatchGesture 未派发（系统未接受手势）")
                cont.resume(false)
            }
        }
    }

    /** 从屏幕底部边缘上滑（锁屏解锁常用） */
    suspend fun swipeUpFromBottom(
        centerX: Float,
        screenHeight: Float,
        durationMs: Long = 700L
    ): Boolean {
        val startY = screenHeight - 8f
        val endY = screenHeight * 0.18f
        val midY = screenHeight * 0.55f
        return drawPathAndWait(
            listOf(
                centerX to startY,
                centerX to midY,
                centerX to endY,
            ),
            durationMs
        )
    }

    private fun dispatchGesture(
        service: AccessibilityService,
        points: List<Pair<Float, Float>>,
        durationMs: Long,
        onFinished: ((Boolean) -> Unit)?
    ): Boolean {
        val path = Path().apply {
            val first = points.first()
            moveTo(first.first, first.second)
            points.drop(1).forEach { (x, y) ->
                lineTo(x, y)
            }
        }

        val gesture = GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(
                    path,
                    0,
                    durationMs.coerceAtLeast(100L)
                )
            )
            .build()

        val callback = if (onFinished != null) {
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    onFinished(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    Log.w(TAG, "dispatchGesture 被系统取消")
                    onFinished(false)
                }
            }
        } else {
            null
        }

        return service.dispatchGesture(gesture, callback, mainHandler)
    }
}
