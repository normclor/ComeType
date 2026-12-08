package com.antigravity.ime.normal.core

/**
 * Special forced-linebreak and special-whitespace configuration compliant with
 * https://tools.unl-web.org/vertical-name (vertical-name.js).
 *
 * CRITICAL RULE: Standard '\n' (U+000A) and '\r' (U+000D) are NEVER used or emitted
 * as linebreak sequences.
 */
object SpecialCharConfig {

    enum class NewlinePreset(val id: String, val label: String, val sequence: String) {
        U2029("u2029", "U+2029 (段落区切り / 推奨デフォルト)", "\u2029"),
        U2028("u2028", "U+2028 (行区切り)", "\u2028"),
        PREFIX_U2029("prefix_u2029", "␣+U+200C+U+2029 (先頭ズレ防止改行)", " \u200C\u2029"),
        PREFIX_U2028("prefix_u2028", "␣+U+200C+U+2028 (先頭ズレ防止・行区切り)", " \u200C\u2028"),
        U0085("u0085", "U+0085 (Next Line)", "\u0085"),
        CUSTOM("custom", "カスタムUnicode", "\u2029");

        companion object {
            fun fromId(id: String?): NewlinePreset =
                entries.firstOrNull { it.id == id } ?: U2029
        }
    }

    enum class WhitespacePreset(
        val id: String,
        val shortTag: String,
        val label: String,
        val sequence: String
    ) {
        SPACE_ZWNJ("space_zwnj", "␣+ZWNJ", "U+0020+U+200C (ズレ防止空白)", " \u200C"),
        IDEOGRAPHIC("u3000", "全角", "U+3000 (全角スペース・縦書き列揃え)", "\u3000"),
        ZWNJ("u200c", "ZWNJ", "U+200C (ゼロ幅非接合子)", "\u200C"),
        HALF_SPACE("u0020", "半角", "U+0020 (半角スペース)", " "),
        ZWSP("u200b", "ZWSP", "U+200B (ゼロ幅スペース)", "\u200B"),
        NBSP("u00a0", "NBSP", "U+00A0 (ノーブレークスペース)", "\u00A0"),
        BRAILLE_BLANK("u2800", "点字", "U+2800 (点字空白)", "\u2800"),
        HANGUL_FILLER("u3164", "HF", "U+3164 (ハングルフィラー)", "\u3164"),
        FOUR_PER_EM("u2005", "1/4", "U+2005 (四分アキ)", "\u2005"),
        CUSTOM("custom", "ｶｽﾀﾑ", "カスタムUnicode", " \u200C");

        companion object {
            fun fromId(id: String?): WhitespacePreset =
                entries.firstOrNull { it.id == id } ?: SPACE_ZWNJ
        }
    }

    private val UNICODE_TOKEN_REGEX = Regex("""(?:U\+|\\u)([0-9A-Fa-f]{4,6})""")

    /**
     * Parses a user-entered string that may contain `U+XXXX` or `\uXXXX` tokens or raw chars.
     */
    fun parseUnicodeSpec(spec: String): String {
        if (spec.isEmpty()) return ""
        val sb = StringBuilder()
        var idx = 0
        for (match in UNICODE_TOKEN_REGEX.findAll(spec)) {
            if (match.range.first > idx) {
                sb.append(spec.substring(idx, match.range.first))
            }
            val cp = match.groupValues[1].toIntOrNull(16)
            if (cp != null && Character.isValidCodePoint(cp)) {
                sb.append(String(Character.toChars(cp)))
            }
            idx = match.range.last + 1
        }
        if (idx < spec.length) {
            sb.append(spec.substring(idx))
        }
        return sb.toString()
    }

    /**
     * Strips '\n' (U+000A) and '\r' (U+000D) so standard newline is NEVER emitted.
     * Falls back to U+2029 if the sanitized result is empty.
     */
    fun sanitizeNewlineSequence(raw: String): String {
        val cleaned = raw.replace("\n", "").replace("\r", "")
        return cleaned.ifEmpty { NewlinePreset.U2029.sequence }
    }

    fun resolveNewline(presetId: String?, customSpec: String): String {
        val preset = NewlinePreset.fromId(presetId)
        return if (preset == NewlinePreset.CUSTOM) {
            sanitizeNewlineSequence(parseUnicodeSpec(customSpec))
        } else {
            preset.sequence
        }
    }

    fun resolveWhitespace(presetId: String?, customSpec: String): String {
        val preset = WhitespacePreset.fromId(presetId)
        return if (preset == WhitespacePreset.CUSTOM) {
            val parsed = parseUnicodeSpec(customSpec)
            parsed.ifEmpty { WhitespacePreset.SPACE_ZWNJ.sequence }
        } else {
            preset.sequence
        }
    }
}
