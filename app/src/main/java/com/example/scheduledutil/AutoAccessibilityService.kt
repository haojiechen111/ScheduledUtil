package com.example.scheduledutil

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

@SuppressLint("AccessibilityPolicy")
class AutoAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AutoAccessibilityService? = null
            private set

        private const val MOVE_SAMPLE_INTERVAL_MS = 24L
        private const val FORWARD_RESTORE_MS = 160L
        private const val MIN_MOVE_DISTANCE_SQ = 100f
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null

    // 自由记忆：捕获蒙层 + 控制条
    private var freeCapturing = false
    private var captureView: FreeCaptureView? = null
    private var captureParams: WindowManager.LayoutParams? = null
    private var controlBar: View? = null
    private var counterText: TextView? = null
    private val controlBarBounds = Rect()

    private var onStrokeRecorded: ((List<Pair<Float, Float>>, Long) -> Unit)? = null
    private var onFinishFree: (() -> Unit)? = null
    private var onCancelFree: (() -> Unit)? = null
    private var recordedCount = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onDestroy() {
        stopFreeCapture()
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                NodePrinter.printNodeTree()
            }
        }
    }

    override fun onInterrupt() {}

    // ============ 自由记忆捕获（借鉴 LiveMate：捕获→穿透转发→恢复捕获）============

    fun startFreeCapture(
        onStroke: (List<Pair<Float, Float>>, Long) -> Unit,
        onFinish: () -> Unit,
        onCancel: () -> Unit
    ): Boolean {
        if (freeCapturing) return true
        val wm = windowManager ?: return false
        freeCapturing = true
        recordedCount = 0
        onStrokeRecorded = onStroke
        onFinishFree = onFinish
        onCancelFree = onCancel
        showCaptureOverlay(wm)
        showControlBar(wm)
        return true
    }

    fun stopFreeCapture() {
        freeCapturing = false
        onStrokeRecorded = null
        onFinishFree = null
        onCancelFree = null
        removeOverlayViews()
    }

    private fun removeOverlayViews() {
        captureView?.let { runCatching { windowManager?.removeView(it) } }
        captureView = null
        captureParams = null
        controlBar?.let { runCatching { windowManager?.removeView(it) } }
        controlBar = null
        counterText = null
        controlBarBounds.setEmpty()
    }

    private fun showCaptureOverlay(wm: WindowManager) {
        val view = FreeCaptureView(this)
        captureView = view
        captureParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        wm.addView(view, captureParams)
    }

    private fun setCapturePassThrough(passThrough: Boolean) {
        val view = captureView ?: return
        val params = captureParams ?: return
        params.flags = if (passThrough) {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    private fun showControlBar(wm: WindowManager) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(0xE61A1A24.toInt())
                cornerRadius = dp(28).toFloat()
            }
            setPadding(dp(14), dp(8), dp(10), dp(8))
        }

        val counter = TextView(this).apply {
            text = "已记录 0 步 · 直接操作应用即可"
            setTextColor(Color.WHITE)
            textSize = 13f
        }
        counterText = counter

        val cancelBtn = CircleIconButton(this, 0xCC455A64.toInt(), CircleIconButton.Icon.CLOSE) {
            onCancelFree?.invoke()
        }
        val doneBtn = CircleIconButton(this, 0xFF43A047.toInt(), CircleIconButton.Icon.CHECK) {
            onFinishFree?.invoke()
        }

        bar.addView(
            counter,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(12) }
        )
        bar.addView(
            cancelBtn,
            LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(8) }
        )
        bar.addView(doneBtn, LinearLayout.LayoutParams(dp(46), dp(46)))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }
        wm.addView(bar, params)
        controlBar = bar
        bar.post { updateControlBarBounds() }
    }

    private fun updateControlBarBounds() {
        val bar = controlBar ?: return
        val loc = IntArray(2)
        bar.getLocationOnScreen(loc)
        controlBarBounds.set(
            loc[0] - dp(16),
            loc[1] - dp(16),
            loc[0] + bar.width + dp(16),
            loc[1] + bar.height + dp(16)
        )
    }

    private fun isInControlBar(x: Float, y: Float): Boolean {
        if (controlBarBounds.isEmpty) return false
        return controlBarBounds.contains(x.toInt(), y.toInt())
    }

    private fun onStrokeFinished(points: List<Pair<Float, Float>>, durationMs: Long) {
        if (points.isEmpty()) return
        recordedCount++
        counterText?.text = "已记录 $recordedCount 步 · 点右侧「完成」结束"
        onStrokeRecorded?.invoke(points, durationMs)
        forwardStrokeToApp(points, durationMs)
    }

    /** 把刚录制的手势穿透转发给底层应用，真正触发点击/滑动 */
    private fun forwardStrokeToApp(points: List<Pair<Float, Float>>, durationMs: Long) {
        val gesture = buildGesture(points, durationMs) ?: run {
            restoreCaptureDelayed()
            return
        }
        setCapturePassThrough(true)
        mainHandler.post {
            val callback = object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    restoreCaptureDelayed()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    restoreCaptureDelayed()
                }
            }
            if (!dispatchGesture(gesture, callback, null)) {
                restoreCaptureDelayed()
            }
        }
    }

    private fun restoreCaptureDelayed() {
        mainHandler.postDelayed({
            if (freeCapturing) setCapturePassThrough(false)
        }, FORWARD_RESTORE_MS)
    }

    private fun buildGesture(points: List<Pair<Float, Float>>, durationMs: Long): GestureDescription? {
        if (points.isEmpty()) return null
        val path = android.graphics.Path().apply {
            val first = points.first()
            moveTo(first.first, first.second)
            points.drop(1).forEach { (x, y) -> lineTo(x, y) }
        }
        return GestureDescription.Builder()
            .addStroke(
                GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(50L, 8000L))
            )
            .build()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    /** 捕获蒙层：记录单笔手势，抬起后回调 */
    private inner class FreeCaptureView(context: android.content.Context) : View(context) {
        private val points = mutableListOf<Pair<Float, Float>>()
        private var downTime = 0L
        private var lastSampleTime = 0L
        private var excluded = false

        init {
            setBackgroundColor(0x11000000)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (!freeCapturing) return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // 落在控制条区域的触摸不录制，交给控制条处理
                    if (isInControlBar(event.rawX, event.rawY)) {
                        excluded = true
                        return false
                    }
                    excluded = false
                    points.clear()
                    downTime = System.currentTimeMillis()
                    lastSampleTime = downTime
                    points.add(event.rawX to event.rawY)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (excluded) return false
                    val now = System.currentTimeMillis()
                    if (now - lastSampleTime < MOVE_SAMPLE_INTERVAL_MS) return true
                    lastSampleTime = now
                    addPoint(event.rawX, event.rawY)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (excluded) {
                        excluded = false
                        return false
                    }
                    addPoint(event.rawX, event.rawY)
                    val duration = (System.currentTimeMillis() - downTime).coerceIn(80L, 8000L)
                    val snapshot = points.toList()
                    points.clear()
                    if (snapshot.isNotEmpty()) onStrokeFinished(snapshot, duration)
                    return true
                }
                else -> return true
            }
        }

        private fun addPoint(x: Float, y: Float) {
            val last = points.lastOrNull()
            if (last != null) {
                val dx = x - last.first
                val dy = y - last.second
                if (dx * dx + dy * dy < MIN_MOVE_DISTANCE_SQ) return
            }
            points.add(x to y)
        }
    }

    private class CircleIconButton(
        context: android.content.Context,
        private val fillColor: Int,
        private val icon: Icon,
        onClick: () -> Unit
    ) : FrameLayout(context) {

        enum class Icon { CLOSE, CHECK }

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }

        init {
            setWillNotDraw(false)
            isClickable = true
            setOnClickListener { onClick() }
        }

        override fun onDraw(canvas: Canvas) {
            val r = width / 2f
            canvas.drawCircle(r, r, r - 2f, fillPaint)
            val w = width.toFloat()
            val h = height.toFloat()
            when (icon) {
                Icon.CLOSE -> {
                    val pad = w * 0.32f
                    canvas.drawLine(pad, pad, w - pad, h - pad, iconPaint)
                    canvas.drawLine(w - pad, pad, pad, h - pad, iconPaint)
                }
                Icon.CHECK -> {
                    canvas.drawLine(w * 0.28f, h * 0.52f, w * 0.44f, h * 0.68f, iconPaint)
                    canvas.drawLine(w * 0.44f, h * 0.68f, w * 0.72f, h * 0.34f, iconPaint)
                }
            }
        }
    }
}