package com.antigravity.ime.light

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Trace
import android.view.MotionEvent
import android.view.View

/**
 * Ultra-lightweight single Canvas View for the 5x9 monochrome grid.
 * - Zero animations, zero ripples, zero sound, zero haptics.
 * - Zero text/number labels on keys (completely blank monochrome rectangles).
 * - Never calls invalidate() on touch events.
 */
class LightGridView(
    context: Context,
    private val onCommitText: (String) -> Unit
) : View(context) {

    private var activeText: String = ""
    private var perKeyArray: Array<String> = Array(GridHitTester.TOTAL_CELLS) { "" }
    private var isDarkTheme: Boolean = true
    private var targetHeightPx: Int = dpToPx(250)

    private val bgPaint = Paint(0).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
    }

    private val keyPaint = Paint(0).apply {
        style = Paint.Style.FILL
        color = Color.rgb(34, 34, 34)
    }

    private val gapPx: Float = dpToPx(3).toFloat()
    private val cellRects: Array<RectF> = Array(GridHitTester.TOTAL_CELLS) { RectF() }

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        defaultFocusHighlightEnabled = false
    }

    fun applySnapshot(snapshot: LightSnapshot, isLandscape: Boolean) {
        activeText = snapshot.activeText
        for (i in 0 until GridHitTester.TOTAL_CELLS) {
            perKeyArray[i] = snapshot.perKeyTexts.getOrNull(i) ?: ""
        }
        val newHeight = dpToPx(if (isLandscape) snapshot.heightLandscapeDp else snapshot.heightPortraitDp)
        val themeChanged = (isDarkTheme != snapshot.isDarkTheme)
        isDarkTheme = snapshot.isDarkTheme
        if (isDarkTheme) {
            bgPaint.color = Color.BLACK
            keyPaint.color = Color.rgb(34, 34, 34)
        } else {
            bgPaint.color = Color.WHITE
            keyPaint.color = Color.rgb(228, 228, 228)
        }
        if (targetHeightPx != newHeight) {
            targetHeightPx = newHeight
            requestLayout()
        }
        if (themeChanged) {
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, targetHeightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val cellW = w.toFloat() / GridHitTester.COLS
        val cellH = h.toFloat() / GridHitTester.ROWS
        val halfGap = gapPx * 0.5f
        for (row in 0 until GridHitTester.ROWS) {
            val top = row * cellH + halfGap
            val bottom = (row + 1) * cellH - halfGap
            for (col in 0 until GridHitTester.COLS) {
                val left = col * cellW + halfGap
                val right = (col + 1) * cellW - halfGap
                cellRects[row * GridHitTester.COLS + col].set(left, top, right, bottom)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        Trace.beginSection("LightGridView.onDraw")
        try {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
            for (i in 0 until GridHitTester.TOTAL_CELLS) {
                canvas.drawRect(cellRects[i], keyPaint)
            }
        } finally {
            Trace.endSection()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            val idx = event.actionIndex
            val cell = GridHitTester.resolveCell(event.getX(idx), event.getY(idx), width, height)
            if (cell >= 0) {
                val custom = perKeyArray[cell]
                val resolved = if (custom.isNotEmpty()) custom else activeText
                if (resolved.isNotEmpty()) {
                    onCommitText(resolved)
                }
            }
            // Intentionally NO invalidate() here: zero visual change, zero latency.
            return true
        }
        return action == MotionEvent.ACTION_UP ||
            action == MotionEvent.ACTION_POINTER_UP ||
            action == MotionEvent.ACTION_MOVE ||
            action == MotionEvent.ACTION_CANCEL
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density + 0.5f).toInt()
    }
}
