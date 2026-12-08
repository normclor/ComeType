package com.antigravity.ime.normal.mozc

import com.antigravity.ime.normal.data.CustomDictEntryEntity
import java.io.File
import java.util.Locale

data class MozcCompositionState(
    val composingDisplay: String,
    val candidates: List<String>
)

interface MozcBackend {
    fun init(historyFile: File)
    fun setJapaneseMode(isJapanese: Boolean)
    fun setLearningEnabled(enabled: Boolean)
    fun clearHistory()
    fun reloadUserDictionary(entries: List<CustomDictEntryEntity>)
    fun inputChar(ch: Char): MozcCompositionState
    fun backspace(): MozcCompositionState
    fun commitCandidate(index: Int): String
    fun commitRawComposing(): String
    fun reset()
}

/**
 * Production Android backend backed by C++ JNI libmozc_jni.so.
 */
class NativeMozcBackend : MozcBackend {
    companion object {
        init {
            System.loadLibrary("mozc_jni")
        }

        private fun parseArray(arr: Array<String>): MozcCompositionState {
            if (arr.isEmpty()) return MozcCompositionState("", emptyList())
            val composing = arr[0]
            val cands = if (arr.size > 1) arr.slice(1 until arr.size) else emptyList()
            return MozcCompositionState(composing, cands)
        }
    }

    private external fun nativeInit(historyPath: String)
    private external fun nativeSetJapaneseMode(isJapanese: Boolean)
    private external fun nativeSetLearningEnabled(enabled: Boolean)
    private external fun nativeClearHistory()
    private external fun nativeReloadUserDictionary(
        readings: Array<String>,
        words: Array<String>,
        poses: Array<String>
    )
    private external fun nativeInputChar(ch: Char): Array<String>
    private external fun nativeBackspace(): Array<String>
    private external fun nativeCommitCandidate(index: Int): String
    private external fun nativeCommitRawComposing(): String
    private external fun nativeReset()

    override fun init(historyFile: File) {
        nativeInit(historyFile.absolutePath)
    }

    override fun setJapaneseMode(isJapanese: Boolean) {
        nativeSetJapaneseMode(isJapanese)
    }

    override fun setLearningEnabled(enabled: Boolean) {
        nativeSetLearningEnabled(enabled)
    }

    override fun clearHistory() {
        nativeClearHistory()
    }

    override fun reloadUserDictionary(entries: List<CustomDictEntryEntity>) {
        val r = Array(entries.size) { entries[it].reading }
        val w = Array(entries.size) { entries[it].word }
        val p = Array(entries.size) { entries[it].pos }
        nativeReloadUserDictionary(r, w, p)
    }

    override fun inputChar(ch: Char): MozcCompositionState = parseArray(nativeInputChar(ch))

    override fun backspace(): MozcCompositionState = parseArray(nativeBackspace())

    override fun commitCandidate(index: Int): String = nativeCommitCandidate(index)

    override fun commitRawComposing(): String = nativeCommitRawComposing()

    override fun reset() {
        nativeReset()
    }
}

/**
 * Pure-Kotlin JVM mirror of mozc_core_engine.cpp for local JVM unit testing
 * (where Android ELF libmozc_jni.so cannot be loaded on the host OS).
 */
class JvmMozcBackend : MozcBackend {
    private var japaneseMode = true
    private var learningEnabled = true
    private val committedHiragana = StringBuilder()
    private val pendingRomaji = StringBuilder()
    private val rawEnglish = StringBuilder()
    private var userDict: List<CustomDictEntryEntity> = emptyList()
    private val historyBoost = HashMap<String, Int>()

    private val romajiMap = mapOf(
        "ltsu" to "っ", "xtsu" to "っ",
        "kya" to "きゃ", "kyu" to "きゅ", "kyo" to "きょ",
        "sha" to "しゃ", "shu" to "しゅ", "sho" to "しょ",
        "sya" to "しゃ", "syu" to "しゅ", "syo" to "しょ",
        "shi" to "し", "cha" to "ちゃ", "chu" to "ちゅ", "cho" to "ちょ",
        "tya" to "ちゃ", "tyu" to "ちゅ", "tyo" to "ちょ",
        "chi" to "ち", "tsu" to "つ", "ja" to "じゃ", "ju" to "じゅ", "jo" to "じょ",
        "nya" to "にゃ", "nyu" to "にゅ", "nyo" to "にょ",
        "xtu" to "っ", "ltu" to "っ",
        "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
        "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
        "sa" to "さ", "si" to "し", "su" to "す", "se" to "せ", "so" to "そ",
        "za" to "ざ", "zi" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ", "ji" to "じ",
        "ta" to "た", "ti" to "ち", "tu" to "つ", "te" to "て", "to" to "と",
        "da" to "だ", "di" to "ぢ", "du" to "づ", "de" to "で", "do" to "ど",
        "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
        "nn" to "ん", "n'" to "ん",
        "ha" to "は", "hi" to "ひ", "hu" to "ふ", "fu" to "ふ", "he" to "へ", "ho" to "ほ",
        "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
        "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
        "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
        "ya" to "や", "yu" to "ゆ", "yo" to "よ",
        "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
        "wa" to "わ", "wo" to "を",
        "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
        "-" to "ー"
    )

    private val systemJp = listOf(
        "きょう" to "今日", "きょう" to "京",
        "かんじ" to "漢字", "かんじ" to "感じ",
        "やった" to "やった", "わこつ" to "わこつ",
        "たてがき" to "縦書き", "おはよう" to "おはようございます"
    )

