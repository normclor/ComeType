package com.antigravity.ime.normal.ui.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.antigravity.ime.normal.core.ImeMode
import com.antigravity.ime.normal.core.Key1Mode

/**
 * 40dp top toolbar:
 * - Mode A (no composing): control buttons for Grid or Mozc mode.
 * - Mode B (composing active in Mozc): horizontal scrolling candidate bar + expand toggle.
 * Zero ripple/animation, immediate ACTION_DOWN triggers.
 */
class TopToolbarView(
    context: Context,
    private val callbacks: Callbacks
) : FrameLayout(context) {

    interface Callbacks {
        fun onToggleImeMode()
        fun onToggleKey1Mode()
        fun onToggleJapaneseEnglish()
        fun onCycleWhitespace()
        fun onUndo()
        fun onBackspace()
        fun onEnter()
        fun onOpenSettings()
        fun onCandidateClicked(index: Int)
        fun onToggleCandidateExpand()
    }

    private val actionRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val candidateContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }

    private val candidateScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
    }

    private val candidateStrip = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val expandBtn: TextView

    private val btnMode = makeToolBtn("Mozc") { callbacks.onToggleImeMode() }
    private val btnKey1OrLang = makeToolBtn("固定") {
        if (currentMode == ImeMode.GRID) callbacks.onToggleKey1Mode() else callbacks.onToggleJapaneseEnglish()
    }
    private val btnSpaceTag = makeToolBtn("␣+ZWNJ") { callbacks.onCycleWhitespace() }
    private val btnUndo = makeToolBtn("↶") { callbacks.onUndo() }
    private val btnBackspace = makeToolBtn("⌫") { callbacks.onBackspace() }
    private val btnEnter = makeToolBtn("↵") { callbacks.onEnter() }
    private val btnSettings = makeToolBtn("⚙") { callbacks.onOpenSettings() }

    private var currentMode: ImeMode = ImeMode.GRID
    private var isDarkText: Boolean = false
    private var keyAlpha: Int = 200
    private var lastUndoEnabled: Boolean? = null
    private var lastKey1Mode: Key1Mode? = null
    private var lastJapanese: Boolean? = null
    private var lastSpaceTag: String? = null
    private var lastDarkBg: Boolean? = null
    private var lastAlphaPct: Int = -1
    private var lastToolbarMode: ImeMode? = null
    private var lastUltraFast: Boolean? = null

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false

        val heightPx = dp(40)
        layoutParams = ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, heightPx)

        actionRow.addView(btnMode, weightLp(1.1f))
        actionRow.addView(btnKey1OrLang, weightLp(1.2f))
        actionRow.addView(btnSpaceTag, weightLp(1.2f))
        actionRow.addView(btnUndo, weightLp(0.8f))
        actionRow.addView(btnBackspace, weightLp(0.8f))
        actionRow.addView(btnEnter, weightLp(0.8f))
        actionRow.addView(btnSettings, weightLp(0.8f))
        addView(actionRow, LayoutParams(LayoutParams.MATCH_PARENT, heightPx))

        candidateScroll.addView(candidateStrip, LayoutParams(LayoutParams.WRAP_CONTENT, heightPx))
        expandBtn = makeToolBtn("▼") { callbacks.onToggleCandidateExpand() }
        candidateContainer.addView(candidateScroll)
        candidateContainer.addView(expandBtn, LinearLayout.LayoutParams(dp(44), heightPx))
        addView(candidateContainer, LayoutParams(LayoutParams.MATCH_PARENT, heightPx))
    }

    fun updateToolbarState(
        mode: ImeMode,
        key1Mode: Key1Mode,
        isJapanese: Boolean,
        spaceTag: String,
        canUndo: Boolean,
        darkBg: Boolean,
        alphaPercent: Int,
        ultraFast: Boolean = false
    ) {
        if (lastToolbarMode == mode &&
            lastKey1Mode == key1Mode &&
            lastJapanese == isJapanese &&
            lastSpaceTag == spaceTag &&
            lastDarkBg == darkBg &&
            lastAlphaPct == alphaPercent &&
            lastUltraFast == ultraFast
        ) {
            setUndoEnabled(canUndo)
            return
        }
        lastToolbarMode = mode
        lastKey1Mode = key1Mode
        lastJapanese = isJapanese
        lastSpaceTag = spaceTag
        lastDarkBg = darkBg
        lastAlphaPct = alphaPercent
        lastUltraFast = ultraFast

        currentMode = mode
        isDarkText = !darkBg
        keyAlpha = if (ultraFast) 255 else (alphaPercent * 255) / 100

        val barBg = if (darkBg) Color.argb(if (ultraFast) 255 else (keyAlpha * 0.85f).toInt(), 20, 20, 26)
        else Color.argb(if (ultraFast) 255 else (keyAlpha * 0.85f).toInt(), 230, 230, 236)
        background = ColorDrawable(barBg)

        if (mode == ImeMode.GRID) {
            btnMode.text = "Mozc"
            btnKey1OrLang.text = if (key1Mode == Key1Mode.FIXED) "1:固定" else "1:選択乱"
            btnBackspace.visibility = View.VISIBLE
            btnEnter.visibility = View.VISIBLE
        } else {
            btnMode.text = "Grid"
            btnKey1OrLang.text = if (isJapanese) "あ/A" else "A/あ"
            btnBackspace.visibility = View.GONE
            btnEnter.visibility = View.GONE
        }
        btnSpaceTag.text = spaceTag

        val textColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
        listOf(btnMode, btnKey1OrLang, btnSpaceTag, btnBackspace, btnEnter, btnSettings, expandBtn).forEach {
            it.setTextColor(textColor)
        }
        lastUndoEnabled = null
        setUndoEnabled(canUndo)
    }

    fun setUndoEnabled(enabled: Boolean) {
        if (lastUndoEnabled == enabled) return
        lastUndoEnabled = enabled
        val activeColor = if (isDarkText) Color.rgb(20, 20, 24) else Color.WHITE
        val mutedColor = if (isDarkText) Color.rgb(140, 140, 150) else Color.rgb(110, 110, 120)
        btnUndo.setTextColor(if (enabled) activeColor else mutedColor)
    }

    fun updateCandidates(candidates: List<String>, expanded: Boolean, darkBg: Boolean) {
        if (candidates.isEmpty()) {
            candidateContainer.visibility = View.GONE
            actionRow.visibility = View.VISIBLE
            candidateStrip.removeAllViews()
            return
        }
        actionRow.visibility = View.GONE
        candidateContainer.visibility = View.VISIBLE
        expandBtn.text = if (expanded) "▲" else "▼"

        candidateStrip.removeAllViews()
        val textColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
        val dividerColor = if (darkBg) Color.argb(80, 255, 255, 255) else Color.argb(60, 0, 0, 0)

        candidates.forEachIndexed { index, word ->
            val tv = TextView(context).apply {
                text = word
                textSize = 14f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(12), 0, dp(12), 0)
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
                if (index == 0) setTypeface(null, Typeface.BOLD)
                setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        callbacks.onCandidateClicked(index)
                        true
                    } else {
                        event.actionMasked == MotionEvent.ACTION_UP
                    }
                }
            }
            candidateStrip.addView(tv, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))

            val div = View(context).apply {
                setBackgroundColor(dividerColor)
            }
            candidateStrip.addView(div, LinearLayout.LayoutParams(1, dp(20)))
        }
        candidateScroll.scrollTo(0, 0)
    }

    private fun makeToolBtn(initialText: String, onTap: () -> Unit): TextView {
        return TextView(context).apply {
            text = initialText
            textSize = 12f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onTap()
                    true
                } else {
                    event.actionMasked == MotionEvent.ACTION_UP
                }
            }
        }
    }

    private fun weightLp(weight: Float): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, weight)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
