package com.antigravity.ime.light

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Trace
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout

/**
 * Light Edition InputMethodService:
 * - Isolated from :settings process to keep PSS tiny and resident.
 * - Zero toolbar, zero dictionary, zero conversion, zero animation.
 * - Direct commitText on ACTION_DOWN / ACTION_POINTER_DOWN.
 */
class LightInputMethodService : InputMethodService() {

    private lateinit var prefs: LightPrefs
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

    private val configReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            reloadSnapshot()
        }
    }

    override fun onCreate() {
        Trace.beginSection("LightIME.onCreate")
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
        try {
            unregisterReceiver(configReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Core 5x9 grid & snapshot are kept resident; nothing heavy to release.
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        Trace.beginSection("LightIME.onCreateInputView")
        try {
            val root = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutTransition = null
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
            }

            val view = LightGridView(this) { text ->
                currentInputConnection?.commitText(text, 1)
            }
            val spacer = View(this).apply {
                isSoundEffectsEnabled = false
                isHapticFeedbackEnabled = false
            }

            root.addView(
                view,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            root.addView(
                spacer,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56))
            )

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

            rootLayout = root
            gridView = view
            bottomSpacerView = spacer
            disableWindowAnimations()
            applyCurrentSnapshot()
            root.requestApplyInsets()
            return root
        } finally {
            Trace.endSection()
        }
    }

    override fun onWindowShown() {
        super.onWindowShown()
        disableWindowAnimations()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        Trace.beginSection("LightIME.onStartInputView")
        try {
            super.onStartInputView(info, restarting)
            disableWindowAnimations()
            val mod = prefs.configLastModified()
            if (mod != lastConfigModified) {
                lastConfigModified = mod
                reloadSnapshot()
            }
            if (lastNavBarBottomPx == 0) {
                rootLayout?.requestApplyInsets()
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
        lastConfigModified = prefs.configLastModified()
        snapshot = prefs.snapshot()
        applyCurrentSnapshot()
    }

    private fun applyCurrentSnapshot() {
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