    private val systemEn = listOf("hello", "help", "hero", "here", "iriam", "input", "keyboard")

    override fun init(historyFile: File) {}
    override fun setJapaneseMode(isJapanese: Boolean) { japaneseMode = isJapanese }
    override fun setLearningEnabled(enabled: Boolean) { learningEnabled = enabled }
    override fun clearHistory() { historyBoost.clear() }
    override fun reloadUserDictionary(entries: List<CustomDictEntryEntity>) { userDict = entries }

    override fun inputChar(ch: Char): MozcCompositionState {
        if (japaneseMode) processRomaji(ch) else rawEnglish.append(ch)
        return state()
    }

    override fun backspace(): MozcCompositionState {
        if (japaneseMode) {
            if (pendingRomaji.isNotEmpty()) pendingRomaji.deleteCharAt(pendingRomaji.length - 1)
            else if (committedHiragana.isNotEmpty()) committedHiragana.deleteCharAt(committedHiragana.length - 1)
        } else if (rawEnglish.isNotEmpty()) {
            rawEnglish.deleteCharAt(rawEnglish.length - 1)
        }
        return state()
    }

    override fun commitCandidate(index: Int): String {
        val st = state()
        val chosen = st.candidates.getOrElse(index) { st.composingDisplay }
        val key = if (japaneseMode) committedHiragana.toString() + (if (pendingRomaji.toString() == "n") "ん" else pendingRomaji.toString())
        else rawEnglish.toString().lowercase(Locale.ROOT)
        if (learningEnabled && key.isNotEmpty() && chosen.isNotEmpty()) {
            historyBoost["$key\t$chosen"] = (historyBoost["$key\t$chosen"] ?: 0) + 1
        }
        reset()
        return chosen
    }

    override fun commitRawComposing(): String {
        val out = state().composingDisplay
        reset()
        return out
    }

    override fun reset() {
        committedHiragana.clear()
        pendingRomaji.clear()
        rawEnglish.clear()
    }

    private fun isVowel(c: Char) = c in charArrayOf('a', 'i', 'u', 'e', 'o')
    private fun isConsonant(c: Char) = c in 'a'..'z' && !isVowel(c)

    private fun processRomaji(ch: Char) {
        val lower = ch.lowercaseChar()
        if ((lower !in 'a'..'z') && lower != '-' && lower != '\'') {
            if (pendingRomaji.isNotEmpty()) {
                committedHiragana.append(if (pendingRomaji.toString() == "n") "ん" else pendingRomaji.toString())
                pendingRomaji.clear()
            }
            committedHiragana.append(ch)
            return
        }
        if (pendingRomaji.toString() == "n" && lower != 'n' && lower != 'y' && !isVowel(lower) && lower != '\'') {
            committedHiragana.append("ん")
            pendingRomaji.clear()
        }
        if (pendingRomaji.length == 1 && isConsonant(pendingRomaji[0]) && pendingRomaji[0] == lower && lower != 'n') {
            committedHiragana.append("っ")
            return
        }
        pendingRomaji.append(lower)
        val p = pendingRomaji.toString()
        val exact = romajiMap[p]
        if (exact != null) {
            committedHiragana.append(exact)
            pendingRomaji.clear()
            return
        }
        if (romajiMap.keys.none { it.startsWith(p) }) {
            val last = pendingRomaji[pendingRomaji.length - 1]
            pendingRomaji.deleteCharAt(pendingRomaji.length - 1)
            committedHiragana.append(pendingRomaji)
            pendingRomaji.clear()
            pendingRomaji.append(last)
            romajiMap[pendingRomaji.toString()]?.let {
                committedHiragana.append(it)
                pendingRomaji.clear()
            }
        }
    }

    private fun state(): MozcCompositionState {
        val display = if (japaneseMode) committedHiragana.toString() + pendingRomaji.toString() else rawEnglish.toString()
        if (display.isEmpty()) return MozcCompositionState("", emptyList())
        val key = if (japaneseMode) committedHiragana.toString() + (if (pendingRomaji.toString() == "n") "ん" else pendingRomaji.toString())
        else display.lowercase(Locale.ROOT)
        val lowerKey = key.lowercase(Locale.ROOT)

        val scored = LinkedHashMap<String, Int>()
        fun add(word: String, base: Int) {
            if (word.isEmpty() || scored.containsKey(word)) return
            val boost = if (learningEnabled) (historyBoost["$key\t$word"] ?: 0) * 500 else 0
            scored[word] = base + boost
        }

        for (e in userDict) {
            val rLow = e.reading.lowercase(Locale.ROOT)
            if (e.reading == key || rLow == lowerKey) add(e.word, 10000)
            else if (e.reading.startsWith(key) || rLow.startsWith(lowerKey)) add(e.word, 8500 - e.reading.length)
        }
        if (japaneseMode) {
            for ((r, w) in systemJp) {
                if (r == key) add(w, 7000)
                else if (r.startsWith(key)) add(w, 5000 - r.length)
            }
            add(key, 3000)
            val kata = buildString {
                for (c in key) append(if (c in '\u3041'..'\u3096') (c.code + 0x60).toChar() else c)
            }
            if (kata != key) add(kata, 2500)
        } else {
            add(display, 7500)
            for (w in systemEn) {
                if (w.equals(display, ignoreCase = true)) add(w, 7000)
                else if (w.startsWith(lowerKey)) add(w, 5500 - w.length)
            }
        }
        val cands = scored.entries.sortedByDescending { it.value }.map { it.key }.take(30)
        return MozcCompositionState(display, cands)
    }
}
