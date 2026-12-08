package com.antigravity.ime.light

import java.util.concurrent.ThreadLocalRandom

/**
 * Resolves the message to auto-commit when the Auto-Input keyboard opens.
 */
object AutoInputResolver {
    fun resolveAutoText(
        isRestarting: Boolean,
        isPasswordField: Boolean,
        randomMode: Boolean,
        fixedText: String,
        randomCandidates: List<String>,
        lastChosen: String?
    ): String? {
        if (isRestarting || isPasswordField) return null
        if (!randomMode) {
            return fixedText.ifEmpty { null }
        }
        val nonEmpty = randomCandidates.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return null
        if (nonEmpty.size == 1) return nonEmpty[0]
        val rng = ThreadLocalRandom.current()
        val first = nonEmpty[rng.nextInt(nonEmpty.size)]
        if (lastChosen == null || first != lastChosen) return first
        val filtered = nonEmpty.filter { it != lastChosen }
        return if (filtered.isEmpty()) first else filtered[rng.nextInt(filtered.size)]
    }
}
