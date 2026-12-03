package com.example.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.example.domain.ChartOverlayPayload
import com.example.domain.TradeDirection
import kotlin.math.abs

class FloatingOverlayManager(
    private val context: Context,
    private val onScanClicked: () -> Unit,
    private val onClearHudClicked: () -> Unit
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var buttonContainer: LinearLayout? = null
    private var hudView: ChartHudOverlayView? = null
    private var statusBadge: TextView? = null
    private var clearHudBtn: TextView? = null
    private var goldButtonView: TextView? = null

    private var buttonParams: WindowManager.LayoutParams? = null
    private var hudParams: WindowManager.LayoutParams? = null

    private val overlayWindowType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    fun canDrawOverlay(): Boolean = Settings.canDrawOverlays(context)

    @SuppressLint("ClickableViewAccessibility")
    fun showButtonOverlay() {
        if (!canDrawOverlay() || buttonContainer != null) return

        val density = context.resources.displayMetrics.density
        val buttonSizePx = (58 * density).toInt()
        val padPx = (6 * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val orb = TextView(context).apply {
            text = "MS"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(0xFF1A1400.toInt())
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFFFFDF70.toInt(), 0xFFF4C430.toInt(), 0xFFB38B1D.toInt())
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((2 * density).toInt(), 0xFFFFF3C4.toInt())
            }
            elevation = 10f * density
        }

        val pill = TextView(context).apply {
            text = "جاهز للمسح"
            textSize = 11.5f
            setTextColor(0xFFF3F6FC.toInt())
            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 18f * density
                setColor(0xE6121722.toInt())
                setStroke((1 * density).toInt(), 0x80F4C430.toInt())
            }
            visibility = View.GONE
        }

        val clearBtn = TextView(context).apply {
            text = "✕"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFFF3F6FC.toInt())
            setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE6331418.toInt())
                setStroke((1 * density).toInt(), 0xFFEF4444.toInt())
            }
            visibility = View.GONE
            setOnClickListener {
                onClearHudClicked()
            }
        }

        root.addView(orb, LinearLayout.LayoutParams(buttonSizePx, buttonSizePx))
        val pillLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = padPx }
        root.addView(pill, pillLp)
        val clearLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = padPx }
        root.addView(clearBtn, clearLp)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (20 * density).toInt()
            y = (180 * density).toInt()
        }

        var initialX = 0
        var initialY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var isDragging = false

        orb.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    isDragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (event.rawY - touchStartY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        isDragging = true
                        params.x = initialX + dx
                        params.y = initialY + dy
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging) {
                        onScanClicked()
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(root, params)
        buttonContainer = root
        buttonParams = params
        goldButtonView = orb
        statusBadge = pill
        clearHudBtn = clearBtn

        ServerStateHolder.update { it.copy(isOverlayVisible = true) }
    }

    fun hideButtonOverlay() {
        buttonContainer?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        buttonContainer = null
        buttonParams = null
        goldButtonView = null
        statusBadge = null
        clearHudBtn = null
        hideChartHudOverlay()
        ServerStateHolder.update { it.copy(isOverlayVisible = false) }
    }

    fun setTemporarilyHiddenForCapture(hidden: Boolean) {
        val vis = if (hidden) View.INVISIBLE else View.VISIBLE
        buttonContainer?.visibility = vis
        hudView?.visibility = vis
    }

    fun updateRuntimeState(state: ServerRuntimeState) {
        goldButtonView?.text = if (state.isScanning) "•••" else "MS"
        val badge = statusBadge
        if (badge != null) {
            if (state.isScanning || state.lastError != null || state.scansCompleted > 0) {
                badge.visibility = View.VISIBLE
                badge.text = state.lastError ?: state.scanStageText
            } else {
                badge.visibility = View.GONE
            }
        }

        val payload = state.activeOverlayPayload
        clearHudBtn?.visibility = if (payload != null) View.VISIBLE else View.GONE

        if (payload != null && canDrawOverlay() && buttonContainer != null) {
            showOrUpdateChartHudOverlay(payload)
        } else {
            hideChartHudOverlay()
        }
    }

    private fun showOrUpdateChartHudOverlay(payload: ChartOverlayPayload) {
        if (!canDrawOverlay()) return
        if (hudView == null) {
            val view = ChartHudOverlayView(context)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                overlayWindowType,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            windowManager.addView(view, params)
            hudView = view
            hudParams = params
        }
        hudView?.updatePayload(payload)
    }

    private fun hideChartHudOverlay() {
        hudView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        hudView = null
        hudParams = null
    }
}

