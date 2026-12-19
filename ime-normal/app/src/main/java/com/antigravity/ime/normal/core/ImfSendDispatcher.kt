package com.antigravity.ime.normal.core

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection

/**
 * Dispatches send signals exclusively via Android IMF (InputConnection).
 * Prefers EditorInfo action (SEND / GO / SEARCH / DONE / NEXT) when available,
 * and falls back to KeyEvent.KEYCODE_ENTER over InputConnection.sendKeyEvent.
 */
object ImfSendDispatcher {

    fun resolveSendAction(imeOptions: Int): Int {
        val noEnterAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        if (!noEnterAction && (
                action == EditorInfo.IME_ACTION_SEND ||
                    action == EditorInfo.IME_ACTION_GO ||
                    action == EditorInfo.IME_ACTION_SEARCH ||
                    action == EditorInfo.IME_ACTION_DONE ||
                    action == EditorInfo.IME_ACTION_NEXT
                )
        ) {
            return action
        }
        return EditorInfo.IME_ACTION_SEND
    }

    fun dispatchSend(ic: InputConnection?, imeOptions: Int): Boolean {
        if (ic == null) return false
        val action = resolveSendAction(imeOptions)
        try {
            if (ic.performEditorAction(action)) return true
        } catch (_: Exception) {
        }
        return try {
            val down = ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            val up = ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            down || up
        } catch (_: Exception) {
            false
        }
    }
}
