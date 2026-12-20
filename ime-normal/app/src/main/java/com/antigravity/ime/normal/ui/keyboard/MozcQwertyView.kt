package com.antigravity.ime.normal.ui.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.Trace
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * Single Canvas-rendered 4-row QWERTY / ?123 keyboard View (zero child Views).
 * - Replaces ~40 TextViews + 5 LinearLayouts with direct Canvas.drawRect + Canvas.drawText.
 * - Zero ripple, zero popup, zero sound, zero haptics.
 * - Triggers immediately on ACTION_DOWN / ACTION_POINTER_DOWN.
 * - Only Backspace supports long-press repeat deletion.
 */
class MozcQwertyView(
    context: Context,
    private val callbacks: Callbacks
) : View(context) {

    interface Callbacks {
        fun onCharKey(ch: Char)
        fun onDirectSymbol(symbol: String)
        fun onBackspace()
        fun onSpace()
        fun onEnter()
        fun onMoveCursor(delta: Int)
        fun onDeleteWord()
    }

    private data class DrawnKey(
        val def: QwertyHitTester.KeyDef,
        val rect: RectF
    )

    private var isSymbolLayer = false
    private var symbolPage = 0
    private var isShifted = false
    private var isCapsLocked = false
    private var showNumberRow = false
    private var lastShiftDownMs = 0L

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var spacePointerId = -1
    private var spaceDownX = 0f
    private var spaceLastStepX = 0f
    private var spaceMoved = false
    private var bsPointerId = -1
    private var bsDownX = 0f
    private var bsSwipedLeft = false
    private var pressedKeyRect: RectF? = null
    private var longPressRunnable: Runnable? = null
    private var longPressPointerId = -1
    private var isJapanese = true
    private var darkBg = true
    private var keyAlphaPercent = 78
    private var targetHeightPx = dp(250)
    private var ultraFastRender = false
    private var bakedBitmap: Bitmap? = null

    private var rows: List<List<QwertyHitTester.KeyDef>> = emptyList()
    private val drawnKeys = ArrayList<DrawnKey>(40)
    private val gapPx = dp(2).toFloat()

    private val bgPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val keyPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val fnPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val accentPaint = Paint(0).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(17).toFloat()
    }
    private val fnTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(13).toFloat()
    }
    private val accentTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = dp(17).toFloat()
        color = Color.WHITE
    }
    private val pressPaint = Paint(0).apply { style = Paint.Style.FILL }

    private val handler = Handler(Looper.getMainLooper())
    private var repeatingBackspace = false
    private val backspaceRepeater = object : Runnable {
        override fun run() {
            if (!repeatingBackspace) return
            callbacks.onBackspace()
            handler.postDelayed(this, 55L)
        }
    }

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false
        defaultFocusHighlightEnabled = false
        rebuildModel()
        updatePaints()
    }

    fun configure(
        japanese: Boolean,
        symbolLayer: Boolean,
        darkBackground: Boolean,
        alphaPercent: Int,
        heightDp: Int,
        ultraFast: Boolean = false,
        numberRow: Boolean = false
    ) {
        val clampedAlpha = if (ultraFast) 100 else alphaPercent.coerceIn(0, 100)
        val layerChanged = (isSymbolLayer != symbolLayer) || (isJapanese != japanese) || (showNumberRow != numberRow)
        val appearanceChanged = (darkBg != darkBackground) || (keyAlphaPercent != clampedAlpha) || (ultraFastRender != ultraFast)
        val newH = dp(heightDp)
        val heightChanged = (targetHeightPx != newH)

        if (!layerChanged && !appearanceChanged && !heightChanged) {
            return
        }

        isJapanese = japanese
        isSymbolLayer = symbolLayer
        showNumberRow = numberRow
        darkBg = darkBackground
        keyAlphaPercent = clampedAlpha
        ultraFastRender = ultraFast
        targetHeightPx = newH

        if (layerChanged) {
            rebuildModel()
            layoutKeys(width, height)
        }
        if (appearanceChanged) {
            updatePaints()
        }
        if (heightChanged) {
            requestLayout()
        }
        if (ultraFastRender) {
            rebuildBakedBitmap(width, height)
        } else {
            releaseCachedBitmap()
        }
        invalidate()
    }

    fun releaseCachedBitmap() {
        bakedBitmap?.recycle()
        bakedBitmap = null
    }

    fun setShiftState(shifted: Boolean) {
        if (isJapanese || isCapsLocked || isShifted == shifted) return
        isShifted = shifted
        refreshLayer()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, targetHeightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys(w, h)
        if (ultraFastRender) {
            rebuildBakedBitmap(w, h)
        }
    }

    override fun onDetachedFromWindow() {
        stopBackspaceRepeat()
        cancelKeyLongPress()
        releaseCachedBitmap()
        super.onDetachedFromWindow()
    }

    private fun stopBackspaceRepeat() {
        repeatingBackspace = false
        handler.removeCallbacks(backspaceRepeater)
    }

    private fun updatePaints() {
        val alpha = if (ultraFastRender) 255 else (keyAlphaPercent * 255) / 100
        if (darkBg) {
            bgPaint.color = Color.rgb(18, 18, 22)
            keyPaint.color = Color.argb(alpha, 46, 46, 56)
            fnPaint.color = Color.argb(alpha, 30, 32, 40)
            accentPaint.color = Color.argb(if (ultraFastRender) 255 else alpha.coerceAtLeast(130), 0, 130, 175)
            pressPaint.color = Color.argb(75, 255, 255, 255)
            textPaint.color = Color.WHITE
            fnTextPaint.color = Color.WHITE
        } else {
            bgPaint.color = Color.rgb(242, 242, 246)
            keyPaint.color = Color.argb(alpha, 232, 234, 240)
            fnPaint.color = Color.argb(alpha, 206, 210, 220)
            accentPaint.color = Color.argb(if (ultraFastRender) 255 else alpha.coerceAtLeast(130), 25, 118, 210)
            pressPaint.color = Color.argb(40, 0, 0, 0)
            val darkText = Color.rgb(20, 20, 26)
            textPaint.color = darkText
            fnTextPaint.color = darkText
        }
    }

    private fun rebuildModel() {
        rows = QwertyHitTester.buildRows(isJapanese, isSymbolLayer, isShifted, symbolPage, isCapsLocked, showNumberRow)
    }

    private fun layoutKeys(w: Int, h: Int) {
        drawnKeys.clear()
        if (w <= 0 || h <= 0 || rows.isEmpty()) return
        val rowH = h.toFloat() / rows.size
        for (r in rows.indices) {
            val row = rows[r]
            var totalWeight = 0f
            for (k in row) totalWeight += k.weight
            if (totalWeight <= 0f) continue

            val top = r * rowH + gapPx
            val bottom = (r + 1) * rowH - gapPx
            var curX = 0f
            for (k in row) {
                val cellW = (k.weight / totalWeight) * w.toFloat()
                drawnKeys.add(
                    DrawnKey(
                        def = k,
                        rect = RectF(curX + gapPx, top, curX + cellW - gapPx, bottom)
                    )
                )
                curX += cellW
            }
        }
    }

    private fun rebuildBakedBitmap(w: Int, h: Int) {
        releaseCachedBitmap()
        if (w <= 0 || h <= 0) return
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        drawAllKeys(c)
        bakedBitmap = bmp
    }

    private fun drawAllKeys(canvas: Canvas) {
        val mainBaselineOffset = -(textPaint.descent() + textPaint.ascent()) * 0.5f
        val fnBaselineOffset = -(fnTextPaint.descent() + fnTextPaint.ascent()) * 0.5f

        for (i in 0 until drawnKeys.size) {
            val item = drawnKeys[i]
            val def = item.def
            val rect = item.rect
            val bg = when {
                def.isAccent -> accentPaint
                def.isFunction -> fnPaint
                else -> keyPaint
            }
            canvas.drawRect(rect, bg)

            val useSmall = def.label.length > 2
            val tp = when {
                def.isAccent -> accentTextPaint
                useSmall -> fnTextPaint
                else -> textPaint
            }
            val offset = if (useSmall) fnBaselineOffset else mainBaselineOffset
            canvas.drawText(def.label, rect.centerX(), rect.centerY() + offset, tp)
        }
    }

    override fun onDraw(canvas: Canvas) {
        Trace.beginSection("MozcQwertyView.onDraw")
        try {
            val bmp = bakedBitmap
            if (ultraFastRender && bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, 0f, 0f, null)
            } else {
                drawAllKeys(canvas)
            }
            if (!ultraFastRender) {
                pressedKeyRect?.let { canvas.drawRect(it, pressPaint) }
            }
        } finally {
            Trace.endSection()
        }
    }

    private fun cancelKeyLongPress() {
        longPressRunnable?.let { handler.removeCallbacks(it) }
        longPressRunnable = null
        longPressPointerId = -1
    }

    private fun findDrawnRect(x: Float, y: Float): RectF? {
        for (i in 0 until drawnKeys.size) {
            if (drawnKeys[i].rect.contains(x, y)) return drawnKeys[i].rect
        }
        return null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            val idx = event.actionIndex
            val pointerId = event.getPointerId(idx)
            val x = event.getX(idx)
            val y = event.getY(idx)
            val key = QwertyHitTester.resolveKey(x, y, width, height, rows)
                ?: return true
            pressedKeyRect = findDrawnRect(x, y)
            if (!ultraFastRender && pressedKeyRect != null) invalidate()
            if (key.action == QwertyHitTester.KeyAction.SPACE) {
                spacePointerId = pointerId
                spaceDownX = x
                spaceLastStepX = x
                spaceMoved = false
                return true
            }
            if (key.action == QwertyHitTester.KeyAction.BACKSPACE) {
                bsPointerId = pointerId
                bsDownX = x
                bsSwipedLeft = false
            }
            dispatchKey(key)
            val lpSym = QwertyHitTester.longPressChar(key, showNumberRow)
            if (lpSym != null) {
                cancelKeyLongPress()
                longPressPointerId = pointerId
                val r = Runnable {
                    longPressRunnable = null
                    longPressPointerId = -1
                    callbacks.onBackspace()
                    callbacks.onDirectSymbol(lpSym)
                }
                longPressRunnable = r
                handler.postDelayed(r, 320L)
            }
            return true
        }
        if (action == MotionEvent.ACTION_MOVE) {
            if (spacePointerId != -1) {
                val pIdx = event.findPointerIndex(spacePointerId)
                if (pIdx >= 0) {
                    val x = event.getX(pIdx)
                    if (!spaceMoved && abs(x - spaceDownX) > touchSlop) {
                        spaceMoved = true
                        spaceLastStepX = x
                    }
                    if (spaceMoved) {
                        val stepPx = dp(14).toFloat()
                        val diff = x - spaceLastStepX
                        val steps = (diff / stepPx).toInt()
                        if (steps != 0) {
                            callbacks.onMoveCursor(steps)
                            spaceLastStepX += steps * stepPx
                        }
                    }
                }
            }
            if (bsPointerId != -1 && !bsSwipedLeft) {
                val pIdx = event.findPointerIndex(bsPointerId)
                if (pIdx >= 0) {
                    val x = event.getX(pIdx)
                    if (bsDownX - x > dp(36)) {
                        bsSwipedLeft = true
                        stopBackspaceRepeat()
                        callbacks.onDeleteWord()
                    }
                }
            }
            return true
        }
        if (action == MotionEvent.ACTION_UP ||
            action == MotionEvent.ACTION_POINTER_UP ||
            action == MotionEvent.ACTION_CANCEL
        ) {
            val pointerId = event.getPointerId(event.actionIndex)
            if (pointerId == longPressPointerId || action == MotionEvent.ACTION_CANCEL) {
                cancelKeyLongPress()
            }
            if (pressedKeyRect != null) {
                pressedKeyRect = null
                if (!ultraFastRender) invalidate()
            }
            if (pointerId == spacePointerId || action == MotionEvent.ACTION_CANCEL) {
                if (action != MotionEvent.ACTION_CANCEL && !spaceMoved) {
                    callbacks.onSpace()
                }
                spacePointerId = -1
                spaceMoved = false
            }
            if (pointerId == bsPointerId || action == MotionEvent.ACTION_CANCEL) {
                stopBackspaceRepeat()
                bsPointerId = -1
                bsSwipedLeft = false
            }
            return true
        }
        return false
    }

    private fun refreshLayer() {
        rebuildModel()
        layoutKeys(width, height)
        if (ultraFastRender) rebuildBakedBitmap(width, height)
        invalidate()
    }

    private fun dispatchKey(key: QwertyHitTester.KeyDef) {
        when (key.action) {
            QwertyHitTester.KeyAction.CHAR -> {
                callbacks.onCharKey(key.charCode)
                if (isShifted && !isCapsLocked && !isJapanese) {
                    isShifted = false
                    refreshLayer()
                }
            }
            QwertyHitTester.KeyAction.SYMBOL -> callbacks.onDirectSymbol(key.label)
            QwertyHitTester.KeyAction.SHIFT -> {
                val now = SystemClock.uptimeMillis()
                if (!isJapanese) {
                    when {
                        isCapsLocked -> {
                            isCapsLocked = false
                            isShifted = false
                        }
                        isShifted && (now - lastShiftDownMs) <= 350L -> {
                            isCapsLocked = true
                            isShifted = true
                        }
                        else -> {
                            isShifted = !isShifted
                        }
                    }
                    lastShiftDownMs = now
                } else {
                    isShifted = !isShifted
                }
                refreshLayer()
            }
            QwertyHitTester.KeyAction.TO_SYMBOL_LAYER -> {
                isSymbolLayer = true
                symbolPage = 0
                refreshLayer()
            }
            QwertyHitTester.KeyAction.TO_SYMBOL_PAGE2 -> {
                isSymbolLayer = true
                symbolPage = 1
                refreshLayer()
            }
            QwertyHitTester.KeyAction.TO_SYMBOL_PAGE1 -> {
                isSymbolLayer = true
                symbolPage = 0
                refreshLayer()
            }
            QwertyHitTester.KeyAction.TO_ALPHA_LAYER -> {
                isSymbolLayer = false
                symbolPage = 0
                refreshLayer()
            }
            QwertyHitTester.KeyAction.BACKSPACE -> {
                callbacks.onBackspace()
                repeatingBackspace = true
                handler.removeCallbacks(backspaceRepeater)
                handler.postDelayed(backspaceRepeater, 350L)
            }
            QwertyHitTester.KeyAction.SPACE -> callbacks.onSpace()
            QwertyHitTester.KeyAction.ENTER -> callbacks.onEnter()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
