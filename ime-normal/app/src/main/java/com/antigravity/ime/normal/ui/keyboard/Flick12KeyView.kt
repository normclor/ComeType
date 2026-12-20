package com.antigravity.ime.normal.ui.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * Single Canvas-rendered 4x5 Japanese 12-key Flick keyboard View.
 * - Zero child Views, zero ripple/animation/sound/haptics.
 * - Live Canvas flick direction guide overlay while sliding a kana key.
 * - Spacebar horizontal slide cursor control + Backspace repeat & left-swipe word delete.
 */
class Flick12KeyView(
    context: Context,
    private val callbacks: Callbacks
) : View(context) {

    interface Callbacks {
        fun onFlickCommit(text: String)
        fun onToggleDakutenSmall()
        fun onBackspace()
        fun onDeleteWord()
        fun onSpace()
        fun onEnter()
        fun onMoveCursor(delta: Int)
        fun onToggleLang()
        fun onSwitchToQwerty()
        fun onSwitchToSymbol()
    }

    private var darkBg = true
    private var keyAlphaPercent = 78
    private var targetHeightPx = dp(250)
    private var ultraFastRender = false

    private val gapPx = dp(2).toFloat()
    private val flickThresholdPx = dp(24).toFloat()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val bgPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val keyPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val fnPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val accentPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val pressPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val guideBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val guideActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(20).toFloat()
    }
    private val fnTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(13).toFloat()
    }
    private val accentTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(18).toFloat()
        color = Color.WHITE
    }
    private val guideTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(16).toFloat()
    }

    private val handler = Handler(Looper.getMainLooper())
    private var repeatingBackspace = false
    private val backspaceRepeater = object : Runnable {
        override fun run() {
            if (!repeatingBackspace) return
            callbacks.onBackspace()
            handler.postDelayed(this, 55L)
        }
    }

    private var activePointerId = -1
    private var activeKey: Flick12KeyLayout.KeyDef? = null
    private var activeRow = -1
    private var activeCol = -1
    private var downX = 0f
    private var downY = 0f
    private var curX = 0f
    private var curY = 0f
    private var spaceMoved = false
    private var spaceLastStepX = 0f
    private var bsSwipedLeft = false
    private val tmpRect = RectF()

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        defaultFocusHighlightEnabled = false
        updatePaints()
    }

    fun configure(
        darkBg: Boolean,
        keyAlphaPercent: Int,
        heightDp: Int,
        ultraFast: Boolean
    ) {
        this.darkBg = darkBg
        this.keyAlphaPercent = keyAlphaPercent.coerceIn(0, 100)
        this.ultraFastRender = ultraFast
        val newH = dp(heightDp.coerceIn(150, 400))
        if (newH != targetHeightPx) {
            targetHeightPx = newH
            requestLayout()
        }
        updatePaints()
        invalidate()
    }

    private fun updatePaints() {
        val alpha = if (ultraFastRender) 255 else (keyAlphaPercent * 255) / 100
        if (darkBg) {
            bgPaint.color = Color.argb((alpha * 0.45f).toInt(), 12, 12, 16)
            keyPaint.color = Color.argb(alpha, 56, 56, 68)
            fnPaint.color = Color.argb(alpha, 38, 38, 48)
            accentPaint.color = Color.argb(alpha, 37, 99, 235)
            pressPaint.color = Color.argb(90, 255, 255, 255)
            guideBgPaint.color = Color.argb(240, 30, 32, 42)
            guideActivePaint.color = Color.rgb(37, 99, 235)
            textPaint.color = Color.WHITE
            fnTextPaint.color = Color.rgb(220, 224, 236)
            guideTextPaint.color = Color.WHITE
        } else {
            bgPaint.color = Color.argb((alpha * 0.45f).toInt(), 215, 218, 226)
            keyPaint.color = Color.argb(alpha, 252, 252, 255)
            fnPaint.color = Color.argb(alpha, 222, 226, 236)
            accentPaint.color = Color.argb(alpha, 37, 99, 235)
            pressPaint.color = Color.argb(45, 0, 0, 0)
            guideBgPaint.color = Color.argb(245, 248, 250, 255)
            guideActivePaint.color = Color.rgb(37, 99, 235)
            textPaint.color = Color.rgb(20, 22, 28)
            fnTextPaint.color = Color.rgb(36, 40, 50)
            guideTextPaint.color = Color.rgb(20, 22, 28)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, targetHeightPx)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val cellW = w / Flick12KeyLayout.COLS
        val cellH = h / Flick12KeyLayout.ROWS
        val mainOff = -(textPaint.descent() + textPaint.ascent()) * 0.5f
        val fnOff = -(fnTextPaint.descent() + fnTextPaint.ascent()) * 0.5f

        for (r in 0 until Flick12KeyLayout.ROWS) {
            for (c in 0 until Flick12KeyLayout.COLS) {
                val def = Flick12KeyLayout.GRID[r][c]
                tmpRect.set(c * cellW + gapPx, r * cellH + gapPx, (c + 1) * cellW - gapPx, (r + 1) * cellH - gapPx)
                val bg = when {
                    def.isAccent -> accentPaint
                    def.type == Flick12KeyLayout.KeyType.FUNCTION -> fnPaint
                    else -> keyPaint
                }
                canvas.drawRect(tmpRect, bg)
                if (r == activeRow && c == activeCol) {
                    canvas.drawRect(tmpRect, pressPaint)
                }
                val tp = when {
                    def.isAccent -> accentTextPaint
                    def.type == Flick12KeyLayout.KeyType.FUNCTION || def.label.length > 1 -> fnTextPaint
                    else -> textPaint
                }
                val off = if (tp === textPaint) mainOff else fnOff
                canvas.drawText(def.label, tmpRect.centerX(), tmpRect.centerY() + off, tp)
            }
        }

        // Live flick direction guide overlay for active kana key
        val key = activeKey
        if (key != null && key.type == Flick12KeyLayout.KeyType.FLICK_KANA && activeRow >= 0 && activeCol >= 0) {
            val dir = Flick12KeyLayout.resolveFlickDirection(curX - downX, curY - downY, flickThresholdPx)
            val cx = (activeCol + 0.5f) * cellW
            val cy = (activeRow + 0.5f) * cellH
            val boxW = dp(42).toFloat()
            val boxH = dp(38).toFloat()
            val offsets = arrayOf(
                0f to 0f,
                -boxW to 0f,
                0f to -boxH,
                boxW to 0f,
                0f to boxH
            )
            val gOff = -(guideTextPaint.descent() + guideTextPaint.ascent()) * 0.5f
            val savedColor = guideTextPaint.color
            for (i in 0 until minOf(key.chars.size, 5)) {
                val gx = (cx + offsets[i].first).coerceIn(boxW * 0.5f, w - boxW * 0.5f)
                val gy = (cy + offsets[i].second).coerceIn(boxH * 0.5f, h - boxH * 0.5f)
                tmpRect.set(gx - boxW * 0.48f, gy - boxH * 0.48f, gx + boxW * 0.48f, gy + boxH * 0.48f)
                val active = (i == dir)
                canvas.drawRoundRect(tmpRect, dp(6).toFloat(), dp(6).toFloat(), if (active) guideActivePaint else guideBgPaint)
                guideTextPaint.color = if (active) Color.WHITE else savedColor
                canvas.drawText(key.chars[i], gx, gy + gOff, guideTextPaint)
            }
            guideTextPaint.color = savedColor
        }
    }

    private fun stopBackspaceRepeat() {
        repeatingBackspace = false
        handler.removeCallbacks(backspaceRepeater)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x
                val y = event.y
                val r = ((y.coerceIn(0f, (height - 1).toFloat()) / height) * Flick12KeyLayout.ROWS).toInt().coerceIn(0, Flick12KeyLayout.ROWS - 1)
                val c = ((x.coerceIn(0f, (width - 1).toFloat()) / width) * Flick12KeyLayout.COLS).toInt().coerceIn(0, Flick12KeyLayout.COLS - 1)
                val key = Flick12KeyLayout.GRID[r][c]
                activePointerId = event.getPointerId(0)
                activeKey = key
                activeRow = r
                activeCol = c
                downX = x
                downY = y
                curX = x
                curY = y
                spaceMoved = false
                spaceLastStepX = x
                bsSwipedLeft = false

                if (key.type == Flick12KeyLayout.KeyType.FUNCTION) {
                    when (key.fnAction) {
                        Flick12KeyLayout.FnAction.BACKSPACE -> {
                            callbacks.onBackspace()
                            repeatingBackspace = true
                            handler.removeCallbacks(backspaceRepeater)
                            handler.postDelayed(backspaceRepeater, 350L)
                        }
                        Flick12KeyLayout.FnAction.CURSOR_LEFT -> callbacks.onMoveCursor(-1)
                        Flick12KeyLayout.FnAction.CURSOR_RIGHT -> callbacks.onMoveCursor(1)
                        Flick12KeyLayout.FnAction.DAKUTEN_SMALL -> callbacks.onToggleDakutenSmall()
                        Flick12KeyLayout.FnAction.TOGGLE_LANG -> callbacks.onToggleLang()
                        Flick12KeyLayout.FnAction.SWITCH_TO_QWERTY -> callbacks.onSwitchToQwerty()
                        Flick12KeyLayout.FnAction.SWITCH_TO_SYMBOL -> callbacks.onSwitchToSymbol()
                        Flick12KeyLayout.FnAction.ENTER -> callbacks.onEnter()
                        else -> Unit
                    }
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val pIdx = event.findPointerIndex(activePointerId)
                if (pIdx < 0) return true
                curX = event.getX(pIdx)
                curY = event.getY(pIdx)
                val key = activeKey ?: return true
                when {
                    key.type == Flick12KeyLayout.KeyType.FLICK_KANA -> invalidate()
                    key.fnAction == Flick12KeyLayout.FnAction.SPACE -> {
                        if (!spaceMoved && abs(curX - downX) > touchSlop) {
                            spaceMoved = true
                            spaceLastStepX = curX
                        }
                        if (spaceMoved) {
                            val stepPx = dp(14).toFloat()
                            val steps = ((curX - spaceLastStepX) / stepPx).toInt()
                            if (steps != 0) {
                                callbacks.onMoveCursor(steps)
                                spaceLastStepX += steps * stepPx
                            }
                        }
                    }
                    key.fnAction == Flick12KeyLayout.FnAction.BACKSPACE && !bsSwipedLeft -> {
                        if (downX - curX > dp(36)) {
                            bsSwipedLeft = true
                            stopBackspaceRepeat()
                            callbacks.onDeleteWord()
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val key = activeKey
                if (action == MotionEvent.ACTION_UP && key != null) {
                    when {
                        key.type == Flick12KeyLayout.KeyType.FLICK_KANA -> {
                            val ch = Flick12KeyLayout.resolveFlickChar(key.chars, curX - downX, curY - downY, flickThresholdPx)
                            if (ch.isNotEmpty()) callbacks.onFlickCommit(ch)
                        }
                        key.fnAction == Flick12KeyLayout.FnAction.SPACE && !spaceMoved -> {
                            callbacks.onSpace()
                        }
                    }
                }
                stopBackspaceRepeat()
                activePointerId = -1
                activeKey = null
                activeRow = -1
                activeCol = -1
                invalidate()
                return true
            }
        }
        return false
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
