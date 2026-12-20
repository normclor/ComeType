package com.antigravity.ime.normal.ui.keyboard

import kotlin.math.abs

/**
 * Pure Kotlin 4x5 Japanese 12-key flick layout & helper logic.
 * Direction index order in [chars]: 0=center, 1=left, 2=up, 3=right, 4=down.
 */
object Flick12KeyLayout {

    const val ROWS = 4
    const val COLS = 5

    enum class KeyType {
        FLICK_KANA,
        FUNCTION
    }

    enum class FnAction {
        NONE,
        BACKSPACE,
        SPACE,
        ENTER,
        CURSOR_LEFT,
        CURSOR_RIGHT,
        DAKUTEN_SMALL,
        TOGGLE_LANG,
        SWITCH_TO_QWERTY,
        SWITCH_TO_SYMBOL
    }

    data class KeyDef(
        val label: String,
        val type: KeyType,
        val chars: List<String> = emptyList(),
        val fnAction: FnAction = FnAction.NONE,
        val isAccent: Boolean = false
    )

    val GRID: List<List<KeyDef>> = listOf(
        // Row 0
        listOf(
            KeyDef("←", KeyType.FUNCTION, fnAction = FnAction.CURSOR_LEFT),
            KeyDef("あ", KeyType.FLICK_KANA, listOf("あ", "い", "う", "え", "お")),
            KeyDef("か", KeyType.FLICK_KANA, listOf("か", "き", "く", "け", "こ")),
            KeyDef("さ", KeyType.FLICK_KANA, listOf("さ", "し", "す", "せ", "そ")),
            KeyDef("⌫", KeyType.FUNCTION, fnAction = FnAction.BACKSPACE)
        ),
        // Row 1
        listOf(
            KeyDef("→", KeyType.FUNCTION, fnAction = FnAction.CURSOR_RIGHT),
            KeyDef("た", KeyType.FLICK_KANA, listOf("た", "ち", "つ", "て", "と")),
            KeyDef("な", KeyType.FLICK_KANA, listOf("な", "に", "ぬ", "ね", "の")),
            KeyDef("は", KeyType.FLICK_KANA, listOf("は", "ひ", "ふ", "へ", "ほ")),
            KeyDef("空白", KeyType.FUNCTION, fnAction = FnAction.SPACE)
        ),
        // Row 2
        listOf(
            KeyDef("あ/A", KeyType.FUNCTION, fnAction = FnAction.TOGGLE_LANG),
            KeyDef("ま", KeyType.FLICK_KANA, listOf("ま", "み", "む", "め", "も")),
            KeyDef("や", KeyType.FLICK_KANA, listOf("や", "（", "ゆ", "）", "よ")),
            KeyDef("ら", KeyType.FLICK_KANA, listOf("ら", "り", "る", "れ", "ろ")),
            KeyDef("記号", KeyType.FUNCTION, fnAction = FnAction.SWITCH_TO_SYMBOL)
        ),
        // Row 3
        listOf(
            KeyDef("QW", KeyType.FUNCTION, fnAction = FnAction.SWITCH_TO_QWERTY),
            KeyDef("゛゜小", KeyType.FUNCTION, fnAction = FnAction.DAKUTEN_SMALL),
            KeyDef("わ", KeyType.FLICK_KANA, listOf("わ", "を", "ん", "ー", "〜")),
            KeyDef("、。", KeyType.FLICK_KANA, listOf("、", "。", "？", "！", "…")),
            KeyDef("↵", KeyType.FUNCTION, fnAction = FnAction.ENTER, isAccent = true)
        )
    )

    fun resolveKey(x: Float, y: Float, width: Int, height: Int): KeyDef? {
        if (width <= 0 || height <= 0) return null
        val r = ((y.coerceIn(0f, (height - 1).toFloat()) / height) * ROWS).toInt().coerceIn(0, ROWS - 1)
        val c = ((x.coerceIn(0f, (width - 1).toFloat()) / width) * COLS).toInt().coerceIn(0, COLS - 1)
        return GRID[r][c]
    }

    /**
     * Returns flick direction index: 0=center, 1=left, 2=up, 3=right, 4=down.
     */
    fun resolveFlickDirection(dx: Float, dy: Float, thresholdPx: Float): Int {
        if (abs(dx) < thresholdPx && abs(dy) < thresholdPx) return 0
        return if (abs(dx) >= abs(dy)) {
            if (dx < 0f) 1 else 3
        } else {
            if (dy < 0f) 2 else 4
        }
    }

    fun resolveFlickChar(chars: List<String>, dx: Float, dy: Float, thresholdPx: Float): String {
        if (chars.isEmpty()) return ""
        val dir = resolveFlickDirection(dx, dy, thresholdPx)
        return chars.getOrElse(dir) { chars[0] }
    }

    private val CYCLES: List<String> = listOf(
        "あぁ", "いぃ", "うぅゔ", "えぇ", "おぉ",
        "かが", "きぎ", "くぐ", "けげ", "こご",
        "さざ", "しじ", "すず", "せぜ", "そぞ",
        "ただ", "ちぢ", "つっづ", "てで", "とど",
        "はばぱ", "ひびぴ", "ふぶぷ", "へべぺ", "ほぼぽ",
        "やゃ", "ゆゅ", "よょ", "わゎ"
    )

    private val CYCLE_MAP: Map<Char, Char> = buildMap {
        for (cycle in CYCLES) {
            for (i in cycle.indices) {
                put(cycle[i], cycle[(i + 1) % cycle.length])
            }
        }
    }

    fun cycleDakutenSmall(ch: Char): Char? = CYCLE_MAP[ch]
}
