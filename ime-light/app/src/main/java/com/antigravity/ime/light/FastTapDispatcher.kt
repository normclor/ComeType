package com.antigravity.ime.light

/**
 * Pure Kotlin touch-to-commit dispatcher.
 * Processes only ACTION_DOWN (0) and ACTION_POINTER_DOWN (5) for multi-touch ultra-low latency.
 * Completely ignores ACTION_MOVE, ACTION_UP, and ACTION_CANCEL.
 */
object FastTapDispatcher {
    const val ACTION_DOWN = 0
    const val ACTION_POINTER_DOWN = 5

    fun resolveTextForCell(
        cellIndex: Int,
        defaultText: String,
        perKeyTexts: List<String> = emptyList()
    ): String {
        val custom = perKeyTexts.getOrNull(cellIndex)
        return if (!custom.isNullOrEmpty()) custom else defaultText
    }

    fun handleTouch(
        actionMasked: Int,
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        activeText: String,
        perKeyTexts: List<String> = emptyList(),
        commitCallback: (String) -> Unit
    ): Boolean {
        if (actionMasked != ACTION_DOWN && actionMasked != ACTION_POINTER_DOWN) {
            return false
        }
        val cell = GridHitTester.resolveCell(x, y, width, height)
        if (cell < 0) return false
        val resolved = resolveTextForCell(cell, activeText, perKeyTexts)
        if (resolved.isNotEmpty()) {
            commitCallback(resolved)
        }
        return true
    }
}