private class ChartHudOverlayView(context: Context) : FrameLayout(context) {
    private var payload: ChartOverlayPayload? = null
    private val density = context.resources.displayMetrics.density

    private val bullFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x2610B981
        style = Paint.Style.FILL
    }
    private val bullStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC10B981.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
    }
    private val bearFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x26EF4444
        style = Paint.Style.FILL
    }
    private val bearStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCCEF4444.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
        pathEffect = DashPathEffect(floatArrayOf(14f, 8f), 0f)
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = 11f * density
        typeface = Typeface.DEFAULT_BOLD
    }

    init {
        setWillNotDraw(false)
    }

    fun updatePayload(newPayload: ChartOverlayPayload) {
        payload = newPayload
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val data = payload ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val minP = data.axisMinPrice
        val maxP = data.axisMaxPrice
        val priceRange = (maxP - minP).takeIf { it > 0.0 } ?: return

        // Calibrate vertical plot zone for MetaTrader 5 chart canvas
        val plotTop = h * 0.14f
        val plotBottom = h * 0.78f
        val plotLeft = w * 0.04f
        val plotRight = w * 0.85f

        fun priceToY(price: Double): Float {
            val clamped = price.coerceIn(minP, maxP)
            val ratio = ((maxP - clamped) / priceRange).toFloat()
            return plotTop + ratio * (plotBottom - plotTop)
        }

        // Draw FVG Zones
        data.fvgZones.forEachIndexed { idx, fvg ->
            val topY = priceToY(fvg.topPrice)
            val botY = priceToY(fvg.bottomPrice)
            val rectTop = minOf(topY, botY)
            val rectBot = maxOf(topY, botY).coerceAtLeast(rectTop + 6f * density)
            val zoneLeft = plotLeft + (idx * 14f * density).coerceAtMost(plotRight * 0.35f)
            val rect = RectF(zoneLeft, rectTop, plotRight, rectBot)

            canvas.drawRect(rect, if (fvg.isBullish) bullFillPaint else bearFillPaint)
            canvas.drawRect(rect, if (fvg.isBullish) bullStrokePaint else bearStrokePaint)

            textPaint.color = if (fvg.isBullish) 0xFF6EE7B7.toInt() else 0xFFFCA5A5.toInt()
            val label = if (fvg.isBullish) "FVG+" else "FVG-"
            canvas.drawText(label, zoneLeft + 6f * density, rectTop + 12f * density, textPaint)
        }

        // Draw Entry / SL / TP1 / TP2 horizontal lines
        fun drawPriceLevel(label: String, price: Double?, colorInt: Int) {
            if (price == null) return
            val y = priceToY(price)
            linePaint.color = colorInt
            canvas.drawLine(plotLeft, y, plotRight, y, linePaint)

            badgeBgPaint.color = colorInt
            val tag = "$label ${String.format(java.util.Locale.US, "%.2f", price)}"
            val tagWidth = textPaint.measureText(tag) + 14f * density
            val tagRect = RectF(plotRight - tagWidth, y - 18f * density, plotRight, y - 2f * density)
            canvas.drawRoundRect(tagRect, 6f * density, 6f * density, badgeBgPaint)
            textPaint.color = 0xFF0B0E14.toInt()
            canvas.drawText(tag, tagRect.left + 7f * density, tagRect.bottom - 4f * density, textPaint)
        }

        drawPriceLevel("ENTRY", data.entry, 0xFFF4C430.toInt())
        drawPriceLevel("SL", data.stopLoss, 0xFFEF4444.toInt())
        drawPriceLevel("TP1", data.tp1, 0xFF10B981.toInt())
        drawPriceLevel("TP2", data.tp2, 0xFF34D399.toInt())

        // Draw floating BUY / SELL badge at top right of chart plot
        if (data.direction != TradeDirection.NONE) {
            val isBuy = data.direction == TradeDirection.BUY
            badgeBgPaint.color = if (isBuy) 0xE610B981.toInt() else 0xE6EF4444.toInt()
            textPaint.color = 0xFFFFFFFF.toInt()
            val signalText = if (isBuy) "▲ BUY ${data.symbol} (${data.timeframe})" else "▼ SELL ${data.symbol} (${data.timeframe})"
            val tw = textPaint.measureText(signalText) + 20f * density
            val pillRect = RectF(plotRight - tw, plotTop, plotRight, plotTop + 26f * density)
            canvas.drawRoundRect(pillRect, 12f * density, 12f * density, badgeBgPaint)
            canvas.drawText(signalText, pillRect.left + 10f * density, pillRect.bottom - 8f * density, textPaint)
        }
    }
}
