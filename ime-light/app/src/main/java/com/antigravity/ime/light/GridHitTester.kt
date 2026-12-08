package com.antigravity.ime.light

/**
 * O(1) hit-tester for the uniform 5x9 (45-key) grid.
 * Inter-key visual gaps are absorbed into the nearest cell so there are zero dead zones.
 */
object GridHitTester {
    const val ROWS = 5
    const val COLS = 9
    const val TOTAL_CELLS = ROWS * COLS

    fun resolveCell(x: Float, y: Float, width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return -1
        val maxW = (width - 1).coerceAtLeast(0).toFloat()
        val maxH = (height - 1).coerceAtLeast(0).toFloat()
        val clampedX = x.coerceIn(0f, maxW)
        val clampedY = y.coerceIn(0f, maxH)
        val col = ((clampedX / width.toFloat()) * COLS).toInt().coerceIn(0, COLS - 1)
        val row = ((clampedY / height.toFloat()) * ROWS).toInt().coerceIn(0, ROWS - 1)
        return row * COLS + col
    }
}
