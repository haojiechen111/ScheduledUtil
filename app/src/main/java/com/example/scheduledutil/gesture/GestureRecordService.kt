package com.example.scheduledutil.gesture

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.example.scheduledutil.ActionStep
import com.example.scheduledutil.ActionStepStore
import com.example.scheduledutil.MainActivity
import com.example.scheduledutil.help.GesturePathCodec

class GestureRecordService : Service() {

    private lateinit var windowManager: WindowManager
    private var controlPanel: View? = null
    private var captureOverlay: View? = null
    private var stepId: String = ""
    private var requestCode: Int = -1

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stepId = intent?.getStringExtra(EXTRA_STEP_ID).orEmpty()
        requestCode = intent?.getIntExtra(EXTRA_REQUEST_CODE, -1) ?: -1
        if (stepId.isEmpty() || requestCode < 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        removeOverlays()
        showControlPanel()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        removeOverlays()
        super.onDestroy()
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun showControlPanel() {
        val buttonSize = dp(44)
        val gap = dp(10)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val bg = GradientDrawable().apply {
                setColor(0xCC1A1A24.toInt())
                cornerRadius = dp(28).toFloat()
            }
            background = bg
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        val startBtn = CircleIconButton(
            context = this,
            fillColor = 0xFF43A047.toInt(),
            icon = CircleIconButton.Icon.PLAY
        ) { startCapture() }

        val closeBtn = CircleIconButton(
            context = this,
            fillColor = 0xCC455A64.toInt(),
            icon = CircleIconButton.Icon.CLOSE
        ) { cancelAndExit() }

        panel.addView(
            startBtn,
            LinearLayout.LayoutParams(buttonSize, buttonSize).apply { marginEnd = gap }
        )
        panel.addView(closeBtn, LinearLayout.LayoutParams(buttonSize, buttonSize))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(12)
        }

        windowManager.addView(panel, params)
        controlPanel = panel
    }

    private fun startCapture() {
        removeControlPanel()
        showCaptureOverlay()
    }

    private fun showCaptureOverlay() {
        val captureView = GestureCaptureView(
            context = this,
            onFinished = { points, durationMs -> finishRecording(points, durationMs) },
            onCancel = { cancelAndExit() }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        windowManager.addView(captureView, params)
        captureOverlay = captureView
    }

    private fun finishRecording(points: List<Pair<Float, Float>>, durationMs: Long) {
        if (points.isEmpty()) {
            cancelAndExit()
            return
        }

        val encoded = GesturePathCodec.encode(points)
        val duration = durationMs.coerceIn(100L, 8000L)
        val label = if (points.size <= 1) "点击" else "滑动"
        val saved = saveGestureToStep(encoded, duration, label)
        val message = if (saved) {
            "手势已记录：${GesturePathCodec.describe(encoded)}"
        } else {
            "手势录制失败：未找到对应步骤"
        }

        GestureRecordResultStore.setResult(stepId, encoded, duration, points.size)
        GestureRecordSessionStore.markPendingReturn(applicationContext, requestCode, message)
        removeOverlays()
        returnToApp(success = saved)
        stopSelf()
    }

    private fun saveGestureToStep(encoded: String, durationMs: Long, defaultLabel: String): Boolean {
        val steps = loadStepsForUpdate()
        val idx = steps.indexOfFirst { it.id == stepId }
        if (idx < 0) return false
        val current = steps[idx]
        steps[idx] = current.copy(
            patternData = encoded,
            patternDurationMs = durationMs,
            label = current.label.ifBlank { defaultLabel }
        )
        ActionStepStore.saveForTaskSync(applicationContext, requestCode, steps)
        return true
    }

    /** 优先用录制开始时的步骤快照，避免磁盘未同步或 ID 不一致 */
    private fun loadStepsForUpdate(): MutableList<ActionStep> {
        val snapshot = GestureRecordSessionStore.loadStepsSnapshot(applicationContext)
        if (snapshot != null && snapshot.isNotEmpty()) {
            return snapshot.toMutableList()
        }
        return ActionStepStore.loadForTask(applicationContext, requestCode).toMutableList()
    }

    private fun cancelAndExit() {
        removeOverlays()
        GestureRecordSessionStore.markPendingReturn(applicationContext, requestCode, "")
        returnToApp(success = false)
        stopSelf()
    }

    private fun returnToApp(success: Boolean) {
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
            putExtra(MainActivity.EXTRA_RESTORE_TASK_CODE, requestCode)
            putExtra(MainActivity.EXTRA_GESTURE_RECORD_DONE, success)
        }
        startActivity(launch)
    }

