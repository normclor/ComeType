package com.antigravity.ime.light

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout

/**
 * Light Edition Auto-Input Keyboard:
 * Automatically commits a configured fixed message or random candidate message
 * as soon as the keyboard opens (onStartInputView, !restarting, non-password field).
 * Tapping anywhere on the 5x9 grid re-triggers the auto-input message on demand.
 */
class LightAutoInputMethodService : InputMethodService() {

    private lateinit var prefs: LightPrefs
    private val mainHandler = Handler(Looper.getMainLooper())
    private var snapshot: LightSnapshot = LightSnapshot(
        activeText = "",
        isDarkTheme = true,
        heightPortraitDp = 250,
        heightLandscapeDp = 170,
        bottomOffsetDp = 8,
        perKeyTexts = emptyList()
    )
    private var rootLayout: LinearLayout? = null
    private var gridView: LightGridView? = null
    private var bottomSpacerView: View? = null
    private var lastNavBarBottomPx: Int = 0
    private var lastConfigModified: Long = -1L
    private var lastAutoChosen: String? = null
    private var currentImeOptions: Int = 0
    private var currentHostPackage: String = ""
    private var lastRecordedPkg: String = ""
    private var pendingAutoSend: Runnable? = null
    @Volatile
    private var committedInCurrentInput: Boolean = false

    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadSnapshot()
        }
    }

    override fun onCreate() {
        Trace.beginSection("LightAutoIME.onCreate")
        try {
            setTheme(R.style.NoAnimInputMethodTheme)
            super.onCreate()
            prefs = LightPrefs(this)
            snapshot = prefs.snapshot()
            lastConfigModified = prefs.configLastModified()
            val filter = IntentFilter(LightPrefs.ACTION_CONFIG_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(configReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(configReceiver, filter)
            }
            disableWindowAnimations()
        } finally {
            Trace.endSection()
        }
    }

    override fun onDestroy() {
        cancelPendingAutoSend()
        try {
            unregisterReceiver(configReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onEvaluateInputViewShown(): Boolean {
        if (snapshot.autoReduceKeyboardRender) return false
        return super.onEvaluateInputViewShown()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        committedInCurrentInput = false
        currentImeOptions = attribute?.imeOptions ?: 0
        recordHostPackage(attribute?.packageName)
        if (!restarting && attribute != null && attribute.inputType != 0) {
            triggerAutoCommit(isRestarting = false, isPassword = isPasswordInput(attribute.inputType))
        }
        mainHandler.post {
            val mod = prefs.configLastModified()
            if (mod != lastConfigModified) {
                lastConfigModified = mod
                reloadSnapshot()
            }
        }
    }

    override fun onCreateInputView(): View {
        if (snapshot.autoReduceKeyboardRender) {
            rootLayout = null
            gridView = null
            bottomSpacerView = null
            return View(this).apply {
                layoutParams = ViewGroup.LayoutParams(0, 0)
                visibility = View.GONE
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutTransition = null
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }
        val view = LightGridView(this) {
            triggerAutoCommit(isRestarting = false, isPassword = false)
        }
        val spacer = View(this).apply {
            isSoundEffectsEnabled = false
            isHapticFeedbackEnabled = false
        }
        root.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(spacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)))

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

        rootLayout = root
        gridView = view
        bottomSpacerView = spacer
        disableWindowAnimations()
        applyCurrentSnapshot()
        root.requestApplyInsets()
        return root
    }

    override fun onWindowShown() {
        super.onWindowShown()
        disableWindowAnimations()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        Trace.beginSection("LightAutoIME.onStartInputView")
        try {
            super.onStartInputView(info, restarting)
            currentImeOptions = info?.imeOptions ?: currentImeOptions
            recordHostPackage(info?.packageName)
            if (snapshot.autoReduceKeyboardRender) {
                if (!committedInCurrentInput) {
                    triggerAutoCommit(isRestarting = restarting, isPassword = isPasswordInput(info?.inputType ?: 0))
                }
                return
            }
            disableWindowAnimations()
            if (!committedInCurrentInput) {
                triggerAutoCommit(isRestarting = restarting, isPassword = isPasswordInput(info?.inputType ?: 0))
            }
            mainHandler.post {
                val mod = prefs.configLastModified()
                if (mod != lastConfigModified) {
                    lastConfigModified = mod
                    reloadSnapshot()
                }
                if (lastNavBarBottomPx == 0) {
                    rootLayout?.requestApplyInsets()
                }
            }
        } finally {
            Trace.endSection()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyCurrentSnapshot()
        rootLayout?.requestApplyInsets()
    }

    private fun triggerAutoCommit(isRestarting: Boolean, isPassword: Boolean) {
        val text = AutoInputResolver.resolveAutoText(
            isRestarting = isRestarting,
            isPasswordField = isPassword,
            randomMode = snapshot.autoInputRandomMode,
            fixedText = snapshot.activeText,
            randomCandidates = snapshot.autoRandomCandidates,
            lastChosen = lastAutoChosen
        ) ?: return
        committedInCurrentInput = true
        lastAutoChosen = text
        currentInputConnection?.commitText(text, 1)
        scheduleAutoSendIfEnabled(isPassword)
    }

    private fun cancelPendingAutoSend() {
        pendingAutoSend?.let { mainHandler.removeCallbacks(it) }
        pendingAutoSend = null
    }

    private fun recordHostPackage(pkg: String?) {
        val clean = pkg?.trim().orEmpty()
        if (clean.isNotEmpty()) currentHostPackage = clean
        if (clean.isNotEmpty() && clean != packageName && clean != lastRecordedPkg) {
            lastRecordedPkg = clean
            mainHandler.post {
                prefs.setLastAutoPackageName(clean)
            }
        }
    }

    private fun scheduleAutoSendIfEnabled(isPassword: Boolean) {
        cancelPendingAutoSend()
        if (isPassword) return
        if (!AutoSendAppFilter.shouldAutoSend(
                autoSendEnabled = snapshot.autoSendEnabled,
                mode = snapshot.autoSendFilterMode,
                packages = snapshot.autoSendFilterPackages.toSet(),
                currentPackageName = currentHostPackage
            )
        ) {
            return
        }
        val delay = snapshot.autoSendDelayMs.coerceIn(0, 1000)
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

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelPendingAutoSend()
        super.onFinishInputView(finishingInput)
    }

    private fun isPasswordInput(inputType: Int): Boolean {
        val klass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return (klass == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )) || (klass == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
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

    private fun reloadSnapshot() {
        val prevReduced = snapshot.autoReduceKeyboardRender
        lastConfigModified = prefs.configLastModified()
        snapshot = prefs.snapshot()
        if (prevReduced != snapshot.autoReduceKeyboardRender) {
            updateInputViewShown()
            setInputView(onCreateInputView())
        } else {
            applyCurrentSnapshot()
        }
    }

    private fun applyCurrentSnapshot() {
        if (snapshot.autoReduceKeyboardRender) return
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        gridView?.applySnapshot(snapshot, isLandscape)
        val bgColor = if (snapshot.isDarkTheme) Color.BLACK else Color.WHITE
        rootLayout?.setBackgroundColor(bgColor)
        bottomSpacerView?.setBackgroundColor(bgColor)
        updateBottomSpacerHeight()
    }

    private fun updateBottomSpacerHeight() {
        val spacer = bottomSpacerView ?: return
        val effectiveNav = if (lastNavBarBottomPx > 0) lastNavBarBottomPx else dp(48)
        val totalPx = effectiveNav + dp(snapshot.bottomOffsetDp)
        val lp = spacer.layoutParams ?: LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, totalPx)
        if (lp.height != totalPx) {
            lp.height = totalPx
            spacer.layoutParams = lp
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
}
