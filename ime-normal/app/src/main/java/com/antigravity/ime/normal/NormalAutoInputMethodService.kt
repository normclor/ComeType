package com.antigravity.ime.normal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.antigravity.ime.normal.core.AutoInputMode
import com.antigravity.ime.normal.core.AutoInputResolver
import com.antigravity.ime.normal.core.AutoSendAppFilter
import com.antigravity.ime.normal.core.BackgroundType
import com.antigravity.ime.normal.core.EnterActionHandler
import com.antigravity.ime.normal.core.EnterDecision
import com.antigravity.ime.normal.core.FieldOverride
import com.antigravity.ime.normal.core.ImfSendDispatcher
import com.antigravity.ime.normal.core.InputFieldClassifier
import com.antigravity.ime.normal.core.NormalPrefs
import com.antigravity.ime.normal.core.NormalPrefsSnapshot
import com.antigravity.ime.normal.core.UndoTracker
import com.antigravity.ime.normal.data.ImeDataRepository
import com.antigravity.ime.normal.ui.keyboard.BackgroundMediaLayer
import com.antigravity.ime.normal.ui.keyboard.NormalGridView
import com.antigravity.ime.normal.ui.settings.NormalSettingsActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Normal Edition Auto-Input Keyboard:
 * Automatically commits a configured fixed message or random message on open (onStartInputView).
 * Tapping any grid cell re-triggers auto-input; compact toolbar provides Undo / Backspace / Enter / Settings.
 */
class NormalAutoInputMethodService : InputMethodService() {

    private lateinit var prefs: NormalPrefs
    @Volatile
    private var repositoryInitialized = false
    private val repository: ImeDataRepository by lazy {
        repositoryInitialized = true
        ImeDataRepository.getInstance(this)
    }
    private val undoTracker = UndoTracker()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var snap: NormalPrefsSnapshot? = null
    private var lastConfigModified: Long = -1L
    private var lastDbSyncModified: Long = -1L
    private var lastNavBarBottomPx: Int = 0
    private var lastAutoChosen: String? = null
    private var currentImeOptions: Int = 0
    private var currentHostPackage: String = ""
    private var lastRecordedPkg: String = ""
    private var activeFieldOverride: FieldOverride = FieldOverride.NONE
    private var isInputViewVisible: Boolean = false
    @Volatile
    private var committedInCurrentInput: Boolean = false
    private var pendingAutoSend: Runnable? = null
    private var lastUndoEnabled: Boolean? = null

    private var rootContainer: FrameLayout? = null
    private var bgLayer: BackgroundMediaLayer? = null
    private var toolbarRow: LinearLayout? = null
    private var undoBtn: TextView? = null
    private var gridView: NormalGridView? = null
    private var bottomSpacerView: View? = null