    private fun removeControlPanel() {
        controlPanel?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        controlPanel = null
    }

    private fun removeCaptureOverlay() {
        captureOverlay?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        captureOverlay = null
    }

    private fun removeOverlays() {
        removeCaptureOverlay()
        removeControlPanel()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    /** 圆形图标按钮（无文字） */
    private class CircleIconButton(
        context: Context,
        private val fillColor: Int,
        private val icon: Icon,
        onClick: () -> Unit
    ) : FrameLayout(context) {

        enum class Icon { PLAY, CLOSE }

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
            isFocusable = true
            setOnClickListener { onClick() }
        }

        override fun onDraw(canvas: Canvas) {
            val r = width / 2f
            canvas.drawCircle(r, r, r - 2f, fillPaint)
            when (icon) {
                Icon.PLAY -> {
                    val cx = width * 0.42f
                    val cy = height / 2f
                    val s = width * 0.22f
                    val path = android.graphics.Path().apply {
                        moveTo(cx - s * 0.4f, cy - s)
                        lineTo(cx + s, cy)
                        lineTo(cx - s * 0.4f, cy + s)
                        close()
                    }
                    val playPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.FILL
                        color = Color.WHITE
                    }
                    canvas.drawPath(path, playPaint)
                }
                Icon.CLOSE -> {
                    val pad = width * 0.32f
                    canvas.drawLine(pad, pad, width - pad, height - pad, iconPaint)
                    canvas.drawLine(width - pad, pad, pad, height - pad, iconPaint)
                }
            }
        }
    }

    private class GestureCaptureView(
        context: Context,
        private val onFinished: (List<Pair<Float, Float>>, Long) -> Unit,
        private val onCancel: () -> Unit
    ) : View(context) {

        private val points = mutableListOf<Pair<Float, Float>>()
        private var downTime = 0L
        private val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5252.toInt()
            strokeWidth = 10f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5252.toInt()
            style = Paint.Style.FILL
        }

        init {
            setBackgroundColor(0x18000000)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    points.clear()
                    addPoint(event.rawX, event.rawY)
                    downTime = System.currentTimeMillis()
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    addPoint(event.rawX, event.rawY)
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    addPoint(event.rawX, event.rawY)
                    val duration = (System.currentTimeMillis() - downTime).coerceIn(100L, 8000L)
                    if (points.isEmpty()) {
                        onCancel()
                    } else {
                        onFinished(points.toList(), duration)
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun addPoint(x: Float, y: Float) {
            val last = points.lastOrNull()
            if (last != null) {
                val dx = x - last.first
                val dy = y - last.second
                if (dx * dx + dy * dy < 100f) return
            }
            points.add(x to y)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (points.isEmpty()) return

            if (points.size == 1) {
                val (x, y) = points[0]
                canvas.drawCircle(x, y, 18f, dotPaint)
                return
            }

            for (i in 0 until points.lastIndex) {
                val (x1, y1) = points[i]
                val (x2, y2) = points[i + 1]
                canvas.drawLine(x1, y1, x2, y2, pathPaint)
            }
            val (lx, ly) = points.last()
            canvas.drawCircle(lx, ly, 14f, dotPaint)
        }
    }

    companion object {
        const val EXTRA_STEP_ID = "gesture_record_step_id"
        const val EXTRA_REQUEST_CODE = "gesture_record_request_code"

        fun start(context: Context, requestCode: Int, stepId: String, steps: List<ActionStep>) {
            GestureRecordSessionStore.begin(context, requestCode, stepId, steps)
            val intent = Intent(context, GestureRecordService::class.java).apply {
                putExtra(EXTRA_STEP_ID, stepId)
                putExtra(EXTRA_REQUEST_CODE, requestCode)
            }
            context.startService(intent)
        }
    }
}
