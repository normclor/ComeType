package com.antigravity.ime.normal.core

import android.view.inputmethod.EditorInfo

sealed class EnterDecision {
    data object CommitComposingOnly : EnterDecision()
    data class PerformSearchAction(val actionId: Int) : EnterDecision()
    data class CommitSpecialNewline(val newlineText: String) : EnterDecision()
}

/**
 * Prevents accidental message sending in chat/SNS apps.
 * - If composing text exists: commits composing text only.
 * - Else if allowSearchAction == true and field is explicitly SEARCH or GO (with NO_ENTER_ACTION unset): executes action.
 * - Otherwise: ALWAYS emits the configured special newline via commitText() (never sends KEYCODE_ENTER or SEND/DONE).
 */
object EnterActionHandler {
    fun decide(
        hasComposingText: Boolean,
        imeOptions: Int,
        allowSearchAction: Boolean,
        specialNewline: String
    ): EnterDecision {
        if (hasComposingText) {
            return EnterDecision.CommitComposingOnly
        }
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        if (allowSearchAction && !noEnterAction &&
            (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_GO)
        ) {
            return EnterDecision.PerformSearchAction(action)
        }
        return EnterDecision.CommitSpecialNewline(
            SpecialCharConfig.sanitizeNewlineSequence(specialNewline)
        )
    }
}
