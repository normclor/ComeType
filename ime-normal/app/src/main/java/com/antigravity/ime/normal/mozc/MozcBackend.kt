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
    fun loadSystemDictionaries(jpTsv: String, enTsv: String)
    fun loadSystemDictionariesWithFiles(baseJpTsv: String, enTsv: String, extraFilePaths: List<String>)
    fun inputChar(ch: Char): MozcCompositionState
    fun backspace(): MozcCompositionState
    fun commitCandidate(index: Int): String
    fun commitRawComposing(): String
    fun reset()
}

/**
 * Crash-safe factory returning NativeMozcBackend when JNI library loads cleanly,
 * falling back to JvmMozcBackend if native loading fails on an unsupported device.
 */
object MozcBackendFactory {
    fun create(): MozcBackend {
        return if (NativeMozcBackend.isNativeAvailable()) {
            NativeMozcBackend()
        } else {
            JvmMozcBackend()
        }
    }
}

/**
 * Production Android backend backed by C++ JNI libmozc_jni.so.
 */
class NativeMozcBackend : MozcBackend {
    companion object {
        @Volatile
        private var nativeLoaded: Boolean = false

        init {
            nativeLoaded = try {
                System.loadLibrary("mozc_jni")
                true
            } catch (_: Throwable) {
                false
            }
        }

        fun isNativeAvailable(): Boolean = nativeLoaded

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
    private external fun nativeLoadSystemDictionaries(jpTsv: String, enTsv: String)
    private external fun nativeLoadSystemDictionariesWithFiles(
        baseJpTsv: String,
        enTsv: String,
        extraPaths: Array<String>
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

    override fun loadSystemDictionaries(jpTsv: String, enTsv: String) {
        nativeLoadSystemDictionaries(jpTsv, enTsv)
    }

    override fun loadSystemDictionariesWithFiles(
        baseJpTsv: String,
        enTsv: String,
        extraFilePaths: List<String>
    ) {
        nativeLoadSystemDictionariesWithFiles(baseJpTsv, enTsv, extraFilePaths.toTypedArray())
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

    private data class JpSysEntry(val reading: String, val word: String, val cost: Int)
    private data class EnSysEntry(val word: String, val rank: Int)

    private var systemJp: List<JpSysEntry> = listOf(
        JpSysEntry("きょう", "今日", 10), JpSysEntry("きょう", "京", 30),
        JpSysEntry("かんじ", "漢字", 10), JpSysEntry("かんじ", "感じ", 20),
        JpSysEntry("やった", "やった", 10), JpSysEntry("わこつ", "わこつ", 10),
        JpSysEntry("たてがき", "縦書き", 10), JpSysEntry("おはよう", "おはようございます", 10)
    ).sortedWith(compareBy<JpSysEntry> { it.reading }.thenBy { it.cost })

    private var systemEn: List<EnSysEntry> = listOf(
        "hello", "help", "hero", "here", "iriam", "input", "keyboard"
    ).mapIndexed { idx, w -> EnSysEntry(w, idx + 1) }.sortedBy { it.word }

    override fun init(historyFile: File) {}
    override fun setJapaneseMode(isJapanese: Boolean) { japaneseMode = isJapanese }
    override fun setLearningEnabled(enabled: Boolean) { learningEnabled = enabled }
    override fun clearHistory() { historyBoost.clear() }
    override fun reloadUserDictionary(entries: List<CustomDictEntryEntity>) { userDict = entries }

    override fun loadSystemDictionaries(jpTsv: String, enTsv: String) {
        loadSystemDictionariesWithFiles(jpTsv, enTsv, emptyList())
    }

    override fun loadSystemDictionariesWithFiles(
        baseJpTsv: String,
        enTsv: String,
        extraFilePaths: List<String>
    ) {
        val jpMap = LinkedHashMap<Pair<String, String>, Int>()
        for (e in systemJp) {
            jpMap[e.reading to e.word] = e.cost
        }
        fun parseJpStream(seq: Sequence<String>) {
            for (raw in seq) {
                val line = raw.trimEnd('\r')
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split('\t')
                if (parts.size < 2) continue
                val r = parts[0]
                val w = parts[1]
                val c = parts.getOrNull(2)?.toIntOrNull() ?: 3000
                if (r.isNotEmpty() && w.isNotEmpty()) {
                    val k = r to w
                    val prev = jpMap[k]
                    if (prev == null || c < prev) jpMap[k] = c
                }
            }
        }
        if (baseJpTsv.isNotEmpty()) {
            parseJpStream(baseJpTsv.lineSequence())
        }
        for (path in extraFilePaths) {
            val f = File(path)
            if (f.exists()) {
                f.bufferedReader(Charsets.UTF_8).use { reader ->
                    parseJpStream(reader.lineSequence())
                }
            }
        }
        systemJp = jpMap.entries
            .map { JpSysEntry(it.key.first, it.key.second, it.value) }
            .sortedWith(compareBy<JpSysEntry> { it.reading }.thenBy { it.cost }.thenBy { it.word })

        val enMap = LinkedHashMap<String, EnSysEntry>()
        for (e in systemEn) {
            enMap[e.word.lowercase(Locale.ROOT)] = e
        }
        if (enTsv.isNotEmpty()) {
            var fallback = 1000
            for (raw in enTsv.lineSequence()) {
                val line = raw.trimEnd('\r')
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split('\t')
                val w = parts[0]
                val rank = parts.getOrNull(1)?.toIntOrNull() ?: fallback++
                if (w.isNotEmpty()) {
                    enMap.putIfAbsent(w.lowercase(Locale.ROOT), EnSysEntry(w, rank))
                }
            }
        }
        systemEn = enMap.values.sortedBy { it.word.lowercase(Locale.ROOT) }
    }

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

        var hasExactMatch = false
        for (e in userDict) {
            val rLow = e.reading.lowercase(Locale.ROOT)
            if (e.reading == key || rLow == lowerKey) {
                hasExactMatch = true
                add(e.word, 10000)
            } else if (e.reading.startsWith(key) || rLow.startsWith(lowerKey)) {
                add(e.word, 8500 - e.reading.length)
            }
        }
        if (japaneseMode) {
            for (e in systemJp) {
                if (e.reading == key) {
                    hasExactMatch = true
                    add(e.word, 7500 - (e.cost / 2).coerceAtMost(3500))
                } else if (e.reading.startsWith(key)) {
                    add(e.word, 5500 - (e.cost / 2).coerceAtMost(2500) - e.reading.length * 20)
                }
            }
            if (!hasExactMatch && key.length >= 3) {
                val clausal = buildClauseConversion(key)
                if (clausal.isNotEmpty() && clausal != key) add(clausal, 6800)
            }
            add(key, 3000)
            val kata = buildString {
                for (c in key) append(if (c in '\u3041'..'\u3096') (c.code + 0x60).toChar() else c)
            }
            if (kata != key) add(kata, 2500)
        } else {
            add(display, 7500)
            for (e in systemEn) {
                if (e.word.equals(display, ignoreCase = true)) add(e.word, 7000)
                else if (e.word.lowercase(Locale.ROOT).startsWith(lowerKey)) {
                    add(e.word, 6500 - (e.rank / 4).coerceAtMost(2500) - e.word.length * 10)
                }
            }
        }
        val cands = scored.entries.sortedByDescending { it.value }.map { it.key }.take(30)
        return MozcCompositionState(display, cands)
    }

    private fun buildClauseConversion(key: String): String {
        val sb = StringBuilder()
        var pos = 0
        while (pos < key.length) {
            val rem = key.substring(pos)
            var bestWord = ""
            var bestLen = 0
            for (e in userDict) {
                if (e.reading.length > bestLen && rem.startsWith(e.reading)) {
                    bestLen = e.reading.length
                    bestWord = e.word
                }
            }
            val maxTry = rem.length.coerceAtMost(12)
            for (len in maxTry downTo (bestLen + 1)) {
                val probe = rem.substring(0, len)
                val hit = systemJp.firstOrNull { it.reading == probe }
                if (hit != null) {
                    bestLen = len
                    bestWord = hit.word
                    break
                }
            }
            if (bestLen > 0) {
                sb.append(bestWord)
                pos += bestLen
            } else {
                sb.append(key[pos])
                pos += 1
            }
        }
        return sb.toString()
    }
}
