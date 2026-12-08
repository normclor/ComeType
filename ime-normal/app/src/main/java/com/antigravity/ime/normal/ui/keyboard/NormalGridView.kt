package com.antigravity.ime.normal.ui.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Trace
import android.view.MotionEvent
import android.view.View
import com.antigravity.ime.normal.core.GridCellRole
import com.antigravity.ime.normal.core.GridHitTester

/**
 * Normal Edition customizable Grid Canvas View (1x1 up to 8x12, default 5x9):
 * - Zero animations, zero ripples, zero sound, zero haptics.
 * - Supports per-cell roles (KEY1, KEY2, BACKSPACE, ENTER, SPACE, EMPTY).
 * - Zero numbers ("1" / "2") drawn anywhere.
 * - Supports RGB_565 pre-baked single-blit rendering in Ultra-Fast Render Mode.
 */
class NormalGridView(
    context: Context,
    private val onCellTap: (cellIndex: Int) -> Unit
) : View(context) {

    private var targetHeightPx: Int = dp(250)
    private var currentRows: Int = GridHitTester.ROWS
    private var currentCols: Int = GridHitTester.COLS
    private var currentRoles: Array<GridCellRole> = GridHitTester.defaultRoles().toTypedArray()

    private var lastDarkBg: Boolean? = null
    private var lastAlphaPercent: Int = -1
    private var lastHeightDp: Int = -1
    private var lastUltraFast: Boolean? = null
    private var lastRows: Int = -1
    private var lastCols: Int = -1
    private var lastRolesSignature: Int = 0

    private var bakedBitmap: Bitmap? = null
    private val gapPx: Float = dp(3).toFloat()
    private var cellRects = Array(GridHitTester.TOTAL_CELLS) { RectF() }

    private val bgPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val key1Paint = Paint(0).apply { style = Paint.Style.FILL }
    private val key2Paint = Paint(0).apply { style = Paint.Style.FILL }
    private val fnPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2).toFloat()
        strokeCap = Paint.Cap.ROUND
    }
    private val symbolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(16).toFloat()
    }

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        defaultFocusHighlightEnabled = false
        applyAppearance(
            rows = GridHitTester.ROWS,
            cols = GridHitTester.COLS,
            cellRoles = GridHitTester.defaultRoles(),
            darkBg = true,
            keyAlphaPercent = 78,
            heightDp = 250,
            ultraFast = false
        )
    }

    fun applyAppearance(
        rows: Int = GridHitTester.ROWS,
        cols: Int = GridHitTester.COLS,
        cellRoles: List<GridCellRole> = emptyList(),
        darkBg: Boolean,
        keyAlphaPercent: Int,
        heightDp: Int,
        ultraFast: Boolean = false
    ) {
        val r = rows.coerceIn(GridHitTester.MIN_ROWS, GridHitTester.MAX_ROWS)
        val c = cols.coerceIn(GridHitTester.MIN_COLS, GridHitTester.MAX_COLS)
        val visibleCount = r * c
        var sig = 1
        for (i in 0 until visibleCount) {
            sig = 31 * sig + (cellRoles.getOrNull(i) ?: GridCellRole.KEY1).ordinal
        }

        val clampedAlpha = if (ultraFast) 100 else keyAlphaPercent.coerceIn(0, 100)
        if (lastDarkBg == darkBg &&
            lastAlphaPercent == clampedAlpha &&
            lastHeightDp == heightDp &&
            lastUltraFast == ultraFast &&
            lastRows == r &&
            lastCols == c &&
            lastRolesSignature == sig
        ) {
            return
        }

        val dimsChanged = (lastRows != r || lastCols != c)
        val visualChanged = (lastDarkBg != darkBg ||
            lastAlphaPercent != clampedAlpha ||
            lastUltraFast != ultraFast ||
            dimsChanged ||
            lastRolesSignature != sig)

        lastDarkBg = darkBg
        lastAlphaPercent = clampedAlpha
        lastHeightDp = heightDp
        lastUltraFast = ultraFast
        lastRows = r
        lastCols = c
        lastRolesSignature = sig

        currentRows = r
        currentCols = c
        for (i in 0 until GridHitTester.MAX_TOTAL_CELLS) {
            currentRoles[i] = cellRoles.getOrNull(i) ?: GridCellRole.KEY1
        }

        val alpha = if (ultraFast) 255 else (clampedAlpha * 255) / 100
        if (darkBg) {
            bgPaint.color = Color.rgb(18, 18, 22)
            key1Paint.color = Color.argb(alpha, 42, 42, 50)
            fnPaint.color = Color.argb(alpha, 30, 32, 40)
            key2Paint.color = Color.argb(if (ultraFast) 255 else alpha.coerceAtLeast(110), 0, 145, 190)
            iconPaint.color = Color.WHITE
            symbolPaint.color = Color.WHITE
        } else {
            bgPaint.color = Color.rgb(242, 242, 246)
            key1Paint.color = Color.argb(alpha, 232, 234, 240)
            fnPaint.color = Color.argb(alpha, 206, 210, 220)
            key2Paint.color = Color.argb(if (ultraFast) 255 else alpha.coerceAtLeast(110), 25, 118, 210)
            iconPaint.color = Color.WHITE
            symbolPaint.color = Color.rgb(20, 20, 26)
        }
        iconPaint.isAntiAlias = !ultraFast
        symbolPaint.isAntiAlias = !ultraFast

        if (dimsChanged || cellRects.size != visibleCount) {
            computeCellRects(width, height)
        }

        val newH = dp(heightDp)
        if (targetHeightPx != newH) {
            targetHeightPx = newH
            requestLayout()
        }

        if (ultraFast) {
            rebuildBakedBitmap(width, height)
        } else {
            releaseCachedBitmap()
        }

        if (visualChanged) {
            invalidate()
        }
    }

    fun releaseCachedBitmap() {
        bakedBitmap?.recycle()
        bakedBitmap = null
    }

    override fun onDetachedFromWindow() {
        releaseCachedBitmap()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, targetHeightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeCellRects(w, h)
        if (lastUltraFast == true) {
            rebuildBakedBitmap(w, h)
        }
    }

    private fun computeCellRects(w: Int, h: Int) {
        val total = currentRows * currentCols
        if (cellRects.size != total) {
            cellRects = Array(total) { RectF() }
        }
        if (w <= 0 || h <= 0) return
        val cellW = w.toFloat() / currentCols
        val cellH = h.toFloat() / currentRows
        val halfGap = gapPx * 0.5f
        for (row in 0 until currentRows) {
            val top = row * cellH + halfGap
            val bottom = (row + 1) * cellH - halfGap
            for (col in 0 until currentCols) {
                val left = col * cellW + halfGap
                val right = (col + 1) * cellW - halfGap
                cellRects[row * currentCols + col].set(left, top, right, bottom)
            }
        }
    }

    private fun rebuildBakedBitmap(w: Int, h: Int) {
        releaseCachedBitmap()
        if (w <= 0 || h <= 0) return
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        drawGridCells(c)
        bakedBitmap = bmp
    }

    private fun drawGridCells(canvas: Canvas) {
        val baselineOffset = -(symbolPaint.descent() + symbolPaint.ascent()) * 0.5f
        for (i in cellRects.indices) {
            val rect = cellRects[i]
            when (currentRoles.getOrElse(i) { GridCellRole.KEY1 }) {
                GridCellRole.EMPTY -> Unit
                GridCellRole.KEY2 -> {
                    canvas.drawRect(rect, key2Paint)
                    drawShuffleIcon(canvas, rect)
                }
                GridCellRole.BACKSPACE -> {
                    canvas.drawRect(rect, fnPaint)
                    canvas.drawText("⌫", rect.centerX(), rect.centerY() + baselineOffset, symbolPaint)
                }
                GridCellRole.ENTER -> {
                    canvas.drawRect(rect, fnPaint)
                    canvas.drawText("↵", rect.centerX(), rect.centerY() + baselineOffset, symbolPaint)
                }
                GridCellRole.SPACE -> {
                    canvas.drawRect(rect, fnPaint)
                    canvas.drawText("␣", rect.centerX(), rect.centerY() + baselineOffset, symbolPaint)
                }
                GridCellRole.KEY1 -> {
                    canvas.drawRect(rect, key1Paint)
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        Trace.beginSection("NormalGridView.onDraw")
        try {
            val bmp = bakedBitmap
            if (lastUltraFast == true && bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, 0f, 0f, null)
            } else {
                drawGridCells(canvas)
            }
        } finally {
            Trace.endSection()
        }
    }

    private fun drawShuffleIcon(canvas: Canvas, rect: RectF) {
        val cx = rect.centerX()
        val cy = rect.centerY()
        val rx = minOf(rect.width() * 0.24f, dp(14).toFloat())
        val ry = minOf(rect.height() * 0.18f, dp(9).toFloat())
        val ah = minOf(rx, ry) * 0.45f

        canvas.drawLine(cx - rx, cy - ry, cx + rx, cy + ry, iconPaint)
        canvas.drawLine(cx - rx, cy + ry, cx + rx, cy - ry, iconPaint)

        canvas.drawLine(cx + rx, cy - ry, cx + rx - ah, cy - ry, iconPaint)
        canvas.drawLine(cx + rx, cy - ry, cx + rx, cy - ry + ah, iconPaint)

        canvas.drawLine(cx + rx, cy + ry, cx + rx - ah, cy + ry, iconPaint)
        canvas.drawLine(cx + rx, cy + ry, cx + rx, cy + ry - ah, iconPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            val idx = event.actionIndex
            val cell = GridHitTester.resolveCell(
                event.getX(idx),
                event.getY(idx),
                width,
                height,
                currentRows,
                currentCols
            )
            if (cell >= 0) {
                onCellTap(cell)
            }
            // Intentionally NO invalidate() here: zero visual feedback, zero latency.
            return true
        }
        return action == MotionEvent.ACTION_UP ||
            action == MotionEvent.ACTION_POINTER_UP ||
            action == MotionEvent.ACTION_MOVE ||
            action == MotionEvent.ACTION_CANCEL
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
