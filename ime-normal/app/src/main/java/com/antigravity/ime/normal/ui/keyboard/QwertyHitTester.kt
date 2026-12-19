package com.antigravity.ime.normal.ui.keyboard

/**
 * Pure Kotlin layout & O(1) hit-tester for the 4-row QWERTY / ?123 / =\< Canvas keyboard.
 * Zero View inflation, zero Measure/Layout overhead per key.
 */
object QwertyHitTester {

    enum class KeyAction {
        CHAR,
        SYMBOL,
        SHIFT,
        TO_SYMBOL_LAYER,
        TO_SYMBOL_PAGE2,
        TO_SYMBOL_PAGE1,
        TO_ALPHA_LAYER,
        BACKSPACE,
        SPACE,
        ENTER
    }

    data class KeyDef(
        val label: String,
        val action: KeyAction,
        val charCode: Char = '\u0000',
        val weight: Float = 1f,
        val isFunction: Boolean = false,
        val isAccent: Boolean = false
    )

    fun buildRows(
        isJapanese: Boolean,
        isSymbolLayer: Boolean,
        isShifted: Boolean,
        symbolPage: Int = 0,
        isCapsLocked: Boolean = false
    ): List<List<KeyDef>> {
        val comma = if (isJapanese) "、" else ","
        val period = if (isJapanese) "。" else "."

        if (isSymbolLayer) {
            if (symbolPage == 1) {
                return listOf(
                    listOf("「", "」", "『", "』", "【", "】", "（", "）", "・", "ー").map {
                        KeyDef(it, KeyAction.SYMBOL, weight = 1f)
                    },
                    listOf("=", "<", ">", "{", "}", "[", "]", "\\", "|", "^").map {
                        KeyDef(it, KeyAction.SYMBOL, weight = 1f)
                    },
                    buildList {
                        add(KeyDef("123", KeyAction.TO_SYMBOL_PAGE1, weight = 1.2f, isFunction = true))
                        listOf("%", "¥", "€", "£", "°", "…", "♪", "★").forEach {
                            add(KeyDef(it, KeyAction.SYMBOL, weight = 1f))
                        }
                        add(KeyDef("⌫", KeyAction.BACKSPACE, weight = 1.3f, isFunction = true))
                    },
                    listOf(
                        KeyDef("ABC", KeyAction.TO_ALPHA_LAYER, weight = 1.5f, isFunction = true),
                        KeyDef(comma, KeyAction.SYMBOL, weight = 1.0f),
                        KeyDef("Space", KeyAction.SPACE, weight = 4.5f),
                        KeyDef(period, KeyAction.SYMBOL, weight = 1.0f),
                        KeyDef("↵", KeyAction.ENTER, weight = 2.0f, isAccent = true)
                    )
                )
            }
            return listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map {
                    KeyDef(it, KeyAction.SYMBOL, weight = 1f)
                },
                listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/").map {
                    KeyDef(it, KeyAction.SYMBOL, weight = 1f)
                },
                buildList {
                    add(KeyDef("=\\<", KeyAction.TO_SYMBOL_PAGE2, weight = 1.2f, isFunction = true))
                    listOf("*", "\"", "'", ":", ";", "!", "?", "~").forEach {
                        add(KeyDef(it, KeyAction.SYMBOL, weight = 1f))
                    }
                    add(KeyDef("⌫", KeyAction.BACKSPACE, weight = 1.3f, isFunction = true))
                },
                listOf(
                    KeyDef("ABC", KeyAction.TO_ALPHA_LAYER, weight = 1.5f, isFunction = true),
                    KeyDef(comma, KeyAction.SYMBOL, weight = 1.0f),
                    KeyDef("Space", KeyAction.SPACE, weight = 4.5f),
                    KeyDef(period, KeyAction.SYMBOL, weight = 1.0f),
                    KeyDef("↵", KeyAction.ENTER, weight = 2.0f, isAccent = true)
                )
            )
        }

        val upper = (isShifted || isCapsLocked) && !isJapanese
        fun c(raw: String): KeyDef {
            val ch = if (upper) raw[0].uppercaseChar() else raw[0]
            return KeyDef(ch.toString(), KeyAction.CHAR, charCode = ch, weight = 1f)
        }

        val shiftLabel = when {
            isCapsLocked && !isJapanese -> "⇪"
            isShifted -> "⬆"
            else -> "⇧"
        }

        return listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p").map { c(it) },
            buildList {
                listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").forEach { add(c(it)) }
                if (isJapanese) {
                    add(KeyDef("ー", KeyAction.CHAR, charCode = '-', weight = 1f))
                } else {
                    add(KeyDef("-", KeyAction.CHAR, charCode = '-', weight = 1f))
                }
            },
            buildList {
                add(KeyDef(shiftLabel, KeyAction.SHIFT, weight = 1.4f, isFunction = true))
                listOf("z", "x", "c", "v", "b", "n", "m").forEach { add(c(it)) }
                add(KeyDef("⌫", KeyAction.BACKSPACE, weight = 1.6f, isFunction = true))
            },
            listOf(
                KeyDef("?123", KeyAction.TO_SYMBOL_LAYER, weight = 1.5f, isFunction = true),
                KeyDef(comma, KeyAction.SYMBOL, weight = 1.0f),
                KeyDef("Space", KeyAction.SPACE, weight = 4.5f),
                KeyDef(period, KeyAction.SYMBOL, weight = 1.0f),
                KeyDef("↵", KeyAction.ENTER, weight = 2.0f, isAccent = true)
            )
        )
    }

    /**
     * Resolves a touch coordinate (x, y) into a KeyDef inside the 4-row layout.
     */
    fun resolveKey(x: Float, y: Float, width: Int, height: Int, rows: List<List<KeyDef>>): KeyDef? {
        if (width <= 0 || height <= 0 || rows.isEmpty()) return null
        val clampedY = y.coerceIn(0f, (height - 1).coerceAtLeast(0).toFloat())
        val rowIdx = ((clampedY / height.toFloat()) * rows.size).toInt().coerceIn(0, rows.size - 1)
        val row = rows[rowIdx]
        if (row.isEmpty()) return null

        val clampedX = x.coerceIn(0f, (width - 1).coerceAtLeast(0).toFloat())
        var totalWeight = 0f
        for (k in row) totalWeight += k.weight
        if (totalWeight <= 0f) return row.first()

        val normX = (clampedX / width.toFloat()) * totalWeight
        var acc = 0f
        for (k in row) {
            acc += k.weight
            if (normX <= acc) return k
        }
        return row.last()
    }
}
