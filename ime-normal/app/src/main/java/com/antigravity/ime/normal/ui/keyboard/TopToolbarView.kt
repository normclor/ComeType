package com.antigravity.ime.normal.ui.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import com.antigravity.ime.normal.core.ClipboardItem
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
        fun onCandidateLongClicked(index: Int)
        fun onToggleCandidateExpand()
        fun onDismissZeroQuery()
        fun onCycleProfile()
        fun onSelectProfile(profileId: String)
        fun onOpenClipboard()
        fun onOpenEmojiPicker()
        fun onClipboardPaste(text: String)
        fun onClipboardTogglePin(id: String)
        fun onClipboardToggleExpand()
        fun onEditCursorMove(delta: Int)
        fun onEditCursorEdge(toEnd: Boolean)
        fun onEditAction(actionId: Int)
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

    private var isCandidateExpanded: Boolean = false

    private val candidateScroll = object : HorizontalScrollView(context) {
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var expandTriggered = false

        init {
            isHorizontalScrollBarEnabled = true
            isScrollbarFadingEnabled = true
            scrollBarSize = dp(2)
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    expandTriggered = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!expandTriggered && !isCandidateExpanded) {
                        val dx = abs(ev.x - downX)
                        val dy = ev.y - downY
                        if (dy > touchSlop * 2f && dy > dx * 1.5f) {
                            expandTriggered = true
                            callbacks.onToggleCandidateExpand()
                            val cancelEv = MotionEvent.obtain(ev)
                            cancelEv.action = MotionEvent.ACTION_CANCEL
                            super.dispatchTouchEvent(cancelEv)
                            cancelEv.recycle()
                            return true
                        }
                    }
                }
            }
            return super.dispatchTouchEvent(ev)
        }
    }

    private val candidateStrip = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val expandBtn: TextView
    private val closeCandBtn: TextView
    private val profilePickerContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }
    private val profilePickerScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
    }
    private val profilePickerStrip = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val closeProfilePickerBtn: TextView

    private val clipboardContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }
    private val clipboardScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
    }
    private val clipboardStrip = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val expandClipBtn: TextView
    private val closeClipBtn: TextView

    private val editBarContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
    }
    private val editBarScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        layoutParams = LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
    }
    private val editBarStrip = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val closeEditBarBtn: TextView

    private val btnMode = makeToolBtn("Mozc") { callbacks.onToggleImeMode() }
    private val btnKey1OrLang = makeToolBtn("固定") {
        if (currentMode == ImeMode.GRID) callbacks.onToggleKey1Mode() else callbacks.onToggleJapaneseEnglish()
    }
    private val btnSpaceTag = makeToolBtn("␣+ZWNJ") { callbacks.onCycleWhitespace() }
    private val btnUndo = makeToolBtn("↶") { callbacks.onUndo() }
    private val btnBackspace = makeToolBtn("⌫") { callbacks.onBackspace() }
    private val btnEnter = makeToolBtn("↵") { callbacks.onEnter() }
    private val btnProfile: TextView
    private val btnClipboard = makeToolBtn("📋") { callbacks.onOpenClipboard() }
    private val btnEmoji = makeToolBtn("😊") { callbacks.onOpenEmojiPicker() }
    private val btnEditBar = makeToolBtn("✂") { showEditBar() }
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
    private var lastProfileName: String? = null
    private var currentProfiles: List<Pair<String, String>> = emptyList()
    private var currentActiveProfileName: String = "デフォルト"

    init {
        isSoundEffectsEnabled = false
        isHapticFeedbackEnabled = false

        val heightPx = dp(40)
        layoutParams = ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, heightPx)

        btnProfile = makeProfileBtn()

        actionRow.addView(btnMode, weightLp(0.85f))
        actionRow.addView(btnKey1OrLang, weightLp(0.9f))
        actionRow.addView(btnSpaceTag, weightLp(0.85f))
        actionRow.addView(btnProfile, weightLp(0.85f))
        actionRow.addView(btnClipboard, weightLp(0.62f))
        actionRow.addView(btnEmoji, weightLp(0.62f))
        actionRow.addView(btnEditBar, weightLp(0.58f))
        actionRow.addView(btnUndo, weightLp(0.58f))
        actionRow.addView(btnBackspace, weightLp(0.58f))
        actionRow.addView(btnEnter, weightLp(0.58f))
        actionRow.addView(btnSettings, weightLp(0.58f))
        addView(actionRow, LayoutParams(LayoutParams.MATCH_PARENT, heightPx))

        candidateScroll.addView(candidateStrip, LayoutParams(LayoutParams.WRAP_CONTENT, heightPx))
        expandBtn = makeToolBtn("▼") { callbacks.onToggleCandidateExpand() }
        closeCandBtn = makeToolBtn("✕") { callbacks.onDismissZeroQuery() }.apply {
            visibility = View.GONE
        }
        candidateContainer.addView(candidateScroll)
        candidateContainer.addView(expandBtn, LinearLayout.LayoutParams(dp(40), heightPx))
        candidateContainer.addView(closeCandBtn, LinearLayout.LayoutParams(dp(36), heightPx))
        addView(candidateContainer, LayoutParams(LayoutParams.MATCH_PARENT, heightPx))

        profilePickerScroll.addView(profilePickerStrip, LayoutParams(LayoutParams.WRAP_CONTENT, heightPx))
        closeProfilePickerBtn = makeToolBtn("✕") {
            profilePickerContainer.visibility = View.GONE
            actionRow.visibility = View.VISIBLE
        }
        profilePickerContainer.addView(profilePickerScroll)
        profilePickerContainer.addView(closeProfilePickerBtn, LinearLayout.LayoutParams(dp(44), heightPx))
        addView(profilePickerContainer, LayoutParams(LayoutParams.MATCH_PARENT, heightPx))

        clipboardScroll.addView(clipboardStrip, LayoutParams(LayoutParams.WRAP_CONTENT, heightPx))
        expandClipBtn = makeToolBtn("▼") { callbacks.onClipboardToggleExpand() }
        closeClipBtn = makeToolBtn("✕") { hideClipboardBar() }
        clipboardContainer.addView(clipboardScroll)
        clipboardContainer.addView(expandClipBtn, LinearLayout.LayoutParams(dp(40), heightPx))
        clipboardContainer.addView(closeClipBtn, LinearLayout.LayoutParams(dp(40), heightPx))
        addView(clipboardContainer, LayoutParams(LayoutParams.MATCH_PARENT, heightPx))

        editBarScroll.addView(editBarStrip, LayoutParams(LayoutParams.WRAP_CONTENT, heightPx))
        closeEditBarBtn = makeToolBtn("✕") {
            editBarContainer.visibility = View.GONE
            actionRow.visibility = View.VISIBLE
        }
        editBarContainer.addView(editBarScroll)
        editBarContainer.addView(closeEditBarBtn, LinearLayout.LayoutParams(dp(40), heightPx))
        addView(editBarContainer, LayoutParams(LayoutParams.MATCH_PARENT, heightPx))
    }

    fun updateToolbarState(
        mode: ImeMode,
        key1Mode: Key1Mode,
        isJapanese: Boolean,
        spaceTag: String,
        canUndo: Boolean,
        darkBg: Boolean,
        alphaPercent: Int,
        ultraFast: Boolean = false,
        activeProfileName: String = "デフォルト",
        profiles: List<Pair<String, String>> = emptyList()
    ) {
        currentProfiles = profiles
        currentActiveProfileName = activeProfileName
        if (lastToolbarMode == mode &&
            lastKey1Mode == key1Mode &&
            lastJapanese == isJapanese &&
            lastSpaceTag == spaceTag &&
            lastDarkBg == darkBg &&
            lastAlphaPct == alphaPercent &&
            lastUltraFast == ultraFast &&
            lastProfileName == activeProfileName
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
        lastProfileName = activeProfileName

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
        btnProfile.text = activeProfileName

        val textColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
        listOf(btnMode, btnKey1OrLang, btnSpaceTag, btnProfile, btnClipboard, btnEmoji, btnEditBar, btnBackspace, btnEnter, btnSettings, expandBtn, closeProfilePickerBtn, expandClipBtn, closeClipBtn, closeEditBarBtn).forEach {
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

    fun updateCandidates(
        candidates: List<String>,
        expanded: Boolean,
        darkBg: Boolean,
        selectedIndex: Int = 0,
        isZeroQuery: Boolean = false
    ) {
        if (candidates.isEmpty()) {
            candidateContainer.visibility = View.GONE
            actionRow.visibility = View.VISIBLE
            candidateStrip.removeAllViews()
            return
        }
        isCandidateExpanded = expanded
        actionRow.visibility = View.GONE
        candidateContainer.visibility = View.VISIBLE
        expandBtn.text = if (expanded) "▲" else "▼"
        closeCandBtn.visibility = if (isZeroQuery) View.VISIBLE else View.GONE

        candidateStrip.removeAllViews()
        val textColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
        val dividerColor = if (darkBg) Color.argb(80, 255, 255, 255) else Color.argb(60, 0, 0, 0)
        closeCandBtn.setTextColor(textColor)
        expandBtn.setTextColor(textColor)

        candidates.forEachIndexed { index, word ->
            val tv = TextView(context).apply {
                text = word
                textSize = 14f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                minWidth = dp(44)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(12), 0, dp(12), 0)
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
                isClickable = true
                isLongClickable = true
                if (index == selectedIndex) {
                    setTypeface(null, Typeface.BOLD)
                    setBackgroundColor(if (darkBg) Color.argb(75, 59, 130, 246) else Color.argb(45, 37, 99, 235))
                }
                setOnClickListener {
                    callbacks.onCandidateClicked(index)
                }
                setOnLongClickListener {
                    callbacks.onCandidateLongClicked(index)
                    true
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

    fun highlightCandidate(selectedIndex: Int, darkBg: Boolean) {
        val hlColor = if (darkBg) Color.argb(75, 59, 130, 246) else Color.argb(45, 37, 99, 235)
        var targetView: View? = null
        var candIdx = 0
        for (i in 0 until candidateStrip.childCount) {
            val child = candidateStrip.getChildAt(i)
            if (child is TextView) {
                val selected = (candIdx == selectedIndex)
                child.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                child.setBackgroundColor(if (selected) hlColor else Color.TRANSPARENT)
                if (selected) targetView = child
                candIdx++
            }
        }
        targetView?.let { v ->
            val scrollX = (v.left - dp(24)).coerceAtLeast(0)
            candidateScroll.smoothScrollTo(scrollX, 0)
        }
    }

    fun showClipboardBar(items: List<ClipboardItem>, expanded: Boolean, darkBg: Boolean) {
        actionRow.visibility = View.GONE
        candidateContainer.visibility = View.GONE
        profilePickerContainer.visibility = View.GONE
        clipboardContainer.visibility = View.VISIBLE
        expandClipBtn.text = if (expanded) "▲" else "▼"
        clipboardStrip.removeAllViews()

        val textColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
        val dividerColor = if (darkBg) Color.argb(80, 255, 255, 255) else Color.argb(60, 0, 0, 0)
        expandClipBtn.setTextColor(textColor)
        closeClipBtn.setTextColor(textColor)

        if (items.isEmpty()) {
            val emptyTv = TextView(context).apply {
                text = "コピー履歴はありません"
                textSize = 12f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
            }
            clipboardStrip.addView(emptyTv, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            return
        }

        for (item in items) {
            val singleLine = item.text.replace('\n', ' ').replace('\r', ' ')
            val label = if (item.pinned) "📌 $singleLine" else singleLine
            val tv = TextView(context).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                maxLines = 1
                maxWidth = dp(180)
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(10), 0, dp(10), 0)
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
                isClickable = true
                isLongClickable = true
                if (item.pinned) setTypeface(null, Typeface.BOLD)
                setOnClickListener {
                    callbacks.onClipboardPaste(item.text)
                }
                setOnLongClickListener {
                    callbacks.onClipboardTogglePin(item.id)
                    true
                }
            }
            clipboardStrip.addView(tv, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            val div = View(context).apply { setBackgroundColor(dividerColor) }
            clipboardStrip.addView(div, LinearLayout.LayoutParams(1, dp(20)))
        }
        clipboardScroll.scrollTo(0, 0)
    }

    fun hideClipboardBar() {
        clipboardContainer.visibility = View.GONE
        if (candidateContainer.visibility != View.VISIBLE &&
            profilePickerContainer.visibility != View.VISIBLE &&
            editBarContainer.visibility != View.VISIBLE
        ) {
            actionRow.visibility = View.VISIBLE
        }
    }

    private fun showEditBar() {
        editBarStrip.removeAllViews()
        val textColor = if (isDarkText) Color.rgb(20, 20, 24) else Color.WHITE
        val dividerColor = if (isDarkText) Color.argb(60, 0, 0, 0) else Color.argb(80, 255, 255, 255)
        closeEditBarBtn.setTextColor(textColor)

        val actions: List<Pair<String, () -> Unit>> = listOf(
            "◀" to { callbacks.onEditCursorMove(-1) },
            "▶" to { callbacks.onEditCursorMove(1) },
            "先頭" to { callbacks.onEditCursorEdge(false) },
            "末尾" to { callbacks.onEditCursorEdge(true) },
            "全選択" to { callbacks.onEditAction(android.R.id.selectAll) },
            "コピー" to { callbacks.onEditAction(android.R.id.copy) },
            "切取" to { callbacks.onEditAction(android.R.id.cut) },
            "貼付" to { callbacks.onEditAction(android.R.id.paste) }
        )
        for ((label, run) in actions) {
            val tv = TextView(context).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                minWidth = dp(48)
                setPadding(dp(12), 0, dp(12), 0)
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
                isClickable = true
                setOnClickListener { run() }
            }
            editBarStrip.addView(tv, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            val div = View(context).apply { setBackgroundColor(dividerColor) }
            editBarStrip.addView(div, LinearLayout.LayoutParams(1, dp(20)))
        }
        editBarScroll.scrollTo(0, 0)
        actionRow.visibility = View.GONE
        candidateContainer.visibility = View.GONE
        profilePickerContainer.visibility = View.GONE
        clipboardContainer.visibility = View.GONE
        editBarContainer.visibility = View.VISIBLE
    }

    private fun makeProfileBtn(): TextView {
        var longPressed = false
        val longPressRunnable = Runnable {
            longPressed = true
            showProfilePicker()
        }
        return TextView(context).apply {
            text = "デフォルト"
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(2), 0, dp(2), 0)
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        longPressed = false
                        postDelayed(longPressRunnable, 380L)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        removeCallbacks(longPressRunnable)
                        if (!longPressed) {
                            callbacks.onCycleProfile()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        removeCallbacks(longPressRunnable)
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun showProfilePicker() {
        val list = currentProfiles
        if (list.isEmpty()) {
            callbacks.onCycleProfile()
            return
        }
        profilePickerStrip.removeAllViews()
        val textColor = if (isDarkText) Color.rgb(20, 20, 24) else Color.WHITE
        val dividerColor = if (isDarkText) Color.argb(60, 0, 0, 0) else Color.argb(80, 255, 255, 255)
        for ((id, name) in list) {
            val isActive = (name == currentActiveProfileName)
            val tv = TextView(context).apply {
                text = if (isActive) "[$name]" else name
                textSize = 13f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(12), 0, dp(12), 0)
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
                isClickable = true
                if (isActive) setTypeface(null, Typeface.BOLD)
                setOnClickListener {
                    profilePickerContainer.visibility = View.GONE
                    actionRow.visibility = View.VISIBLE
                    callbacks.onSelectProfile(id)
                }
            }
            profilePickerStrip.addView(tv, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
            val div = View(context).apply { setBackgroundColor(dividerColor) }
            profilePickerStrip.addView(div, LinearLayout.LayoutParams(1, dp(20)))
        }
        actionRow.visibility = View.GONE
        candidateContainer.visibility = View.GONE
        profilePickerContainer.visibility = View.VISIBLE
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
