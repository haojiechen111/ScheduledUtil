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
import com.example.scheduledutil.AutoAccessibilityService
import com.example.scheduledutil.MainActivity
import com.example.scheduledutil.help.GesturePathCodec

class GestureRecordService : Service() {

    private lateinit var windowManager: WindowManager
    private var controlPanel: View? = null
    private var captureOverlay: View? = null
    private var stepId: String = ""
    private var requestCode: Int = -1
    private var freeMode: Boolean = false
    private val freeGestures = mutableListOf<RecordedGesture>()

    private data class RecordedGesture(val encoded: String, val durationMs: Long, val pointCount: Int)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stepId = intent?.getStringExtra(EXTRA_STEP_ID).orEmpty()
        requestCode = intent?.getIntExtra(EXTRA_REQUEST_CODE, -1) ?: -1
        freeMode = intent?.getBooleanExtra(EXTRA_FREE_MODE, false) ?: false
        freeGestures.clear()
        // 单步模式必须有 stepId；自由模式无需 stepId
        if (requestCode < 0 || (!freeMode && stepId.isEmpty())) {
            stopSelf()
            return START_NOT_STICKY
        }
        removeOverlays()
        if (freeMode) {
            startFreeViaAccessibility()
        } else {
            showControlPanel()
        }
        return START_NOT_STICKY
    }

    /** 自由模式：交由无障碍服务捕获（可穿透转发，真正触发底层应用操作） */
    private fun startFreeViaAccessibility() {
        val service = AutoAccessibilityService.instance
        if (service == null) {
            GestureRecordSessionStore.markPendingReturn(
                applicationContext,
                requestCode,
                "请先开启无障碍服务后再使用自由记忆"
            )
            returnToApp(success = false)
            stopSelf()
            return
        }
        val started = service.startFreeCapture(
            onStroke = { points, durationMs -> recordFreeGesture(points, durationMs) },
            onFinish = { finishFreeRecording() },
            onCancel = { cancelAndExit() }
        )
        if (!started) {
            GestureRecordSessionStore.markPendingReturn(
                applicationContext,
                requestCode,
                "无法启动自由记忆捕获"
            )
            returnToApp(success = false)
            stopSelf()
        }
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
        if (freeMode) {
            showFreeCaptureOverlay()
            return
        }
        val captureView = GestureCaptureView(
            context = this,
            freeMode = false,
            onFinished = { points, durationMs -> finishRecording(points, durationMs) },
            onStepRecorded = { _, _ -> },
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

    /** 自由模式：全屏捕获层 + 悬浮「完成/取消」按钮与步数提示，连续记录多手势 */
    private fun showFreeCaptureOverlay() {
        val root = FrameLayout(this)

        val counterText = android.widget.TextView(this).apply {
            text = "已记录 0 步 · 每次滑动/点击自动记为一步"
            setTextColor(Color.WHITE)
            setBackgroundColor(0xB3000000.toInt())
            setPadding(dp(14), dp(8), dp(14), dp(8))
            textSize = 13f
        }

        val captureView = GestureCaptureView(
            context = this,
            freeMode = true,
            onFinished = { _, _ -> },
            onStepRecorded = { points, durationMs ->
                recordFreeGesture(points, durationMs)
                counterText.text = "已记录 ${freeGestures.size} 步 · 点右下「完成」结束"
            },
            onCancel = { }
        )

        val doneBtn = CircleIconButton(
            context = this,
            fillColor = 0xFF43A047.toInt(),
            icon = CircleIconButton.Icon.CHECK
        ) { finishFreeRecording() }

        val cancelBtn = CircleIconButton(
            context = this,
            fillColor = 0xCC455A64.toInt(),
            icon = CircleIconButton.Icon.CLOSE
        ) { cancelAndExit() }

        root.addView(
            captureView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            counterText,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                topMargin = dp(48)
            }
        )
        root.addView(
            cancelBtn,
            FrameLayout.LayoutParams(dp(52), dp(52)).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                leftMargin = dp(24)
                bottomMargin = dp(48)
            }
        )
        root.addView(
            doneBtn,
            FrameLayout.LayoutParams(dp(60), dp(60)).apply {
                gravity = Gravity.BOTTOM or Gravity.END
                rightMargin = dp(24)
                bottomMargin = dp(44)
            }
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

        windowManager.addView(root, params)
        captureOverlay = root
    }

    private fun recordFreeGesture(points: List<Pair<Float, Float>>, durationMs: Long) {
        if (points.isEmpty()) return
        val encoded = GesturePathCodec.encode(points)
        val duration = durationMs.coerceIn(100L, 8000L)
        freeGestures.add(RecordedGesture(encoded, duration, points.size))
    }

    private fun finishFreeRecording() {
        AutoAccessibilityService.instance?.stopFreeCapture()
        if (freeGestures.isEmpty()) {
            cancelAndExit()
            return
        }
        val steps = loadStepsForUpdate()
        freeGestures.forEachIndexed { i, g ->
            val label = if (g.pointCount <= 1) "点击" else "滑动"
            steps.add(
                ActionStep(
                    type = com.example.scheduledutil.StepType.GESTURE,
                    label = "手势${i + 1}·$label",
                    patternData = g.encoded,
                    patternDurationMs = g.durationMs
                )
            )
        }
        ActionStepStore.saveForTaskSync(applicationContext, requestCode, steps)
        val message = "自由记忆完成：新增 ${freeGestures.size} 个手势步骤"
        GestureRecordSessionStore.markPendingReturn(applicationContext, requestCode, message)
        removeOverlays()
        returnToApp(success = true)
        stopSelf()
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
        AutoAccessibilityService.instance?.stopFreeCapture()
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

        enum class Icon { PLAY, CLOSE, CHECK }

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
                Icon.CHECK -> {
                    val w = width.toFloat()
                    val h = height.toFloat()
                    canvas.drawLine(w * 0.28f, h * 0.52f, w * 0.44f, h * 0.68f, iconPaint)
                    canvas.drawLine(w * 0.44f, h * 0.68f, w * 0.72f, h * 0.34f, iconPaint)
                }
            }
        }
    }

    private class GestureCaptureView(
        context: Context,
        private val freeMode: Boolean,
        private val onFinished: (List<Pair<Float, Float>>, Long) -> Unit,
        private val onStepRecorded: (List<Pair<Float, Float>>, Long) -> Unit,
        private val onCancel: () -> Unit
    ) : View(context) {

        // 回放用绝对屏幕坐标；绘制用 view 局部坐标，避免因窗口 insets 偏移导致红点不跟手
        private val points = mutableListOf<Pair<Float, Float>>()
        private val drawPoints = mutableListOf<Pair<Float, Float>>()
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
                    drawPoints.clear()
                    addPoint(event.rawX, event.rawY, event.x, event.y)
                    downTime = System.currentTimeMillis()
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    addPoint(event.rawX, event.rawY, event.x, event.y)
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    addPoint(event.rawX, event.rawY, event.x, event.y)
                    val duration = (System.currentTimeMillis() - downTime).coerceIn(100L, 8000L)
                    if (points.isEmpty()) {
                        if (!freeMode) onCancel()
                    } else if (freeMode) {
                        // 自由模式：记为一步后清空画布，继续等待下一次手势
                        onStepRecorded(points.toList(), duration)
                        points.clear()
                        drawPoints.clear()
                        invalidate()
                    } else {
                        onFinished(points.toList(), duration)
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun addPoint(rawX: Float, rawY: Float, localX: Float, localY: Float) {
            val last = drawPoints.lastOrNull()
            if (last != null) {
                val dx = localX - last.first
                val dy = localY - last.second
                if (dx * dx + dy * dy < 100f) return
            }
            points.add(rawX to rawY)
            drawPoints.add(localX to localY)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (drawPoints.isEmpty()) return

            if (drawPoints.size == 1) {
                val (x, y) = drawPoints[0]
                canvas.drawCircle(x, y, 18f, dotPaint)
                return
            }

            for (i in 0 until drawPoints.lastIndex) {
                val (x1, y1) = drawPoints[i]
                val (x2, y2) = drawPoints[i + 1]
                canvas.drawLine(x1, y1, x2, y2, pathPaint)
            }
            val (lx, ly) = drawPoints.last()
            canvas.drawCircle(lx, ly, 14f, dotPaint)
        }
    }

    companion object {
        const val EXTRA_STEP_ID = "gesture_record_step_id"
        const val EXTRA_REQUEST_CODE = "gesture_record_request_code"
        const val EXTRA_FREE_MODE = "gesture_record_free_mode"

        fun start(context: Context, requestCode: Int, stepId: String, steps: List<ActionStep>) {
            GestureRecordSessionStore.begin(context, requestCode, stepId, steps)
            val intent = Intent(context, GestureRecordService::class.java).apply {
                putExtra(EXTRA_STEP_ID, stepId)
                putExtra(EXTRA_REQUEST_CODE, requestCode)
                putExtra(EXTRA_FREE_MODE, false)
            }
            context.startService(intent)
        }

        /** 自由模式：连续记录多个手势，结束后一次性追加为多个步骤 */
        fun startFree(context: Context, requestCode: Int, steps: List<ActionStep>) {
            GestureRecordSessionStore.beginFree(context, requestCode, steps)
            val intent = Intent(context, GestureRecordService::class.java).apply {
                putExtra(EXTRA_STEP_ID, "")
                putExtra(EXTRA_REQUEST_CODE, requestCode)
                putExtra(EXTRA_FREE_MODE, true)
            }
            context.startService(intent)
        }
    }
}
