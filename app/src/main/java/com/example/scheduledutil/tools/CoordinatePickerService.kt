package com.example.scheduledutil.tools

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class CoordinatePickerService : Service() {

    private lateinit var windowManager: WindowManager
    private var floatPanel: View? = null
    private var floatPanelParams: WindowManager.LayoutParams? = null
    private var pickOverlay: View? = null
    private val floatBounds = Rect()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        removeOverlays()
        showFloatPanel()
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

    private fun showFloatPanel() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val bg = GradientDrawable().apply {
                setColor(0xE61A1C1E.toInt())
                cornerRadius = dp(16).toFloat()
            }
            background = bg
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(12).toFloat()
        }

        val title = TextView(this).apply {
            text = "坐标获取 · 拖动"
            setTextColor(0xFFE3E2E6.toInt())
            textSize = 13f
        }

        val switchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val switchLabel = TextView(this).apply {
            text = "取点"
            setTextColor(0xFFBFC8CA.toInt())
            textSize = 12f
            setPadding(0, 0, dp(8), 0)
        }

        val pickSwitch = Switch(this).apply {
            isChecked = false
            setOnCheckedChangeListener { _, checked ->
                if (checked) showPickOverlay() else hidePickOverlay()
            }
        }

        switchRow.addView(switchLabel)
        switchRow.addView(pickSwitch)

        val closeBtn = TextView(this).apply {
            text = "关闭"
            setTextColor(0xFF82D3E0.toInt())
            textSize = 13f
            setPadding(0, dp(8), 0, 0)
            setOnClickListener { stopSelf() }
        }

        panel.addView(title)
        panel.addView(switchRow)
        panel.addView(closeBtn)

        val metrics = resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - dp(140)
            y = metrics.heightPixels / 2 - dp(60)
        }

        attachDragHandle(title, panel, params)
        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateFloatBounds(panel, params)
        }

        windowManager.addView(panel, params)
        floatPanel = panel
        floatPanelParams = params
        panel.post { updateFloatBounds(panel, params) }
    }

    private fun updateFloatBounds(panel: View, params: WindowManager.LayoutParams) {
        floatBounds.set(
            params.x,
            params.y,
            params.x + panel.width,
            params.y + panel.height
        )
    }

    private fun attachDragHandle(
        handle: View,
        panel: View,
        params: WindowManager.LayoutParams
    ) {
        var dragStartX = 0
        var dragStartY = 0
        var touchStartRawX = 0f
        var touchStartRawY = 0f
        var dragging = false

        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragStartX = params.x
                    dragStartY = params.y
                    touchStartRawX = event.rawX
                    touchStartRawY = event.rawY
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartRawX).toInt()
                    val dy = (event.rawY - touchStartRawY).toInt()
                    if (!dragging && (kotlin.math.abs(dx) > dp(4) || kotlin.math.abs(dy) > dp(4))) {
                        dragging = true
                    }
                    if (dragging) {
                        val metrics = resources.displayMetrics
                        val maxX = (metrics.widthPixels - panel.width).coerceAtLeast(0)
                        val maxY = (metrics.heightPixels - panel.height).coerceAtLeast(0)
                        params.x = (dragStartX + dx).coerceIn(0, maxX)
                        params.y = (dragStartY + dy).coerceIn(0, maxY)
                        windowManager.updateViewLayout(panel, params)
                        updateFloatBounds(panel, params)
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    true
                }

                else -> false
            }
        }
    }

    private fun showPickOverlay() {
        if (pickOverlay != null) {
            bringFloatPanelToFront()
            return
        }

        val overlay = object : View(this) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action != MotionEvent.ACTION_DOWN) return true
                val x = event.rawX.toInt()
                val y = event.rawY.toInt()
                if (floatBounds.contains(x, y)) {
                    return true
                }
                mainHandler.post {
                    Toast.makeText(
                        applicationContext,
                        "坐标: ($x, $y)",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                return true
            }
        }.apply {
            setBackgroundColor(0x18000000)
            isClickable = true
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        windowManager.addView(overlay, params)
        pickOverlay = overlay
        bringFloatPanelToFront()
    }

    /** 蒙层在下、悬浮窗在上，保证开关始终可点 */
    private fun bringFloatPanelToFront() {
        val panel = floatPanel ?: return
        val params = floatPanelParams ?: return
        try {
            windowManager.removeView(panel)
            windowManager.addView(panel, params)
            panel.post { updateFloatBounds(panel, params) }
        } catch (_: Exception) {
        }
    }

    private fun hidePickOverlay() {
        pickOverlay?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        pickOverlay = null
    }

    private fun removeOverlays() {
        hidePickOverlay()
        floatPanel?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        floatPanel = null
        floatPanelParams = null
        floatBounds.setEmpty()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        fun start(context: Context) {
            context.startService(Intent(context, CoordinatePickerService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CoordinatePickerService::class.java))
        }
    }
}
