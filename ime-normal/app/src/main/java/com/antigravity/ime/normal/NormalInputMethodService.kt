package com.antigravity.ime.normal

import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Trace
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.antigravity.ime.normal.core.BackgroundType
import com.antigravity.ime.normal.core.ClipboardHistoryStore
import com.antigravity.ime.normal.core.EnterActionHandler
import com.antigravity.ime.normal.core.EnterDecision
import com.antigravity.ime.normal.core.FieldOverride
import com.antigravity.ime.normal.core.GridCellRole
import com.antigravity.ime.normal.core.GridHitTester
import com.antigravity.ime.normal.core.ImeMode
import com.antigravity.ime.normal.core.InputFieldClassifier
import com.antigravity.ime.normal.core.Key1Mode
import com.antigravity.ime.normal.core.NormalPrefs
import com.antigravity.ime.normal.core.NormalPrefsSnapshot
import com.antigravity.ime.normal.core.RandomSelector
import com.antigravity.ime.normal.core.SpecialCharConfig
import com.antigravity.ime.normal.core.UndoTracker
import com.antigravity.ime.normal.data.EmojiCatalog
import com.antigravity.ime.normal.data.ImeDataRepository
import com.antigravity.ime.normal.mozc.MozcCompositionState
import com.antigravity.ime.normal.ui.keyboard.BackgroundMediaLayer
import com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout
import com.antigravity.ime.normal.ui.keyboard.Flick12KeyView
import com.antigravity.ime.normal.ui.keyboard.MozcQwertyView
import com.antigravity.ime.normal.ui.keyboard.NormalGridView
import com.antigravity.ime.normal.ui.keyboard.TopToolbarView
import com.antigravity.ime.normal.ui.settings.NormalSettingsActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class NormalInputMethodService : InputMethodService() {

    private lateinit var prefs: NormalPrefs
    private lateinit var repository: ImeDataRepository
    private lateinit var clipboardStore: ClipboardHistoryStore
    private var clipboardManager: ClipboardManager? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val undoTracker = UndoTracker()

    private var snap: NormalPrefsSnapshot? = null
    private var activeFieldOverride: FieldOverride = FieldOverride.NONE
    private var currentImeMode: ImeMode = ImeMode.GRID
    private var currentIsJapanese: Boolean = true
    private var currentCandidates: List<String> = emptyList()
    private var currentComposing: String = ""
    private var candidateIndex: Int = 0
    private var candidateExpanded: Boolean = false
    private var spaceConverted: Boolean = false
    private var isZeroQueryMode: Boolean = false
    private var clipboardExpanded: Boolean = false
    private var clipboardBarVisible: Boolean = false
    private var emojiPickerVisible: Boolean = false
    private var selectedEmojiCatIdx: Int = 0
    private var flickSymbolOverride: Boolean = false
    private var lastEnSpaceTimeMs: Long = 0L
    private var lastKey1Chosen: String? = null
    private var lastKey2Chosen: String? = null
    private var currentImeOptions: Int = 0

    private var rootContainer: FrameLayout? = null
    private var oneHandedRow: LinearLayout? = null
    private var mainColumn: LinearLayout? = null
    private var oneHandedRailLeft: LinearLayout? = null
    private var oneHandedRailRight: LinearLayout? = null
    private var bgLayer: BackgroundMediaLayer? = null
    private var toolbarView: TopToolbarView? = null
    private var keyAreaContainer: FrameLayout? = null
    private var gridView: NormalGridView? = null
    private var mozcView: MozcQwertyView? = null
    private var flickView: Flick12KeyView? = null
    private var expandedCandidateOverlay: ScrollView? = null
    private var bottomSpacerView: View? = null
    private var lastNavBarBottomPx: Int = 0
    private val perKeyArray: Array<String> = Array(GridHitTester.MAX_TOTAL_CELLS) { "" }
    private val cellRoleArray: Array<GridCellRole> = Array(GridHitTester.MAX_TOTAL_CELLS) { GridCellRole.KEY1 }
    private var lastAppliedMode: ImeMode? = null
    private var lastAppliedJapanese: Boolean? = null
    private var lastAppliedForceSymbol: Boolean? = null
    private var lastAppliedOrientation: Int = -1
    private var lastConfigModified: Long = -1L
    private var lastDbSyncModified: Long = -1L
    private var isInputViewVisible: Boolean = false

    private val syncReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                NormalPrefs.ACTION_CONFIG_CHANGED -> reloadPrefsAndApply()
                ImeDataRepository.ACTION_POOL_CHANGED -> repository.refreshTextPoolAsync()
                ImeDataRepository.ACTION_DICT_CHANGED -> repository.pushCustomDictAsync()
                ImeDataRepository.ACTION_HISTORY_CLEAR -> {
                    if (repository.isMozcInitialized) {
                        repository.mozcBackend.clearHistory()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        Trace.beginSection("NormalIME.onCreate")
        try {
            setTheme(R.style.NoAnimInputMethodTheme)
            super.onCreate()
            prefs = NormalPrefs(this)
            repository = ImeDataRepository.getInstance(this)
            clipboardStore = ClipboardHistoryStore(this)
            clipboardManager = (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.also { cm ->
                cm.addPrimaryClipChangedListener(clipboardListener)
            }
            val initial = prefs.snapshot()
            snap = initial
            lastConfigModified = prefs.configLastModified()
            lastDbSyncModified = repository.syncStampLastModified()
            syncPerKeyCache(initial)
            currentImeMode = initial.lastImeMode
            currentIsJapanese = initial.lastMozcJapanese
            repository.setLearningEnabledIfReady(initial.learningEnabled)

            val filter = IntentFilter().apply {
                addAction(NormalPrefs.ACTION_CONFIG_CHANGED)
                addAction(ImeDataRepository.ACTION_POOL_CHANGED)
                addAction(ImeDataRepository.ACTION_DICT_CHANGED)
                addAction(ImeDataRepository.ACTION_HISTORY_CLEAR)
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

    private fun syncPerKeyCache(s: NormalPrefsSnapshot) {
        for (i in 0 until GridHitTester.MAX_TOTAL_CELLS) {
            perKeyArray[i] = s.perKeyTexts.getOrNull(i) ?: ""
            cellRoleArray[i] = s.cellRoles.getOrNull(i) ?: GridCellRole.KEY1
        }
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(syncReceiver)
        } catch (_: Exception) {
        }
        try {
            clipboardManager?.removePrimaryClipChangedListener(clipboardListener)
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        bgLayer?.releaseAll()
        super.onDestroy()
    }

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        try {
            val s = snap ?: prefs.snapshot()
            if (!s.clipboardHistoryEnabled) return@OnPrimaryClipChangedListener
            if (activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE) return@OnPrimaryClipChangedListener
            val cm = clipboardManager ?: return@OnPrimaryClipChangedListener
            val clip = cm.primaryClip ?: return@OnPrimaryClipChangedListener
            val desc = clip.description
            val isSensitive = desc?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
            if (isSensitive) return@OnPrimaryClipChangedListener
            if (clip.itemCount > 0) {
                val text = clip.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
                if (text.isNotEmpty()) {
                    clipboardStore.recordCopy(text)
                    if (clipboardBarVisible) {
                        refreshClipboardBar()
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!isInputViewVisible && level >= TRIM_MEMORY_BACKGROUND) {
            expandedCandidateOverlay?.removeAllViews()
            expandedCandidateOverlay?.visibility = View.GONE
            candidateExpanded = false
            bgLayer?.onTrimMemory()
            gridView?.releaseCachedBitmap()
            mozcView?.releaseCachedBitmap()
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        Trace.beginSection("NormalIME.onCreateInputView")
        try {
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

        val toolbar = TopToolbarView(this, object : TopToolbarView.Callbacks {
            override fun onToggleImeMode() {
                if (activeFieldOverride != FieldOverride.NONE) return
                commitPendingComposing()
                val next = if (currentImeMode == ImeMode.GRID) ImeMode.MOZC else ImeMode.GRID
                currentImeMode = next
                prefs.setLastImeMode(next)
                applyAllUiState()
            }

            override fun onToggleKey1Mode() {
                val cur = snap?.key1Mode ?: Key1Mode.FIXED
                val next = if (cur == Key1Mode.FIXED) Key1Mode.SELECTED_RANDOM else Key1Mode.FIXED
                prefs.setKey1Mode(next)
            }

            override fun onToggleJapaneseEnglish() {
                if (activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE) return
                commitPendingComposing()
                currentIsJapanese = !currentIsJapanese
                prefs.setLastMozcJapanese(currentIsJapanese)
                repository.mozcBackend.setJapaneseMode(currentIsJapanese)
                applyAllUiState()
            }

            override fun onCycleWhitespace() {
                val entries = SpecialCharConfig.WhitespacePreset.entries.filter {
                    it != SpecialCharConfig.WhitespacePreset.CUSTOM
                }
                val curId = snap?.whitespacePresetId
                val idx = entries.indexOfFirst { it.id == curId }
                val next = entries[(idx + 1) % entries.size]
                prefs.setWhitespacePreset(next.id)
            }

            override fun onUndo() {
                performUndo()
            }

            override fun onBackspace() {
                handleBackspace()
            }

            override fun onEnter() {
                handleEnter()
            }

            override fun onOpenSettings() {
                val intent = Intent(this@NormalInputMethodService, NormalSettingsActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            }

            override fun onCandidateClicked(index: Int) {
                commitCandidateAt(index)
            }

            override fun onCandidateLongClicked(index: Int) {
                removeCandidateFromHistory(index)
            }

            override fun onToggleCandidateExpand() {
                emojiPickerVisible = false
                candidateExpanded = !candidateExpanded
                refreshCandidateOverlay()
            }

            override fun onDismissZeroQuery() {
                isZeroQueryMode = false
                currentCandidates = emptyList()
                candidateExpanded = false
                refreshCandidateBar()
                refreshCandidateOverlay()
            }

            override fun onCycleProfile() {
                prefs.cycleNextProfile()
                snap = prefs.snapshot()
                applyAllUiState()
            }

            override fun onSelectProfile(profileId: String) {
                prefs.switchProfile(profileId)
                snap = prefs.snapshot()
                applyAllUiState()
            }

            override fun onOpenClipboard() {
                if (!(snap?.clipboardHistoryEnabled ?: true)) return
                emojiPickerVisible = false
                clipboardBarVisible = !clipboardBarVisible
                if (clipboardBarVisible) {
                    refreshClipboardBar()
                } else {
                    clipboardExpanded = false
                    toolbarView?.hideClipboardBar()
                    refreshCandidateOverlay()
                }
            }

            override fun onOpenEmojiPicker() {
                clipboardBarVisible = false
                clipboardExpanded = false
                candidateExpanded = false
                emojiPickerVisible = !emojiPickerVisible
                refreshCandidateOverlay()
            }

            override fun onClipboardPaste(text: String) {
                commitPendingComposing()
                commitAndTrack(text)
                clipboardBarVisible = false
                clipboardExpanded = false
                toolbarView?.hideClipboardBar()
                refreshCandidateOverlay()
                applyAllUiState()
            }

            override fun onClipboardTogglePin(id: String) {
                clipboardStore.togglePin(id)
                refreshClipboardBar()
                if (clipboardExpanded) refreshCandidateOverlay()
            }

            override fun onClipboardToggleExpand() {
                clipboardExpanded = !clipboardExpanded
                refreshClipboardBar()
                refreshCandidateOverlay()
            }

            override fun onEditCursorMove(delta: Int) {
                moveCursor(delta)
            }

            override fun onEditCursorEdge(toEnd: Boolean) {
                commitPendingComposing()
                sendDownUpKeyEvents(if (toEnd) KeyEvent.KEYCODE_MOVE_END else KeyEvent.KEYCODE_MOVE_HOME)
            }

            override fun onEditAction(actionId: Int) {
                if (actionId == android.R.id.paste) {
                    commitPendingComposing()
                }
                currentInputConnection?.performContextMenuAction(actionId)
            }
        })

        val keyArea = FrameLayout(this).apply {
            layoutTransition = null
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }

        val grid = NormalGridView(
            context = this,
            onCellTap = { cell -> handleGridCellTap(cell) }
        )

        val expandedOverlay = ScrollView(this).apply {
            visibility = View.GONE
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }

        keyArea.addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        keyArea.addView(expandedOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val spacer = View(this).apply {
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }

        column.addView(toolbar)
        column.addView(keyArea)
        column.addView(spacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))
        column.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val h = bottom - top
            if (h > 0 && bg.layoutParams.height != h) {
                bg.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h)
            }
        }
        val ohRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutTransition = null
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }
        val railL = buildOneHandedRail()
        val railR = buildOneHandedRail()
        ohRow.addView(railL, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f))
        ohRow.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        ohRow.addView(railR, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f))
        root.addView(ohRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        oneHandedRow = ohRow
        mainColumn = column
        oneHandedRailLeft = railL
        oneHandedRailRight = railR

        root.setOnApplyWindowInsetsListener { _, insets ->
            val navBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(
                    WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout()
                ).bottom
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
        toolbarView = toolbar
        keyAreaContainer = keyArea
        gridView = grid
        mozcView = null
        expandedCandidateOverlay = expandedOverlay
        bottomSpacerView = spacer

        disableWindowAnimations()
        applyAllUiState()
        root.requestApplyInsets()
        return root
        } finally {
            Trace.endSection()
        }
    }

    private fun ensureMozcView(): MozcQwertyView {
        mozcView?.let { return it }
        val mozc = MozcQwertyView(this, object : MozcQwertyView.Callbacks {
            override fun onCharKey(ch: Char) {
                handleMozcChar(ch)
            }

            override fun onDirectSymbol(symbol: String) {
                if (currentComposing.isNotEmpty() && currentIsJapanese && (symbol == "、" || symbol == "。") && repository.isMozcInitialized) {
                    isZeroQueryMode = false
                    spaceConverted = false
                    val state = repository.mozcBackend.inputText(symbol)
                    applyMozcState(state)
                    return
                }
                commitPendingComposing()
                commitAndTrack(symbol)
            }

            override fun onBackspace() {
                handleBackspace()
            }

            override fun onSpace() {
                handleSpace()
            }

            override fun onEnter() {
                handleEnter()
            }

            override fun onMoveCursor(delta: Int) {
                moveCursor(delta)
            }

            override fun onDeleteWord() {
                deleteWordBackward()
            }
        })
        val container = keyAreaContainer
        val overlay = expandedCandidateOverlay
        if (container != null) {
            val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            val overlayIdx = if (overlay != null) container.indexOfChild(overlay) else -1
            if (overlayIdx >= 0) {
                container.addView(mozc, overlayIdx, lp)
            } else {
                container.addView(mozc, lp)
            }
        }
        mozcView = mozc
        return mozc
    }

    private fun ensureFlickView(): Flick12KeyView {
        flickView?.let { return it }
        val flick = Flick12KeyView(this, object : Flick12KeyView.Callbacks {
            override fun onFlickCommit(text: String) {
                if (activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE || !repository.isMozcInitialized) {
                    isZeroQueryMode = false
                    commitAndTrack(text)
                    return
                }
                isZeroQueryMode = false
                spaceConverted = false
                val st = repository.mozcBackend.inputText(text)
                applyMozcState(st)
            }

            override fun onToggleDakutenSmall() {
                toggleLastKanaDakutenSmall()
            }

            override fun onBackspace() {
                handleBackspace()
            }

            override fun onDeleteWord() {
                deleteWordBackward()
            }

            override fun onSpace() {
                handleSpace()
            }

            override fun onEnter() {
                handleEnter()
            }

            override fun onMoveCursor(delta: Int) {
                moveCursor(delta)
            }

            override fun onToggleLang() {
                commitPendingComposing()
                currentIsJapanese = !currentIsJapanese
                flickSymbolOverride = false
                prefs.setLastMozcJapanese(currentIsJapanese)
                applyAllUiState()
            }

            override fun onSwitchToQwerty() {
                commitPendingComposing()
                flickSymbolOverride = false
                prefs.setJpInputLayout("qwerty")
                snap = prefs.snapshot()
                applyAllUiState()
            }

            override fun onSwitchToSymbol() {
                flickSymbolOverride = true
                applyAllUiState()
            }
        })
        val container = keyAreaContainer
        val overlay = expandedCandidateOverlay
        if (container != null) {
            val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            val overlayIdx = if (overlay != null) container.indexOfChild(overlay) else -1
            if (overlayIdx >= 0) container.addView(flick, overlayIdx, lp) else container.addView(flick, lp)
        }
        flickView = flick
        return flick
    }

    private fun buildOneHandedRail(): LinearLayout {
        val rail = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }
        val flipBtn = TextView(this).apply {
            text = "↔"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(14), dp(4), dp(14))
            isClickable = true
            setOnClickListener {
                val cur = (snap ?: prefs.snapshot()).oneHandedMode
                val next = if (cur == "left") "right" else "left"
                prefs.setOneHandedMode(next)
                snap = prefs.snapshot()
                applyAllUiState()
            }
        }
        val expandBtn = TextView(this).apply {
            text = "⤢"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(14), dp(4), dp(14))
            isClickable = true
            setOnClickListener {
                prefs.setOneHandedMode("off")
                snap = prefs.snapshot()
                applyAllUiState()
            }
        }
        rail.addView(flipBtn)
        rail.addView(expandBtn)
        return rail
    }

    private fun toggleLastKanaDakutenSmall() {
        if (currentComposing.isEmpty() || !repository.isMozcInitialized) return
        val last = currentComposing.last()
        val cycled = Flick12KeyLayout.cycleDakutenSmall(last) ?: return
        repository.mozcBackend.backspace()
        val st = repository.mozcBackend.inputText(cycled.toString())
        applyMozcState(st)
    }

    private fun removeCandidateFromHistory(index: Int) {
        val word = currentCandidates.getOrNull(index) ?: return
        if (!repository.isMozcInitialized) return
        repository.mozcBackend.removeHistoryEntry(currentComposing, word)
        Toast.makeText(this, "学習から削除: $word", Toast.LENGTH_SHORT).show()
        if (currentComposing.isNotEmpty()) {
            val st = repository.mozcBackend.inputText("")
            applyMozcState(st)
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        disableWindowAnimations()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        Trace.beginSection("NormalIME.onStartInputView")
        try {
            super.onStartInputView(info, restarting)
            isInputViewVisible = true
            disableWindowAnimations()
            undoTracker.clear()
            currentImeOptions = info?.imeOptions ?: 0
            activeFieldOverride = InputFieldClassifier.classify(info?.inputType ?: 0)

            val dbMod = repository.syncStampLastModified()
            if (dbMod != lastDbSyncModified) {
                lastDbSyncModified = dbMod
                repository.refreshAsyncFromSync()
            }

            val cfgMod = prefs.configLastModified()
            if (cfgMod != lastConfigModified || snap == null) {
                lastConfigModified = cfgMod
                reloadPrefsAndApply()
            } else {
                val loaded = snap!!
                if (activeFieldOverride == FieldOverride.NONE) {
                    currentImeMode = loaded.lastImeMode
                    currentIsJapanese = loaded.lastMozcJapanese
                }
                val learningAllowed = loaded.learningEnabled && activeFieldOverride != FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE
                repository.setLearningEnabledIfReady(learningAllowed)

                val (effMode, effJp, forceSym) = resolveEffectiveState()
                val orient = resources.configuration.orientation
                if (lastAppliedMode == effMode &&
                    lastAppliedJapanese == effJp &&
                    lastAppliedForceSymbol == forceSym &&
                    lastAppliedOrientation == orient
                ) {
                    toolbarView?.setUndoEnabled(false)
                } else {
                    applyAllUiState()
                }
            }
            bgLayer?.onKeyboardShown()
            if (lastNavBarBottomPx == 0) {
                rootContainer?.requestApplyInsets()
            }
        } finally {
            Trace.endSection()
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

    override fun onFinishInputView(finishingInput: Boolean) {
        isInputViewVisible = false
        commitPendingComposing()
        bgLayer?.onKeyboardHidden()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        commitPendingComposing()
        super.onFinishInput()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyAllUiState()
    }

    private fun reloadPrefsAndApply() {
        lastConfigModified = prefs.configLastModified()
        val loaded = prefs.snapshot()
        snap = loaded
        syncPerKeyCache(loaded)
        if (activeFieldOverride == FieldOverride.NONE) {
            currentImeMode = loaded.lastImeMode
            currentIsJapanese = loaded.lastMozcJapanese
        }
        val learningAllowed = loaded.learningEnabled && activeFieldOverride != FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE
        repository.setLearningEnabledIfReady(learningAllowed)
        lastAppliedMode = null // Force UI refresh on settings change
        applyAllUiState()
    }

    private fun resolveEffectiveState(): Triple<ImeMode, Boolean, Boolean> {
        return when (activeFieldOverride) {
            FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE -> Triple(ImeMode.MOZC, false, false)
            FieldOverride.FORCE_MOZC_SYMBOL_NUMBER -> Triple(ImeMode.MOZC, false, true)
            FieldOverride.NONE -> Triple(currentImeMode, currentIsJapanese, false)
        }
    }

    private fun applyAllUiState() {
        val s = snap ?: prefs.snapshot()
        val orientation = resources.configuration.orientation
        val isLandscape = orientation == Configuration.ORIENTATION_LANDSCAPE
        val heightDp = if (isLandscape) s.heightLandscapeDp else s.heightPortraitDp
        val darkBg = s.backgroundType != BackgroundType.LIGHT
        val ultraFast = s.ultraFastRenderMode

        if (ultraFast) {
            bgLayer?.configure(if (darkBg) BackgroundType.DARK else BackgroundType.LIGHT, null)
        } else {
            bgLayer?.configure(s.backgroundType, s.backgroundMediaPath)
        }

        val (effectiveMode, effectiveJapanese, forceSymbolLayer) = resolveEffectiveState()
        lastAppliedMode = effectiveMode
        lastAppliedJapanese = effectiveJapanese
        lastAppliedForceSymbol = forceSymbolLayer
        lastAppliedOrientation = orientation

        if (effectiveMode == ImeMode.MOZC || repository.isMozcInitialized) {
            repository.mozcBackend.setJapaneseMode(effectiveJapanese)
        }

        if (effectiveMode == ImeMode.GRID) {
            gridView?.visibility = View.VISIBLE
            mozcView?.visibility = View.GONE
            flickView?.visibility = View.GONE
            gridView?.applyAppearance(
                rows = s.gridRows,
                cols = s.gridCols,
                cellRoles = s.cellRoles,
                darkBg = darkBg,
                keyAlphaPercent = s.keyAlphaPercent,
                heightDp = heightDp,
                ultraFast = ultraFast
            )
        } else {
            gridView?.visibility = View.GONE
            val useFlick = effectiveJapanese && !forceSymbolLayer && !flickSymbolOverride && s.jpInputLayout == "flick12"
            if (useFlick) {
                mozcView?.visibility = View.GONE
                val flick = ensureFlickView()
                flick.visibility = View.VISIBLE
                flick.configure(
                    darkBg = darkBg,
                    keyAlphaPercent = s.keyAlphaPercent,
                    heightDp = heightDp,
                    ultraFast = ultraFast
                )
            } else {
                flickView?.visibility = View.GONE
                val mozc = ensureMozcView()
                mozc.visibility = View.VISIBLE
                mozc.configure(
                    japanese = effectiveJapanese,
                    symbolLayer = forceSymbolLayer || flickSymbolOverride,
                    darkBackground = darkBg,
                    alphaPercent = s.keyAlphaPercent,
                    heightDp = heightDp,
                    ultraFast = ultraFast,
                    numberRow = s.showNumberRow
                )
            }
        }

        // Apply One-Handed Mode layout weights
        val col = mainColumn
        val railL = oneHandedRailLeft
        val railR = oneHandedRailRight
        if (col != null && railL != null && railR != null) {
            val oh = if (isLandscape) "off" else s.oneHandedMode
            val textCol = if (darkBg) Color.WHITE else Color.rgb(20, 20, 24)
            val railBg = if (darkBg) Color.argb(180, 20, 20, 26) else Color.argb(200, 230, 232, 238)
            for (r in listOf(railL, railR)) {
                r.setBackgroundColor(railBg)
                for (i in 0 until r.childCount) (r.getChildAt(i) as? TextView)?.setTextColor(textCol)
            }
            when (oh) {
                "left" -> {
                    railL.visibility = View.GONE
                    railR.visibility = View.VISIBLE
                    (railL.layoutParams as LinearLayout.LayoutParams).weight = 0f
                    (col.layoutParams as LinearLayout.LayoutParams).weight = 0.82f
                    (railR.layoutParams as LinearLayout.LayoutParams).weight = 0.18f
                }
                "right" -> {
                    railL.visibility = View.VISIBLE
                    railR.visibility = View.GONE
                    (railL.layoutParams as LinearLayout.LayoutParams).weight = 0.18f
                    (col.layoutParams as LinearLayout.LayoutParams).weight = 0.82f
                    (railR.layoutParams as LinearLayout.LayoutParams).weight = 0f
                }
                else -> {
                    railL.visibility = View.GONE
                    railR.visibility = View.GONE
                    (railL.layoutParams as LinearLayout.LayoutParams).weight = 0f
                    (col.layoutParams as LinearLayout.LayoutParams).weight = 1f
                    (railR.layoutParams as LinearLayout.LayoutParams).weight = 0f
                }
            }
            oneHandedRow?.requestLayout()
        }

        toolbarView?.updateToolbarState(
            mode = effectiveMode,
            key1Mode = s.key1Mode,
            isJapanese = effectiveJapanese,
            spaceTag = s.whitespaceShortTag,
            canUndo = undoTracker.canUndo(),
            darkBg = darkBg,
            alphaPercent = s.keyAlphaPercent,
            ultraFast = ultraFast,
            activeProfileName = s.activeProfileName,
            profiles = s.profiles.map { it.id to it.name }
        )
        refreshCandidateBar()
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

    private fun handleGridCellTap(cellIndex: Int) {
        Trace.beginSection("NormalIME.handleGridCellTap")
        try {
            val role = cellRoleArray.getOrNull(cellIndex) ?: GridCellRole.KEY1
            when (role) {
                GridCellRole.EMPTY -> return
                GridCellRole.BACKSPACE -> handleBackspace()
                GridCellRole.ENTER -> handleEnter()
                GridCellRole.SPACE -> handleSpace()
                GridCellRole.KEY1, GridCellRole.KEY2 -> {
                    val custom = perKeyArray.getOrNull(cellIndex)
                    if (!custom.isNullOrEmpty()) {
                        commitAndTrack(custom)
                    } else if (role == GridCellRole.KEY2) {
                        handleKey2Tap()
                    } else {
                        handleKey1Tap()
                    }
                }
            }
        } finally {
            Trace.endSection()
        }
    }

    private fun handleKey1Tap() {
        val s = snap ?: return
        val pool = repository.getPoolSnapshot()
        val text: String? = if (s.key1Mode == Key1Mode.FIXED) {
            pool.itemsById[s.fixedItemId]
        } else {
            RandomSelector.select(
                pool = pool.selectedKey1Texts,
                avoidConsecutive = s.avoidConsecutiveDuplicate,
                lastChosen = lastKey1Chosen
            ).also { if (it != null) lastKey1Chosen = it }
        }
        if (!text.isNullOrEmpty()) {
            commitAndTrack(text)
        }
    }

    private fun handleKey2Tap() {
        val s = snap ?: return
        val pool = repository.getPoolSnapshot()
        val text = RandomSelector.select(
            pool = pool.allKey2Texts,
            avoidConsecutive = s.avoidConsecutiveDuplicate,
            lastChosen = lastKey2Chosen
        )
        if (!text.isNullOrEmpty()) {
            lastKey2Chosen = text
            commitAndTrack(text)
        }
    }

    private fun handleMozcChar(ch: Char) {
        if (activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE || !repository.isMozcInitialized) {
            // Password field or Mozc still prewarming in background: commit directly with 0ms freeze
            isZeroQueryMode = false
            commitAndTrack(ch.toString())
            return
        }
        isZeroQueryMode = false
        spaceConverted = false
        val state = repository.mozcBackend.inputChar(ch)
        applyMozcState(state)
    }

    private fun handleBackspace() {
        if (currentComposing.isNotEmpty()) {
            spaceConverted = false
            val state = repository.mozcBackend.backspace()
            applyMozcState(state)
        } else {
            if (isZeroQueryMode) {
                isZeroQueryMode = false
                currentCandidates = emptyList()
                candidateExpanded = false
                refreshCandidateBar()
                refreshCandidateOverlay()
            }
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
    }

    private fun handleSpace() {
        if (currentComposing.isNotEmpty()) {
            if (currentCandidates.isNotEmpty()) {
                if (!spaceConverted) {
                    spaceConverted = true
                    candidateIndex = 0
                } else {
                    candidateIndex = (candidateIndex + 1) % currentCandidates.size
                }
                val preview = currentCandidates[candidateIndex]
                currentInputConnection?.setComposingText(preview, 1)
                val darkBg = (snap?.backgroundType ?: BackgroundType.DARK) != BackgroundType.LIGHT
                toolbarView?.highlightCandidate(candidateIndex, darkBg)
            }
            return
        }
        if (isZeroQueryMode) {
            isZeroQueryMode = false
            currentCandidates = emptyList()
            candidateExpanded = false
            refreshCandidateBar()
            refreshCandidateOverlay()
        }
        val s = snap ?: prefs.snapshot()
        if (!currentIsJapanese && s.autoSpacePeriodEn) {
            val now = android.os.SystemClock.uptimeMillis()
            val ic = currentInputConnection
            if (ic != null && (now - lastEnSpaceTimeMs) in 1..500L) {
                val before = ic.getTextBeforeCursor(3, 0)?.toString().orEmpty()
                if (before.length >= 2 && before.last() == ' ' && before[before.length - 2].isLetterOrDigit()) {
                    ic.deleteSurroundingText(1, 0)
                    commitAndTrack(". ")
                    mozcView?.setShiftState(true)
                    lastEnSpaceTimeMs = 0L
                    return
                }
            }
            lastEnSpaceTimeMs = now
        }
        val ws = s.resolvedWhitespace
        commitAndTrack(ws)
    }

    private fun handleEnter() {
        val s = snap ?: prefs.snapshot()
        when (
            val decision = EnterActionHandler.decide(
                hasComposingText = currentComposing.isNotEmpty(),
                imeOptions = currentImeOptions,
                allowSearchAction = s.allowSearchAction,
                specialNewline = s.resolvedNewline
            )
        ) {
            EnterDecision.CommitComposingOnly -> {
                if (currentCandidates.isNotEmpty()) {
                    commitCandidateAt(candidateIndex)
                } else {
                    val raw = repository.mozcBackend.commitRawComposing()
                    if (raw.isNotEmpty()) {
                        commitAndTrack(raw)
                        clearComposingUi(finishConnection = false)
                    } else {
                        currentInputConnection?.setComposingText("", 1)
                        clearComposingUi(finishConnection = true)
                    }
                }
            }
            is EnterDecision.PerformSearchAction -> {
                currentInputConnection?.performEditorAction(decision.actionId)
            }
            is EnterDecision.CommitSpecialNewline -> {
                commitAndTrack(decision.newlineText)
            }
        }
    }

    private fun commitCandidateAt(index: Int) {
        if (isZeroQueryMode && currentComposing.isEmpty()) {
            val word = currentCandidates.getOrNull(index).orEmpty()
            if (word.isNotEmpty()) {
                commitAndTrack(word)
                val nextZq = if (activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE) {
                    MozcCompositionState("", emptyList())
                } else {
                    repository.mozcBackend.getZeroQueryState(word)
                }
                if (nextZq.candidates.isNotEmpty()) {
                    isZeroQueryMode = true
                    currentCandidates = nextZq.candidates
                    candidateIndex = 0
                    candidateExpanded = false
                    refreshCandidateBar()
                    refreshCandidateOverlay()
                } else {
                    clearComposingUi(finishConnection = false)
                }
            }
            return
        }

        val res = repository.mozcBackend.commitCandidateAndContinue(index)
        if (res.committedText.isNotEmpty()) {
            commitAndTrack(res.committedText)
            if (!res.isZeroQuery && res.nextState.composingDisplay.isNotEmpty()) {
                // Partial-clause commit: keep remaining composing active
                isZeroQueryMode = false
                spaceConverted = false
                applyMozcState(res.nextState)
            } else if (res.isZeroQuery &&
                res.nextState.candidates.isNotEmpty() &&
                activeFieldOverride != FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE
            ) {
                currentComposing = ""
                currentCandidates = res.nextState.candidates
                candidateIndex = 0
                candidateExpanded = false
                spaceConverted = false
                isZeroQueryMode = true
                refreshCandidateBar()
                refreshCandidateOverlay()
            } else {
                clearComposingUi(finishConnection = false)
            }
        } else {
            currentInputConnection?.setComposingText("", 1)
            clearComposingUi(finishConnection = true)
        }
    }

    private fun commitPendingComposing() {
        if (currentComposing.isEmpty()) return
        val raw = repository.mozcBackend.commitRawComposing()
        if (raw.isNotEmpty()) {
            commitAndTrack(raw)
            clearComposingUi(finishConnection = false)
        } else {
            currentInputConnection?.setComposingText("", 1)
            clearComposingUi(finishConnection = true)
        }
    }

    private fun applyMozcState(state: MozcCompositionState) {
        currentComposing = state.composingDisplay
        currentCandidates = state.candidates
        candidateIndex = 0
        if (currentComposing.isEmpty()) {
            currentInputConnection?.setComposingText("", 1)
            currentInputConnection?.finishComposingText()
            candidateExpanded = false
        } else {
            currentInputConnection?.setComposingText(currentComposing, 1)
        }
        refreshCandidateBar()
        refreshCandidateOverlay()
    }

    private fun clearComposingUi(finishConnection: Boolean = true) {
        currentComposing = ""
        currentCandidates = emptyList()
        candidateIndex = 0
        candidateExpanded = false
        spaceConverted = false
        isZeroQueryMode = false
        if (finishConnection) {
            currentInputConnection?.finishComposingText()
        }
        refreshCandidateBar()
        refreshCandidateOverlay()
    }

    private fun refreshClipboardBar() {
        val darkBg = (snap?.backgroundType ?: BackgroundType.DARK) != BackgroundType.LIGHT
        val items = clipboardStore.load()
        toolbarView?.showClipboardBar(items, clipboardExpanded, darkBg)
    }

    private fun refreshCandidateBar() {
        if (clipboardBarVisible) return
        val darkBg = (snap?.backgroundType ?: BackgroundType.DARK) != BackgroundType.LIGHT
        val visibleCands = if (activeFieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE) {
            emptyList()
        } else {
            currentCandidates
        }
        toolbarView?.updateCandidates(
            candidates = visibleCands,
            expanded = candidateExpanded,
            darkBg = darkBg,
            selectedIndex = candidateIndex,
            isZeroQuery = isZeroQueryMode
        )
    }

    private fun refreshCandidateOverlay() {
        val overlay = expandedCandidateOverlay ?: return
        val darkBg = (snap?.backgroundType ?: BackgroundType.DARK) != BackgroundType.LIGHT
        val textColor = if (darkBg) Color.WHITE else Color.rgb(20, 20, 26)
        val cardBg = if (darkBg) Color.rgb(44, 44, 54) else Color.WHITE

        if (clipboardExpanded) {
            val items = clipboardStore.load()
            overlay.setBackgroundColor(if (darkBg) Color.rgb(24, 24, 30) else Color.rgb(238, 240, 245))
            val listCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), dp(6), dp(8), dp(8))
            }
            val headerRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), 0, dp(4), dp(6))
            }
            val titleTv = TextView(this).apply {
                text = "クリップボード履歴 (${items.size}件)"
                textSize = 13f
                setTextColor(textColor)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val clearBtn = TextView(this).apply {
                text = "未ピン消去"
                textSize = 12f
                setTextColor(textColor)
                setBackgroundColor(cardBg)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setOnTouchListener { _, ev ->
                    if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                        clipboardStore.clearUnpinned()
                        refreshClipboardBar()
                        refreshCandidateOverlay()
                        true
                    } else ev.actionMasked == MotionEvent.ACTION_UP
                }
            }
            headerRow.addView(titleTv)
            headerRow.addView(clearBtn)
            listCol.addView(headerRow)

            for (item in items) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(cardBg)
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, 0, 0, dp(4))
                }
                val textTv = TextView(this).apply {
                    text = item.text.replace('\n', ' ')
                    textSize = 13f
                    setTextColor(textColor)
                    maxLines = 2
                    isSoundEffectsEnabled = false
                    isHapticFeedbackEnabled = false
                    isClickable = true
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        commitPendingComposing()
                        commitAndTrack(item.text)
                        clipboardBarVisible = false
                        clipboardExpanded = false
                        toolbarView?.hideClipboardBar()
                        refreshCandidateOverlay()
                        applyAllUiState()
                    }
                }
                val pinBtn = TextView(this).apply {
                    text = if (item.pinned) "📌" else "・"
                    textSize = 14f
                    setTextColor(textColor)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnTouchListener { _, ev ->
                        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                            clipboardStore.togglePin(item.id)
                            refreshClipboardBar()
                            refreshCandidateOverlay()
                            true
                        } else ev.actionMasked == MotionEvent.ACTION_UP
                    }
                }
                val saveBtn = TextView(this).apply {
                    text = "＋プール"
                    textSize = 11f
                    setTextColor(textColor)
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                    setOnTouchListener { _, ev ->
                        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                            serviceScope.launch {
                                repository.addPoolItem(null, item.text, true)
                            }
                            true
                        } else ev.actionMasked == MotionEvent.ACTION_UP
                    }
                }
                val delBtn = TextView(this).apply {
                    text = "✕"
                    textSize = 13f
                    setTextColor(textColor)
                    setPadding(dp(8), dp(4), dp(6), dp(4))
                    setOnTouchListener { _, ev ->
                        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                            clipboardStore.delete(item.id)
                            refreshClipboardBar()
                            refreshCandidateOverlay()
                            true
                        } else ev.actionMasked == MotionEvent.ACTION_UP
                    }
                }
                row.addView(textTv)
                row.addView(pinBtn)
                row.addView(saveBtn)
                row.addView(delBtn)
                listCol.addView(row, lp)
            }
            overlay.removeAllViews()
            overlay.addView(listCol, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            overlay.visibility = View.VISIBLE
            return
        }

        if (emojiPickerVisible) {
            overlay.setBackgroundColor(if (darkBg) Color.rgb(24, 24, 30) else Color.rgb(238, 240, 245))
            val containerCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(4), dp(6), dp(8))
            }
            val tabsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(2), dp(2), dp(2), dp(6))
            }
            val activeBg = if (darkBg) Color.argb(95, 59, 130, 246) else Color.argb(60, 37, 99, 235)
            EmojiCatalog.CATEGORIES.forEachIndexed { idx, cat ->
                val tab = TextView(this).apply {
                    text = cat.label
                    textSize = 11f
                    setTextColor(textColor)
                    gravity = Gravity.CENTER
                    setBackgroundColor(if (idx == selectedEmojiCatIdx) activeBg else cardBg)
                    setPadding(dp(4), dp(6), dp(4), dp(6))
                    isClickable = true
                    setOnClickListener {
                        selectedEmojiCatIdx = idx
                        refreshCandidateOverlay()
                    }
                }
                val tlp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
                tabsRow.addView(tab, tlp)
            }
            val closeBtn = TextView(this).apply {
                text = "✕"
                textSize = 13f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(6), dp(8), dp(6))
                isClickable = true
                setOnClickListener {
                    emojiPickerVisible = false
                    refreshCandidateOverlay()
                }
            }
            tabsRow.addView(closeBtn)
            containerCol.addView(tabsRow)

            val cat = EmojiCatalog.CATEGORIES.getOrElse(selectedEmojiCatIdx) { EmojiCatalog.CATEGORIES.first() }
            val emojis = if (cat.id == "recent") {
                val rec = (snap ?: prefs.snapshot()).recentEmojis
                (rec + cat.emojis.filter { it !in rec }).take(28)
            } else {
                cat.emojis
            }
            val grid = GridLayout(this).apply {
                columnCount = 7
            }
            for (em in emojis) {
                val tv = TextView(this).apply {
                    text = em
                    textSize = 22f
                    gravity = Gravity.CENTER
                    setPadding(dp(2), dp(8), dp(2), dp(8))
                    isSoundEffectsEnabled = false
                    isHapticFeedbackEnabled = false
                    isClickable = true
                    setOnClickListener {
                        commitPendingComposing()
                        commitAndTrack(em)
                        serviceScope.launch {
                            prefs.recordRecentEmoji(em)
                            snap = prefs.snapshot()
                        }
                    }
                }
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = ViewGroup.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                grid.addView(tv, lp)
            }
            containerCol.addView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            overlay.removeAllViews()
            overlay.addView(containerCol, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            overlay.visibility = View.VISIBLE
            overlay.scrollTo(0, 0)
            return
        }

        if (!candidateExpanded || currentCandidates.isEmpty()) {
            overlay.visibility = View.GONE
            overlay.removeAllViews()
            return
        }
        overlay.setBackgroundColor(if (darkBg) Color.rgb(24, 24, 30) else Color.rgb(238, 240, 245))
        val containerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(8))
        }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(6))
        }
        val countTv = TextView(this).apply {
            text = "変換候補 (${currentCandidates.size}件)"
            textSize = 12f
            setTextColor(textColor)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeOverlayBtn = TextView(this).apply {
            text = "▲ 閉じる"
            textSize = 12f
            setTextColor(textColor)
            setBackgroundColor(cardBg)
            setPadding(dp(10), dp(4), dp(10), dp(4))
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
            isClickable = true
            setOnClickListener {
                candidateExpanded = false
                refreshCandidateBar()
                refreshCandidateOverlay()
            }
        }
        headerRow.addView(countTv)
        headerRow.addView(closeOverlayBtn)
        containerCol.addView(headerRow)

        val grid = GridLayout(this).apply {
            columnCount = 3
        }
        val selectedBg = if (darkBg) Color.argb(95, 59, 130, 246) else Color.argb(60, 37, 99, 235)
        currentCandidates.forEachIndexed { idx, cand ->
            val selected = (idx == candidateIndex)
            val tv = TextView(this).apply {
                text = cand
                textSize = 14f
                setTextColor(textColor)
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                setBackgroundColor(if (selected) selectedBg else cardBg)
                if (selected) setTypeface(null, android.graphics.Typeface.BOLD)
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
                isClickable = true
                isLongClickable = true
                setOnClickListener {
                    commitCandidateAt(idx)
                }
                setOnLongClickListener {
                    removeCandidateFromHistory(idx)
                    true
                }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            grid.addView(tv, lp)
        }
        containerCol.addView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overlay.removeAllViews()
        overlay.addView(containerCol, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overlay.visibility = View.VISIBLE
        overlay.scrollTo(0, 0)
    }

    private fun commitAndTrack(text: String) {
        try {
            currentInputConnection?.commitText(text, 1)
            undoTracker.recordCommit(text)
            toolbarView?.setUndoEnabled(true)
        } catch (_: Exception) {
        }
    }

    private fun moveCursor(delta: Int) {
        if (delta == 0) return
        if (currentComposing.isNotEmpty()) {
            commitPendingComposing()
        }
        val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        val steps = kotlin.math.abs(delta).coerceAtMost(8)
        repeat(steps) {
            sendDownUpKeyEvents(keyCode)
        }
    }

    private fun deleteWordBackward() {
        if (currentComposing.isNotEmpty() && repository.isMozcInitialized) {
            repository.mozcBackend.reset()
            currentComposing = ""
            currentCandidates = emptyList()
            candidateIndex = 0
            candidateExpanded = false
            isZeroQueryMode = false
            spaceConverted = false
            currentInputConnection?.setComposingText("", 1)
            refreshCandidateBar()
            refreshCandidateOverlay()
            return
        }
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            ic.deleteSurroundingText(1, 0)
            return
        }
        var end = before.length
        while (end > 0 && before[end - 1].isWhitespace()) end--
        var start = end
        while (start > 0) {
            val c = before[start - 1]
            if (c.isWhitespace() || c in "、。.,!?！？\n\r") break
            start--
        }
        val delLen = (before.length - start).coerceAtLeast(1)
        ic.deleteSurroundingText(delLen, 0)
    }

    private fun performUndo() {
        val len = undoTracker.popLastLength() ?: return
        try {
            currentInputConnection?.deleteSurroundingText(len, 0)
            toolbarView?.setUndoEnabled(undoTracker.canUndo())
        } catch (_: Exception) {
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
