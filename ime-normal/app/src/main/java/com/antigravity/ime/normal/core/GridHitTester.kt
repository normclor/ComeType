package com.antigravity.ime.normal.core

enum class GridCellRole(val id: String, val label: String) {
    KEY1("key1", "キー1"),
    KEY2("key2", "キー2(全乱)"),
    BACKSPACE("backspace", "⌫ 削除"),
    ENTER("enter", "↵ 改行"),
    SPACE("space", "␣ 空白"),
    EMPTY("empty", "空(非表示)");

    companion object {
        fun fromId(id: String?): GridCellRole =
            entries.firstOrNull { it.id == id } ?: KEY1
    }
}

/**
 * O(1) hit-tester for a customizable grid (1..8 rows x 1..12 cols, default 5x9 = 45 keys).
 * Bottom-left cell is the default Key 2 position; all other cells default to Key 1.
 */
object GridHitTester {
    const val ROWS = 5
    const val COLS = 9
    const val TOTAL_CELLS = ROWS * COLS
    const val KEY2_INDEX = 4 * COLS + 0 // 36 (5th row, 1st column)

    const val MIN_ROWS = 1
    const val MAX_ROWS = 8
    const val MIN_COLS = 1
    const val MAX_COLS = 12
    const val MAX_TOTAL_CELLS = MAX_ROWS * MAX_COLS // 96

    fun defaultKey2Index(rows: Int, cols: Int): Int {
        val r = rows.coerceIn(MIN_ROWS, MAX_ROWS)
        val c = cols.coerceIn(MIN_COLS, MAX_COLS)
        return (r - 1) * c
    }

    fun defaultRoles(rows: Int = ROWS, cols: Int = COLS): List<GridCellRole> {
        val r = rows.coerceIn(MIN_ROWS, MAX_ROWS)
        val c = cols.coerceIn(MIN_COLS, MAX_COLS)
        val total = r * c
        val key2Idx = if (total > 1) defaultKey2Index(r, c) else -1
        return List(MAX_TOTAL_CELLS) { idx ->
            if (idx == key2Idx) GridCellRole.KEY2 else GridCellRole.KEY1
        }
    }

    fun resolveCell(
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        rows: Int = ROWS,
        cols: Int = COLS
    ): Int {
        if (width <= 0 || height <= 0) return -1
        val rCount = rows.coerceIn(MIN_ROWS, MAX_ROWS)
        val cCount = cols.coerceIn(MIN_COLS, MAX_COLS)
        val maxW = (width - 1).coerceAtLeast(0).toFloat()
        val maxH = (height - 1).coerceAtLeast(0).toFloat()
        val clampedX = x.coerceIn(0f, maxW)
        val clampedY = y.coerceIn(0f, maxH)
        val col = ((clampedX / width.toFloat()) * cCount).toInt().coerceIn(0, cCount - 1)
        val row = ((clampedY / height.toFloat()) * rCount).toInt().coerceIn(0, rCount - 1)
        return row * cCount + col
    }

    fun isKey2(cellIndex: Int): Boolean = cellIndex == KEY2_INDEX
}