    private val syncReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                NormalPrefs.ACTION_CONFIG_CHANGED -> reloadPrefsAndApply()
                ImeDataRepository.ACTION_POOL_CHANGED -> if (repositoryInitialized) repository.refreshTextPoolAsync()
            }
        }
    }

    override fun onCreate() {
        Trace.beginSection("NormalAutoIME.onCreate")
        try {
            setTheme(R.style.NoAnimInputMethodTheme)
            super.onCreate()
            prefs = NormalPrefs(this)
            snap = prefs.snapshot()
            lastConfigModified = prefs.configLastModified()

            val filter = IntentFilter().apply {
                addAction(NormalPrefs.ACTION_CONFIG_CHANGED)
                addAction(ImeDataRepository.ACTION_POOL_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(syncReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(syncReceiver, filter)
            }
            disableWindowAnimations()
        } finally {
            Trace.endSection()
        }
    }

    override fun onDestroy() {
        cancelPendingAutoSend()
        serviceScope.cancel()
        try {
            unregisterReceiver(syncReceiver)
        } catch (_: Exception) {
        }
        bgLayer?.releaseAll()
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!isInputViewVisible && level >= TRIM_MEMORY_BACKGROUND) {
            bgLayer?.onTrimMemory()
            gridView?.releaseCachedBitmap()
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onEvaluateInputViewShown(): Boolean {
        val s = snap ?: prefs.snapshot()
        if (s.autoReduceKeyboardRender) return false
        return super.onEvaluateInputViewShown()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        committedInCurrentInput = false
        currentImeOptions = attribute?.imeOptions ?: 0
        recordHostPackage(attribute?.packageName)
        activeFieldOverride = InputFieldClassifier.classify(attribute?.inputType ?: 0)
        if (!restarting && attribute != null && attribute.inputType != 0) {
            triggerAutoCommit(isRestarting = false)
        }
        mainHandler.post {
            val cfgMod = prefs.configLastModified()
            if (cfgMod != lastConfigModified || snap == null) {
                lastConfigModified = cfgMod
                reloadPrefsAndApply()
            }
            if (repositoryInitialized) {
                val dbMod = repository.syncStampLastModified()
                if (dbMod != lastDbSyncModified) {
                    lastDbSyncModified = dbMod
                    repository.refreshTextPoolAsync()
                }
            }
        }
    }

    override fun onCreateInputView(): View {
        val s = snap ?: prefs.snapshot()
        if (s.autoReduceKeyboardRender) {
            rootContainer = null
            bgLayer = null
            toolbarRow = null
            undoBtn = null
            gridView = null
            bottomSpacerView = null
            return View(this).apply {
                layoutParams = ViewGroup.LayoutParams(0, 0)
                visibility = View.GONE
            }
        }
        val root = FrameLayout(this).apply {
            layoutTransition = null
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }
        val bg = BackgroundMediaLayer(this)
        root.addView(bg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutTransition = null
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }
        val undo = makeBarBtn("↶ Undo") { performUndo() }
        val bs = makeBarBtn("⌫") { currentInputConnection?.deleteSurroundingText(1, 0) }
        val ent = makeBarBtn("↵") { handleEnter() }
        val send = makeBarBtn("➤ 送信") { ImfSendDispatcher.dispatchSend(currentInputConnection, currentImeOptions) }
        val cfg = makeBarBtn("⚙") {
            val intent = Intent(this, NormalSettingsActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
        bar.addView(undo, LinearLayout.LayoutParams(0, dp(40), 1f))
        bar.addView(bs, LinearLayout.LayoutParams(0, dp(40), 0.9f))
        bar.addView(ent, LinearLayout.LayoutParams(0, dp(40), 0.9f))
        bar.addView(send, LinearLayout.LayoutParams(0, dp(40), 1.1f))
        bar.addView(cfg, LinearLayout.LayoutParams(0, dp(40), 0.8f))

        val grid = NormalGridView(this) {
            triggerAutoCommit(isRestarting = false)
        }
        val spacer = View(this).apply {
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }

        column.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
        column.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(spacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
        column.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val h = bottom - top
            if (h > 0 && bg.layoutParams.height != h) {
                bg.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h)
            }
        }
        root.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        root.setOnApplyWindowInsetsListener { _, insets ->
            val navBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            lastNavBarBottomPx = navBottom
            updateBottomSpacerHeight()
            insets
        }

        rootContainer = root
        bgLayer = bg
        toolbarRow = bar
        undoBtn = undo
        gridView = grid
        bottomSpacerView = spacer

        disableWindowAnimations()
        applyUi()
        root.requestApplyInsets()
        return root
    }

    override fun onWindowShown() {
        super.onWindowShown()
        disableWindowAnimations()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        Trace.beginSection("NormalAutoIME.onStartInputView")
        try {
            super.onStartInputView(info, restarting)
            recordHostPackage(info?.packageName)
            val s = snap ?: prefs.snapshot()
            if (s.autoReduceKeyboardRender) {
                isInputViewVisible = false
                if (!committedInCurrentInput) {
                    triggerAutoCommit(isRestarting = restarting)
                }
                return
            }
            isInputViewVisible = true
            disableWindowAnimations()
            undoTracker.clear()
            lastUndoEnabled = null
            currentImeOptions = info?.imeOptions ?: 0
            activeFieldOverride = InputFieldClassifier.classify(info?.inputType ?: 0)

            if (!committedInCurrentInput) {
                triggerAutoCommit(isRestarting = restarting)
            }

            mainHandler.post {
                if (repositoryInitialized) {
                    val dbMod = repository.syncStampLastModified()
                    if (dbMod != lastDbSyncModified) {
                        lastDbSyncModified = dbMod
                        repository.refreshTextPoolAsync()
                    }
                }
                val cfgMod = prefs.configLastModified()
                if (cfgMod != lastConfigModified || snap == null) {
                    lastConfigModified = cfgMod
                    reloadPrefsAndApply()
                } else {
                    updateUndoColor()
                }
                bgLayer?.onKeyboardShown()
                if (lastNavBarBottomPx == 0) {
                    rootContainer?.requestApplyInsets()
                }
            }
        } finally {
            Trace.endSection()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelPendingAutoSend()
        isInputViewVisible = false
        bgLayer?.onKeyboardHidden()
        super.onFinishInputView(finishingInput)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyUi()
        rootContainer?.requestApplyInsets()
    }

    private fun triggerAutoCommit(isRestarting: Boolean) {
        if (isRestarting || activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE) return
        val s = snap ?: prefs.snapshot()

        val needsPool = s.autoInputMode == AutoInputMode.SELECTED_RANDOM ||
            s.autoInputMode == AutoInputMode.ALL_RANDOM ||
            (s.autoInputMode == AutoInputMode.FIXED && s.autoFixedText.isEmpty())

        if (!needsPool) {
            val text = AutoInputResolver.resolve(
                isRestarting = false,
                fieldOverride = activeFieldOverride,
                mode = s.autoInputMode,
                autoFixedText = s.autoFixedText,
                poolFixedText = null,
                poolSelectedRandom = emptyList(),
                poolAllRandom = emptyList(),
                customRandomLines = s.autoCustomRandomLines,
                avoidConsecutive = s.avoidConsecutiveDuplicate,
                lastChosen = lastAutoChosen
            ) ?: return
            committedInCurrentInput = true
            lastAutoChosen = text
            commitAndTrack(text)
            scheduleAutoSendIfEnabled()
            return
        }

        val pool = repository.getPoolSnapshot()
        if (pool.allItems.isEmpty()) {
            // Cold-start pool load may still be in flight; refresh and commit once loaded.
            serviceScope.launch {
                repository.refreshTextPoolCache()
                val loadedPool = repository.getPoolSnapshot()
                val resolved = AutoInputResolver.resolve(
                    isRestarting = false,
                    fieldOverride = activeFieldOverride,
                    mode = s.autoInputMode,
                    autoFixedText = s.autoFixedText,
                    poolFixedText = loadedPool.itemsById[s.fixedItemId],
                    poolSelectedRandom = loadedPool.selectedKey1Texts,
                    poolAllRandom = loadedPool.allKey2Texts,
                    customRandomLines = s.autoCustomRandomLines,
                    avoidConsecutive = s.avoidConsecutiveDuplicate,
                    lastChosen = lastAutoChosen
                )
                if (!resolved.isNullOrEmpty()) {
                    mainHandler.post {
                        if (isInputViewVisible || (snap?.autoReduceKeyboardRender == true)) {
                            committedInCurrentInput = true
                            lastAutoChosen = resolved
                            commitAndTrack(resolved)
                            scheduleAutoSendIfEnabled()
                        }
                    }
                }
            }
            return
        }

        val text = AutoInputResolver.resolve(
            isRestarting = false,
            fieldOverride = activeFieldOverride,
            mode = s.autoInputMode,
            autoFixedText = s.autoFixedText,
            poolFixedText = pool.itemsById[s.fixedItemId],
            poolSelectedRandom = pool.selectedKey1Texts,
            poolAllRandom = pool.allKey2Texts,
            customRandomLines = s.autoCustomRandomLines,
            avoidConsecutive = s.avoidConsecutiveDuplicate,
            lastChosen = lastAutoChosen
        ) ?: return
        committedInCurrentInput = true
        lastAutoChosen = text
        commitAndTrack(text)
        scheduleAutoSendIfEnabled()
    }

    private fun cancelPendingAutoSend() {
        pendingAutoSend?.let { mainHandler.removeCallbacks(it) }
        pendingAutoSend = null
    }

    private fun recordHostPackage(pkg: String?) {
        val clean = pkg?.trim().orEmpty()
        currentHostPackage = clean
        if (clean.isNotEmpty() && clean != packageName && clean != lastRecordedPkg) {
            lastRecordedPkg = clean
            serviceScope.launch {
                prefs.setLastAutoPackageName(clean)
            }
        }
    }

    private fun scheduleAutoSendIfEnabled() {
        cancelPendingAutoSend()
        val s = snap ?: prefs.snapshot()
        if (activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE) return
        if (!AutoSendAppFilter.shouldAutoSend(
                autoSendEnabled = s.autoSendEnabled,
                mode = s.autoSendFilterMode,
                packages = s.autoSendFilterPackages.toSet(),
                currentPackageName = currentHostPackage
            )
        ) {
            return
        }
        val delay = s.autoSendDelayMs.coerceIn(0, 1000)
        if (delay <= 0) {
            ImfSendDispatcher.dispatchSend(currentInputConnection, currentImeOptions)
        } else {
            val r = Runnable {
                pendingAutoSend = null
                ImfSendDispatcher.dispatchSend(currentInputConnection, currentImeOptions)
            }
            pendingAutoSend = r
            mainHandler.postDelayed(r, delay.toLong())
        }
    }

    private fun handleEnter() {
        val s = snap ?: prefs.snapshot()
        when (
            val decision = EnterActionHandler.decide(
                hasComposingText = false,
                imeOptions = currentImeOptions,
                allowSearchAction = s.allowSearchAction,
                specialNewline = s.resolvedNewline
            )
        ) {
            is EnterDecision.PerformSearchAction -> currentInputConnection?.performEditorAction(decision.actionId)
            is EnterDecision.CommitSpecialNewline -> commitAndTrack(decision.newlineText)
            EnterDecision.CommitComposingOnly -> Unit
        }
    }

    private fun commitAndTrack(text: String) {
        currentInputConnection?.commitText(text, 1)
        undoTracker.recordCommit(text)
        if (!(snap?.autoReduceKeyboardRender ?: false)) {
            updateUndoColor()
        }
    }

    private fun performUndo() {
        val len = undoTracker.popLastLength() ?: return
        currentInputConnection?.deleteSurroundingText(len, 0)
        updateUndoColor()
    }

    private fun updateUndoColor() {
        val s = snap ?: return
        if (s.autoReduceKeyboardRender) return
        val enabled = undoTracker.canUndo()
        if (lastUndoEnabled == enabled) return
        lastUndoEnabled = enabled
        val darkBg = s.backgroundType != BackgroundType.LIGHT
        val activeColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
        val mutedColor = if (darkBg) Color.rgb(110, 110, 120) else Color.rgb(140, 140, 150)
        undoBtn?.setTextColor(if (enabled) activeColor else mutedColor)
    }

    private fun reloadPrefsAndApply() {
        val prevReduced = snap?.autoReduceKeyboardRender
        lastConfigModified = prefs.configLastModified()
        val updated = prefs.snapshot()
        snap = updated
        if (prevReduced != null && prevReduced != updated.autoReduceKeyboardRender) {
            updateInputViewShown()
            setInputView(onCreateInputView())
        } else {
            applyUi()
        }
    }

    private fun applyUi() {
        val s = snap ?: prefs.snapshot()
        if (s.autoReduceKeyboardRender) return
        lastUndoEnabled = null
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val heightDp = if (isLandscape) s.heightLandscapeDp else s.heightPortraitDp
        val darkBg = s.backgroundType != BackgroundType.LIGHT
        val ultraFast = s.ultraFastRenderMode

        if (ultraFast) {
            bgLayer?.configure(if (darkBg) BackgroundType.DARK else BackgroundType.LIGHT, null)
        } else {
            bgLayer?.configure(s.backgroundType, s.backgroundMediaPath)
        }

        val barAlpha = if (ultraFast) 255 else ((s.keyAlphaPercent * 255) / 100 * 0.85f).toInt()
        val barBg = if (darkBg) Color.argb(barAlpha, 20, 20, 26) else Color.argb(barAlpha, 230, 230, 236)
        toolbarRow?.background = ColorDrawable(barBg)
        val textColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
        for (i in 0 until (toolbarRow?.childCount ?: 0)) {
            (toolbarRow?.getChildAt(i) as? TextView)?.setTextColor(textColor)
        }
        updateUndoColor()

        gridView?.applyAppearance(
            rows = s.gridRows,
            cols = s.gridCols,
            cellRoles = s.cellRoles,
            darkBg = darkBg,
            keyAlphaPercent = s.keyAlphaPercent,
            heightDp = heightDp,
            ultraFast = ultraFast
        )
        updateBottomSpacerHeight()
    }

    private fun updateBottomSpacerHeight() {
        val spacer = bottomSpacerView ?: return
        val s = snap ?: prefs.snapshot()
        val effectiveNav = if (lastNavBarBottomPx > 0) lastNavBarBottomPx else dp(48)
        val totalPx = effectiveNav + dp(s.bottomOffsetDp)
        val lp = spacer.layoutParams ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, totalPx)
        if (lp.height != totalPx) {
            lp.height = totalPx
            spacer.layoutParams = lp
        }
    }

    private fun makeBarBtn(label: String, onTap: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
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

    private fun disableWindowAnimations() {
        window?.window?.let { w ->
            w.setWindowAnimations(0)
            w.attributes?.let { attrs ->
                if (attrs.windowAnimations != 0) {
                    attrs.windowAnimations = 0
                    w.attributes = attrs
                }
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
