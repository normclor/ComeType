package com.antigravity.ime.normal.core

import java.util.concurrent.ThreadLocalRandom

/**
 * O(1) random text selector for Key 1 (selected random) and Key 2 (all pool random).
 */
object RandomSelector {
    fun select(
        pool: List<String>,
        avoidConsecutive: Boolean,
        lastChosen: String?
    ): String? {
        val size = pool.size
        if (size == 0) return null
        if (size == 1) return pool[0]

        val rng = ThreadLocalRandom.current()
        if (!avoidConsecutive || lastChosen == null) {
            return pool[rng.nextInt(size)]
        }

        // Attempt fast rejection first; if pool has distinct items and collides, scan for a different one.
        val firstIdx = rng.nextInt(size)
        val first = pool[firstIdx]
        if (first != lastChosen) return first

        val candidates = pool.filter { it != lastChosen }
        return if (candidates.isEmpty()) first else candidates[rng.nextInt(candidates.size)]
    }
}
