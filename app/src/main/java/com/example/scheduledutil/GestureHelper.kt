package com.example.scheduledutil

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object GestureHelper {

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
            if (!dispatched && cont.isActive) cont.resume(false)
        }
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
                    onFinished(false)
                }
            }
        } else {
            null
        }

        return service.dispatchGesture(gesture, callback, mainHandler)
    }
}
