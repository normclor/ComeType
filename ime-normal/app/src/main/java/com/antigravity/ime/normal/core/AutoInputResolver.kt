package com.antigravity.ime.normal.core

/**
 * Resolves the text to auto-commit when NormalAutoInputMethodService opens.
 */
object AutoInputResolver {
    fun resolve(
        isRestarting: Boolean,
        fieldOverride: FieldOverride,
        mode: AutoInputMode,
        autoFixedText: String,
        poolFixedText: String?,
        poolSelectedRandom: List<String>,
        poolAllRandom: List<String>,
        customRandomLines: List<String>,
        avoidConsecutive: Boolean,
        lastChosen: String?
    ): String? {
        if (isRestarting || fieldOverride == FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE) {
            return null
        }
        return when (mode) {
            AutoInputMode.FIXED -> autoFixedText.ifEmpty { poolFixedText }.orEmpty().ifEmpty { null }
            AutoInputMode.SELECTED_RANDOM -> RandomSelector.select(poolSelectedRandom, avoidConsecutive, lastChosen)
            AutoInputMode.ALL_RANDOM -> RandomSelector.select(poolAllRandom, avoidConsecutive, lastChosen)
            AutoInputMode.CUSTOM_RANDOM -> {
                val nonEmpty = customRandomLines.filter { it.isNotEmpty() }
                RandomSelector.select(nonEmpty, avoidConsecutive, lastChosen)
            }
        }
    }
}
