package com.antigravity.ime.normal.mozc

import com.antigravity.ime.normal.data.CustomDictEntryEntity
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.PriorityQueue
import java.util.zip.Inflater

data class MozcCompositionState(
    val composingDisplay: String,
    val candidates: List<String>
)

data class MozcCommitResult(
    val committedText: String,
    val nextState: MozcCompositionState,
    val isZeroQuery: Boolean
)

interface MozcBackend {
    fun init(historyFile: File)
    fun setJapaneseMode(isJapanese: Boolean)
    fun setLearningEnabled(enabled: Boolean)
    fun clearHistory()
    fun removeHistoryEntry(reading: String, word: String)
    fun reloadUserDictionary(entries: List<CustomDictEntryEntity>)
    fun loadSystemDictionaries(jpTsv: String, enTsv: String)
    fun loadSystemDictionariesWithFiles(baseJpTsv: String, enTsv: String, extraFilePaths: List<String>)
    fun loadBinaryAssets(
        lexZ: ByteArray,
        connZ: ByteArray,
        auxZ: ByteArray,
        enTsv: String,
        extraFilePaths: List<String>
    ): Boolean

    fun inputChar(ch: Char): MozcCompositionState
    fun inputText(text: String): MozcCompositionState
    fun backspace(): MozcCompositionState
    fun commitCandidate(index: Int): String
    fun commitCandidateAndContinue(index: Int): MozcCommitResult
    fun getZeroQueryState(prevCommitted: String): MozcCompositionState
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

        private fun parseCommitResult(arr: Array<String>): MozcCommitResult {
            if (arr.isEmpty()) return MozcCommitResult("", MozcCompositionState("", emptyList()), false)
            val committed = arr[0]
            val isZeroQuery = arr.getOrNull(1) == "1"
            val nextComposing = arr.getOrNull(2) ?: ""
            val nextCands = if (arr.size > 3) arr.slice(3 until arr.size) else emptyList()
            return MozcCommitResult(committed, MozcCompositionState(nextComposing, nextCands), isZeroQuery)
        }
    }

    private external fun nativeInit(historyPath: String)
    private external fun nativeSetJapaneseMode(isJapanese: Boolean)
    private external fun nativeSetLearningEnabled(enabled: Boolean)
    private external fun nativeClearHistory()
    private external fun nativeRemoveHistoryEntry(reading: String, word: String)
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
    private external fun nativeLoadBinaryAssets(
        lexZ: ByteArray,
        connZ: ByteArray,
        auxZ: ByteArray,
        enTsv: String,
        extraPaths: Array<String>
    ): Boolean

    private external fun nativeInputChar(ch: Char): Array<String>
    private external fun nativeInputText(text: String): Array<String>
    private external fun nativeBackspace(): Array<String>
    private external fun nativeCommitCandidate(index: Int): String
    private external fun nativeCommitCandidateAndContinue(index: Int): Array<String>
    private external fun nativeGetZeroQueryState(prevCommitted: String): Array<String>
    private external fun nativeCommitRawComposing(): String
    private external fun nativeReset()

    override fun init(historyFile: File) = nativeInit(historyFile.absolutePath)
    override fun setJapaneseMode(isJapanese: Boolean) = nativeSetJapaneseMode(isJapanese)
    override fun setLearningEnabled(enabled: Boolean) = nativeSetLearningEnabled(enabled)
    override fun clearHistory() = nativeClearHistory()
    override fun removeHistoryEntry(reading: String, word: String) = nativeRemoveHistoryEntry(reading, word)

    override fun reloadUserDictionary(entries: List<CustomDictEntryEntity>) {
        val r = Array(entries.size) { entries[it].reading }
        val w = Array(entries.size) { entries[it].word }
        val p = Array(entries.size) { entries[it].pos }
        nativeReloadUserDictionary(r, w, p)
    }

    override fun loadSystemDictionaries(jpTsv: String, enTsv: String) =
        nativeLoadSystemDictionaries(jpTsv, enTsv)

    override fun loadSystemDictionariesWithFiles(
        baseJpTsv: String,
        enTsv: String,
        extraFilePaths: List<String>
    ) = nativeLoadSystemDictionariesWithFiles(baseJpTsv, enTsv, extraFilePaths.toTypedArray())

    override fun loadBinaryAssets(
        lexZ: ByteArray,
        connZ: ByteArray,
        auxZ: ByteArray,
        enTsv: String,
        extraFilePaths: List<String>
    ): Boolean = nativeLoadBinaryAssets(lexZ, connZ, auxZ, enTsv, extraFilePaths.toTypedArray())

    override fun inputChar(ch: Char): MozcCompositionState = parseArray(nativeInputChar(ch))
    override fun inputText(text: String): MozcCompositionState = parseArray(nativeInputText(text))
    override fun backspace(): MozcCompositionState = parseArray(nativeBackspace())
    override fun commitCandidate(index: Int): String = nativeCommitCandidate(index)
    override fun commitCandidateAndContinue(index: Int): MozcCommitResult =
        parseCommitResult(nativeCommitCandidateAndContinue(index))

    override fun getZeroQueryState(prevCommitted: String): MozcCompositionState =
        parseArray(nativeGetZeroQueryState(prevCommitted))

    override fun commitRawComposing(): String = nativeCommitRawComposing()
    override fun reset() = nativeReset()
}

/**
 * Pure-Kotlin JVM mirror of mozc_core_engine.cpp for local JVM unit testing & parity benchmarking
 * (where Android ELF libmozc_jni.so cannot be loaded on the host OS).
 */
class JvmMozcBackend : MozcBackend {
    private var japaneseMode = true
    private var learningEnabled = true
    private val committedHiragana = StringBuilder()
    private val pendingRomaji = StringBuilder()
    private val rawEnglish = StringBuilder()
    private var lastCommittedWord: String = ""

    private var userDict: List<CustomDictEntryEntity> = emptyList()

    private data class LexEntry(val lid: Int, val rid: Int, val cost: Int, val surface: String)
    private data class ReadingGroup(val reading: String, val offset: Int, val count: Int)
    private data class EnSysEntry(val word: String, val lowerWord: String, val rank: Int)
    private data class SuffixRule(val reading: String, val lid: Int, val rid: Int, val cost: Int, val surface: String)
    private data class ReadingCorrection(val errReading: String, val corReading: String, val word: String)
    private data class CandInternal(val text: String, val consumedChars: Int)

    private var groups: List<ReadingGroup> = emptyList()
    private var lexEntries: List<LexEntry> = emptyList()
    private var systemEn: List<EnSysEntry> = emptyList()

    private var connN = 0
    private var connR = 0
    private var connC = 0
    private var rowMap = IntArray(0)
    private var colMap = IntArray(0)
    private var bosRow = IntArray(0)
    private var eosCol = IntArray(0)
    private var connTable = ByteArray(0)

    private var nounLid = 1851
    private var properNounLid = 1920
    private var suffixes: List<SuffixRule> = emptyList()
    private var readingCorrections: List<ReadingCorrection> = emptyList()
    private var singleKanji = HashMap<String, String>()
    private var zeroQueryMap = HashMap<String, List<String>>()
    private var collocations = HashMap<String, Int>()

    private val historyBoost = HashMap<String, Int>()
    private val bigramBoost = HashMap<String, Int>()
    private var lastCandidatesInternal: List<CandInternal> = emptyList()

    private val romajiRules = listOf(
        // 4-char
        "ltsu" to "っ", "xtsu" to "っ",
        // 3-char
        "kya" to "きゃ", "kyu" to "きゅ", "kyo" to "きょ",
        "kwa" to "くぁ", "gwa" to "ぐぁ",
        "gya" to "ぎゃ", "gyu" to "ぎゅ", "gyo" to "ぎょ",
        "sha" to "しゃ", "shi" to "し", "shu" to "しゅ", "she" to "しぇ", "sho" to "しょ",
        "sya" to "しゃ", "syi" to "しぃ", "syu" to "しゅ", "sye" to "しぇ", "syo" to "しょ",
        "jya" to "じゃ", "jyi" to "じぃ", "jyu" to "じゅ", "jye" to "じぇ", "jyo" to "じょ",
        "zya" to "じゃ", "zyi" to "じぃ", "zyu" to "じゅ", "zye" to "じぇ", "zyo" to "じょ",
        "cha" to "ちゃ", "chi" to "ち", "chu" to "ちゅ", "che" to "ちぇ", "cho" to "ちょ",
        "tya" to "ちゃ", "tyi" to "ちぃ", "tyu" to "ちゅ", "tye" to "ちぇ", "tyo" to "ちょ",
        "cya" to "ちゃ", "cyi" to "ちぃ", "cyu" to "ちゅ", "cye" to "ちぇ", "cyo" to "ちょ",
        "tsu" to "つ", "tsa" to "つぁ", "tsi" to "つぃ", "tse" to "つぇ", "tso" to "つぉ",
        "dya" to "ぢゃ", "dyi" to "ぢぃ", "dyu" to "ぢゅ", "dye" to "ぢぇ", "dyo" to "ぢょ",
        "dzu" to "づ",
        "nya" to "にゃ", "nyi" to "にぃ", "nyu" to "にゅ", "nye" to "にぇ", "nyo" to "にょ",
        "hya" to "ひゃ", "hyi" to "ひぃ", "hyu" to "ひゅ", "hye" to "ひぇ", "hyo" to "ひょ",
        "fya" to "ふゃ", "fyu" to "ふゅ", "fyo" to "ふょ",
        "bya" to "びゃ", "byi" to "びぃ", "byu" to "びゅ", "bye" to "びぇ", "byo" to "びょ",
        "pya" to "ぴゃ", "pyi" to "ぴぃ", "pyu" to "ぴゅ", "pye" to "ぴぇ", "pyo" to "ぴょ",
        "mya" to "みゃ", "myi" to "みぃ", "myu" to "みゅ", "mye" to "みぇ", "myo" to "みょ",
        "rya" to "りゃ", "ryi" to "りぃ", "ryu" to "りゅ", "rye" to "りぇ", "ryo" to "りょ",
        "tha" to "てゃ", "thi" to "てぃ", "thu" to "てゅ", "the" to "てぇ", "tho" to "てょ",
        "dha" to "でゃ", "dhi" to "でぃ", "dhu" to "でゅ", "dhe" to "でぇ", "dho" to "でょ",
        "vya" to "ゔゃ", "vyu" to "ゔゅ", "vyo" to "ゔょ",
        "xya" to "ゃ", "xyu" to "ゅ", "xyo" to "ょ",
        "lya" to "ゃ", "lyu" to "ゅ", "lyo" to "ょ",
        "xwa" to "ゎ", "lwa" to "ゎ",
        "xka" to "ヵ", "lka" to "ヵ", "xke" to "ヶ", "lke" to "ヶ",
        "xtu" to "っ", "ltu" to "っ",
        // 2-char
        "ka" to "か", "ki" to "き", "ku" to "く", "ke" to "け", "ko" to "こ",
        "ga" to "が", "gi" to "ぎ", "gu" to "ぐ", "ge" to "げ", "go" to "ご",
        "sa" to "さ", "si" to "し", "su" to "す", "se" to "せ", "so" to "そ",
        "za" to "ざ", "zi" to "じ", "zu" to "ず", "ze" to "ぜ", "zo" to "ぞ",
        "ja" to "じゃ", "ji" to "じ", "ju" to "じゅ", "je" to "じぇ", "jo" to "じょ",
        "ta" to "た", "ti" to "ち", "tu" to "つ", "te" to "て", "to" to "と",
        "da" to "だ", "di" to "ぢ", "du" to "づ", "de" to "で", "do" to "ど",
        "na" to "な", "ni" to "に", "nu" to "ぬ", "ne" to "ね", "no" to "の",
        "nn" to "ん", "n'" to "ん", "xn" to "ん",
        "ha" to "は", "hi" to "ひ", "hu" to "ふ", "he" to "へ", "ho" to "ほ",
        "fa" to "ふぁ", "fi" to "ふぃ", "fu" to "ふ", "fe" to "ふぇ", "fo" to "ふぉ",
        "ba" to "ば", "bi" to "び", "bu" to "ぶ", "be" to "べ", "bo" to "ぼ",
        "pa" to "ぱ", "pi" to "ぴ", "pu" to "ぷ", "pe" to "ぺ", "po" to "ぽ",
        "ma" to "ま", "mi" to "み", "mu" to "む", "me" to "め", "mo" to "も",
        "ya" to "や", "yi" to "い", "yu" to "ゆ", "ye" to "いぇ", "yo" to "よ",
        "ra" to "ら", "ri" to "り", "ru" to "る", "re" to "れ", "ro" to "ろ",
        "wa" to "わ", "wi" to "うぃ", "wu" to "う", "we" to "うぇ", "wo" to "を",
        "va" to "ゔぁ", "vi" to "ゔぃ", "vu" to "ゔ", "ve" to "ゔぇ", "vo" to "ゔぉ",
        "qa" to "くぁ", "qi" to "くぃ", "qu" to "く", "qe" to "くぇ", "qo" to "くぉ",
        "xa" to "ぁ", "xi" to "ぃ", "xu" to "ぅ", "xe" to "ぇ", "xo" to "ぉ",
        "la" to "ぁ", "li" to "ぃ", "lu" to "ぅ", "le" to "ぇ", "lo" to "ぉ",
        // 1-char
        "a" to "あ", "i" to "い", "u" to "う", "e" to "え", "o" to "お",
        "-" to "ー", "," to "、", "." to "。", "[" to "「", "]" to "」", "/" to "・", "~" to "〜"
    )
    private val romajiMap = romajiRules.toMap()

    init {
        initDefaultLexicon()
    }

    private fun initDefaultLexicon() {
        if (systemEn.isEmpty()) {
            val defaultEn = listOf(
                "about", "after", "again", "also", "always", "and", "another", "cometype",
                "any", "app", "are", "around", "back", "because", "been", "before", "best",
                "better", "between", "both", "but", "call", "came", "can", "change", "chat",
                "check", "code", "come", "could", "custom", "data", "day", "delete", "design",
                "dictionary", "different", "does", "done", "down", "each", "edit", "email",
                "emoji", "enable", "end", "english", "enter", "even", "every", "example",
                "fast", "file", "find", "first", "follow", "for", "format", "from", "full",
                "game", "get", "give", "good", "great", "grid", "group", "had", "has", "have",
                "hello", "help", "her", "here", "high", "home", "how", "icon", "image", "ime",
                "import", "input", "into", "just", "keep", "key", "keyboard", "know",
                "language", "large", "last", "layout", "learn", "left", "letter", "life", "light",
                "like", "line", "list", "little", "live", "long", "look", "love", "made", "make",
                "many", "may", "message", "mode", "more", "most", "much", "music", "must", "name",
                "need", "never", "new", "next", "nice", "night", "normal", "not", "now", "number",
                "off", "often", "old", "one", "only", "open", "order", "other", "our", "out",
                "over", "own", "page", "part", "password", "people", "place", "play", "please",
                "pool", "preset", "quick", "random", "read", "ready", "really", "right", "room",
                "run", "same", "save", "say", "search", "see", "select", "send", "service", "set",
                "setting", "settings", "she", "should", "show", "side", "simple", "since", "small",
                "some", "something", "sound", "space", "special", "start", "state", "still", "stop",
                "stream", "string", "such", "support", "switch", "system", "take", "tell", "test",
                "text", "than", "thank", "thanks", "that", "the", "their", "them", "then", "there",
                "these", "they", "thing", "think", "this", "those", "three", "through", "time",
                "today", "together", "too", "tool", "tools", "top", "touch", "try", "turn", "two",
                "under", "undo", "unicode", "update", "use", "used", "user", "using", "vertical",
                "very", "video", "view", "want", "was", "way", "well", "were", "what", "when",
                "where", "which", "while", "who", "why", "will", "with", "word", "work", "world",
                "would", "write", "year", "yes", "you", "your", "youtube", "zero"
            )
            systemEn = defaultEn.mapIndexed { i, w -> EnSysEntry(w, w.lowercase(Locale.ROOT), i + 1) }
        }
        if (groups.isEmpty()) {
            val seedMap = HashMap<String, MutableList<LexEntry>>()
            fun addSeed(r: String, w: String, c: Int) {
                seedMap.getOrPut(r) { ArrayList() }.add(LexEntry(nounLid, nounLid, c, w))
            }
            addSeed("きょう", "今日", 100)
            addSeed("きょう", "京", 1400)
            addSeed("かんじ", "漢字", 100)
            addSeed("てんき", "天気", 100)
            addSeed("は", "は", 0)
            addSeed("の", "の", 0)
            addSeed("ありがとう", "ありがとう", 100)
            addSeed("おはようございます", "おはようございます", 100)
            finalizeLexicon(seedMap)
        }
    }

    override fun init(historyFile: File) {}
    override fun setJapaneseMode(isJapanese: Boolean) { japaneseMode = isJapanese }
    override fun setLearningEnabled(enabled: Boolean) { learningEnabled = enabled }
    override fun clearHistory() {
        historyBoost.clear()
        bigramBoost.clear()
        lastCommittedWord = ""
    }
    override fun removeHistoryEntry(reading: String, word: String) {
        if (word.isEmpty()) return
        if (reading.isNotEmpty()) {
            historyBoost.remove("$reading\t$word")
        } else {
            historyBoost.keys.removeAll { it.endsWith("\t$word") }
        }
        bigramBoost.keys.removeAll { it.endsWith("\t$word") }
    }
    override fun reloadUserDictionary(entries: List<CustomDictEntryEntity>) { userDict = entries }

    private fun inflate(compressed: ByteArray): ByteArray {
        val inf = Inflater()
        inf.setInput(compressed)
        val out = ByteArrayOutputStream(compressed.size * 3)
        val buf = ByteArray(65536)
        try {
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0) {
                    if (inf.needsInput()) break
                } else {
                    out.write(buf, 0, n)
                }
            }
        } finally {
            inf.end()
        }
        return out.toByteArray()
    }

    private fun loadEnTsv(enTsv: String) {
        if (enTsv.isEmpty()) return
        val enMap = LinkedHashMap<String, EnSysEntry>(systemEn.size + 1024)
        for (e in systemEn) {
            enMap.putIfAbsent(e.lowerWord, e)
        }
        var fallback = 1000
        for (raw in enTsv.lineSequence()) {
            val line = raw.trimEnd('\r')
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split('\t')
            val w = parts[0]
            val rank = parts.getOrNull(1)?.toIntOrNull() ?: fallback++
            if (w.isNotEmpty()) {
                val lw = w.lowercase(Locale.ROOT)
                enMap.putIfAbsent(lw, EnSysEntry(w, lw, rank))
            }
        }
        systemEn = enMap.values.sortedWith(compareBy<EnSysEntry> { it.lowerWord }.thenBy { it.rank })
    }

    private fun loadExtraFiles(tempMap: HashMap<String, MutableList<LexEntry>>, extraFilePaths: List<String>) {
        for (path in extraFilePaths) {
            if (path.isBlank()) continue
            val f = File(path)
            if (!f.exists() || !f.isFile) continue
            f.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (raw in lines) {
                    val line = raw.trimEnd('\r')
                    if (line.isEmpty() || line.startsWith("#")) continue
                    val parts = line.split('\t')
                    if (parts.size < 2) continue
                    val r = parts[0]
                    val w = parts[1]
                    val cost = parts.getOrNull(2)?.toIntOrNull() ?: 3500
                    if (r.isNotEmpty() && w.isNotEmpty()) {
                        val bucket = tempMap.getOrPut(r) { ArrayList() }
                        if (bucket.none { it.surface == w }) {
                            bucket.add(LexEntry(properNounLid, properNounLid, cost.coerceIn(-32768, 32767), w))
                        }
                    }
                }
            }
        }
    }

    private fun finalizeLexicon(tempMap: HashMap<String, MutableList<LexEntry>>) {
        val sortedKeys = tempMap.keys.sorted()
        val gList = ArrayList<ReadingGroup>(sortedKeys.size)
        val eList = ArrayList<LexEntry>(sortedKeys.size * 2)
        var offset = 0
        for (r in sortedKeys) {
            val bucket = tempMap[r]!!
            bucket.sortWith(compareBy<LexEntry> { it.cost }.thenBy { it.surface })
            val cnt = minOf(bucket.size, 32)
            gList.add(ReadingGroup(r, offset, cnt))
            for (i in 0 until cnt) eList.add(bucket[i])
            offset += cnt
        }
        groups = gList
        lexEntries = eList
    }

    override fun loadSystemDictionaries(jpTsv: String, enTsv: String) {
        loadSystemDictionariesWithFiles(jpTsv, enTsv, emptyList())
    }

    override fun loadSystemDictionariesWithFiles(
        baseJpTsv: String,
        enTsv: String,
        extraFilePaths: List<String>
    ) {
        connN = 0
        val tempMap = HashMap<String, MutableList<LexEntry>>()
        if (baseJpTsv.isNotEmpty()) {
            for (raw in baseJpTsv.lineSequence()) {
                val line = raw.trimEnd('\r')
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split('\t')
                if (parts.size < 2) continue
                val r = parts[0]
                val w = parts[1]
                val cost = parts.getOrNull(2)?.toIntOrNull() ?: 3000
                if (r.isNotEmpty() && w.isNotEmpty()) {
                    tempMap.getOrPut(r) { ArrayList() }.add(LexEntry(nounLid, nounLid, cost, w))
                }
            }
        }
        loadExtraFiles(tempMap, extraFilePaths)
        finalizeLexicon(tempMap)
        loadEnTsv(enTsv)
    }

    override fun loadBinaryAssets(
        lexZ: ByteArray,
        connZ: ByteArray,
        auxZ: ByteArray,
        enTsv: String,
        extraFilePaths: List<String>
    ): Boolean {
        // 1. MCON
        val connBuf = ByteBuffer.wrap(inflate(connZ)).order(ByteOrder.LITTLE_ENDIAN)
        val mcon = ByteArray(4).also { connBuf.get(it) }
        if (String(mcon, Charsets.US_ASCII) != "MCON") return false
        connN = connBuf.short.toInt() and 0xFFFF
        connR = connBuf.short.toInt() and 0xFFFF
        connC = connBuf.short.toInt() and 0xFFFF
        rowMap = IntArray(connN) { connBuf.short.toInt() and 0xFFFF }
        colMap = IntArray(connN) { connBuf.short.toInt() and 0xFFFF }
        bosRow = IntArray(connN) { connBuf.short.toInt() }
        eosCol = IntArray(connN) { connBuf.short.toInt() }
        connTable = ByteArray(connR * connC)
        connBuf.get(connTable)

        // 2. MAUX
        val auxBuf = ByteBuffer.wrap(inflate(auxZ)).order(ByteOrder.LITTLE_ENDIAN)
        val maux = ByteArray(4).also { auxBuf.get(it) }
        if (String(maux, Charsets.US_ASCII) != "MAUX") return false
        nounLid = auxBuf.short.toInt() and 0xFFFF
        properNounLid = auxBuf.short.toInt() and 0xFFFF
        auxBuf.short // symbolLid
        val sahenCnt = auxBuf.short.toInt() and 0xFFFF
        repeat(sahenCnt) { auxBuf.short }

        val sufCnt = auxBuf.short.toInt() and 0xFFFF
        val sufList = ArrayList<SuffixRule>(sufCnt)
        repeat(sufCnt) {
            val rLen = auxBuf.get().toInt() and 0xFF
            val rb = ByteArray(rLen).also { auxBuf.get(it) }
            val lid = auxBuf.short.toInt() and 0xFFFF
            val rid = auxBuf.short.toInt() and 0xFFFF
            val cost = auxBuf.short.toInt()
            val sLen = auxBuf.get().toInt() and 0xFF
            val sb = ByteArray(sLen).also { auxBuf.get(it) }
            sufList.add(SuffixRule(String(rb, Charsets.UTF_8), lid, rid, cost, String(sb, Charsets.UTF_8)))
        }
        suffixes = sufList

        val rcCnt = auxBuf.short.toInt() and 0xFFFF
        val rcList = ArrayList<ReadingCorrection>(rcCnt)
        repeat(rcCnt) {
            val eb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
            val cb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
            val wb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
            rcList.add(ReadingCorrection(String(eb, Charsets.UTF_8), String(cb, Charsets.UTF_8), String(wb, Charsets.UTF_8)))
        }
        readingCorrections = rcList

        val skCnt = auxBuf.short.toInt() and 0xFFFF
        val skMap = HashMap<String, String>(skCnt)
        repeat(skCnt) {
            val rb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
            val kb = ByteArray(auxBuf.short.toInt() and 0xFFFF).also { auxBuf.get(it) }
            skMap[String(rb, Charsets.UTF_8)] = String(kb, Charsets.UTF_8)
        }
        singleKanji = skMap

        val zqCnt = auxBuf.short.toInt() and 0xFFFF
        val zq = HashMap<String, List<String>>(zqCnt)
        repeat(zqCnt) {
            val kb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
            val vCnt = auxBuf.get().toInt() and 0xFF
            val vals = ArrayList<String>(vCnt)
            repeat(vCnt) {
                val vb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
                vals.add(String(vb, Charsets.UTF_8))
            }
            zq[String(kb, Charsets.UTF_8)] = vals
        }
        zeroQueryMap = zq

        val colCnt = auxBuf.short.toInt() and 0xFFFF
        val colMapParsed = HashMap<String, Int>(colCnt)
        repeat(colCnt) {
            val pb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
            val nb = ByteArray(auxBuf.get().toInt() and 0xFF).also { auxBuf.get(it) }
            val bonus = auxBuf.short.toInt()
            colMapParsed[String(pb, Charsets.UTF_8) + "\t" + String(nb, Charsets.UTF_8)] = bonus
        }
        collocations = colMapParsed

        if (auxBuf.remaining() >= 4) {
            val enCnt = auxBuf.int
            val enList = ArrayList<EnSysEntry>(enCnt)
            repeat(enCnt) {
                if (auxBuf.remaining() < 3) return@repeat
                val rank = auxBuf.short.toInt() and 0xFFFF
                val wLen = auxBuf.get().toInt() and 0xFF
                val wb = ByteArray(wLen).also { auxBuf.get(it) }
                val w = String(wb, Charsets.UTF_8)
                if (w.isNotEmpty()) {
                    enList.add(EnSysEntry(w, w.lowercase(Locale.ROOT), rank))
                }
            }
            enList.sortWith(compareBy<EnSysEntry> { it.lowerWord }.thenBy { it.rank })
            systemEn = enList
        }

        // 3. MLEX
        val lexBuf = ByteBuffer.wrap(inflate(lexZ)).order(ByteOrder.LITTLE_ENDIAN)
        val mlex = ByteArray(4).also { lexBuf.get(it) }
        if (String(mlex, Charsets.US_ASCII) != "MLEX") return false
        val numGroups = lexBuf.int
        val numEntries = lexBuf.int

        if (extraFilePaths.isEmpty()) {
            val gList = ArrayList<ReadingGroup>(numGroups)
            val eList = ArrayList<LexEntry>(numEntries)
            var offset = 0
            repeat(numGroups) {
                val rLen = lexBuf.get().toInt() and 0xFF
                val cnt = lexBuf.get().toInt() and 0xFF
                val rb = ByteArray(rLen).also { lexBuf.get(it) }
                gList.add(ReadingGroup(String(rb, Charsets.UTF_8), offset, cnt))
                repeat(cnt) {
                    val lid = lexBuf.short.toInt() and 0xFFFF
                    val rid = lexBuf.short.toInt() and 0xFFFF
                    val cost = lexBuf.short.toInt()
                    val sLen = lexBuf.get().toInt() and 0xFF
                    val sb = ByteArray(sLen).also { lexBuf.get(it) }
                    eList.add(LexEntry(lid, rid, cost, String(sb, Charsets.UTF_8)))
                }
                offset += cnt
            }
            groups = gList
            lexEntries = eList
        } else {
            val tempMap = HashMap<String, MutableList<LexEntry>>(numGroups + 16384)
            repeat(numGroups) {
                val rLen = lexBuf.get().toInt() and 0xFF
                val cnt = lexBuf.get().toInt() and 0xFF
                val rb = ByteArray(rLen).also { lexBuf.get(it) }
                val rStr = String(rb, Charsets.UTF_8)
                val bucket = tempMap.getOrPut(rStr) { ArrayList(cnt) }
                repeat(cnt) {
                    val lid = lexBuf.short.toInt() and 0xFFFF
                    val rid = lexBuf.short.toInt() and 0xFFFF
                    val cost = lexBuf.short.toInt()
                    val sLen = lexBuf.get().toInt() and 0xFF
                    val sb = ByteArray(sLen).also { lexBuf.get(it) }
                    bucket.add(LexEntry(lid, rid, cost, String(sb, Charsets.UTF_8)))
                }
            }
            loadExtraFiles(tempMap, extraFilePaths)
            finalizeLexicon(tempMap)
        }

        loadEnTsv(enTsv)
        return true
    }

    private fun getConnCost(rid: Int, lid: Int): Int {
        if (connN == 0 || rid >= connN || lid >= connN) {
            return if (rid == 0 || lid == 0) 1500 else 3000
        }
        if (rid == 0) return bosRow[lid]
        if (lid == 0) return eosCol[rid]
        val q = connTable[rowMap[rid] * connC + colMap[lid]].toInt() and 0xFF
        return if (q < 240) q * 32 else 7680 + (q - 240) * 512
    }

    private fun findReadingGroup(reading: String): Int {
        var lo = 0
        var hi = groups.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val cmp = groups[mid].reading.compareTo(reading)
            if (cmp < 0) lo = mid + 1
            else if (cmp > 0) hi = mid - 1
            else return mid
        }
        return -1
    }

    private fun findFirstEnWithPrefix(lowerPrefix: String): Int {
        var lo = 0
        var hi = systemEn.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val lw = systemEn[mid].lowerWord
            if (lw >= lowerPrefix) {
                ans = mid
                hi = mid - 1
            } else {
                lo = mid + 1
            }
        }
        return if (ans >= 0 && systemEn[ans].lowerWord.startsWith(lowerPrefix)) ans else -1
    }

    private fun applyEnglishCasing(dictWord: String, userDisplay: String): String {
        var hasIntrinsicUpper = false
        for (c in dictWord) {
            if (c in 'A'..'Z') {
                hasIntrinsicUpper = true
                break
            }
        }
        var hasAsciiLetter = false
        var hasLower = false
        for (c in userDisplay) {
            if (c in 'a'..'z' || c in 'A'..'Z') hasAsciiLetter = true
            if (c in 'a'..'z') hasLower = true
        }
        val allUpper = userDisplay.length >= 2 && hasAsciiLetter && !hasLower
        val firstUpper = userDisplay.isNotEmpty() && userDisplay[0] in 'A'..'Z' && !allUpper

        if (allUpper) return dictWord.uppercase(Locale.ROOT)
        if (hasIntrinsicUpper) return dictWord
        if (firstUpper) {
            val sb = StringBuilder(dictWord)
            for (i in 0 until sb.length) {
                val c = sb[i]
                if (c in 'a'..'z') {
                    sb.setCharAt(i, (c.code - 'a'.code + 'A'.code).toChar())
                    break
                }
                if (c in 'A'..'Z') break
            }
            return sb.toString()
        }
        return dictWord
    }

    private fun isDamerauDist1(a: String, b: String): Boolean {
        val la = a.length
        val lb = b.length
        if (la == lb) {
            if (a == b) return false
            var i = 0
            while (i < la && a[i] == b[i]) i++
            if (a.regionMatches(i + 1, b, i + 1, la - i - 1)) return true
            return i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] &&
                a.regionMatches(i + 2, b, i + 2, la - i - 2)
        }
        if (la + 1 == lb) {
            var i = 0
            while (i < la && a[i] == b[i]) i++
            return a.regionMatches(i, b, i + 1, la - i)
        }
        if (la == lb + 1) {
            var i = 0
            while (i < lb && a[i] == b[i]) i++
            return a.regionMatches(i + 1, b, i, lb - i)
        }
        return false
    }

    private fun qwertyNeighbors(c: Char): String = when (c) {
        'a' -> "qwsz"; 'b' -> "vghn"; 'c' -> "xdfv"; 'd' -> "serfcx"; 'e' -> "wsdr"
        'f' -> "drtgvc"; 'g' -> "ftyhbv"; 'h' -> "gyujnb"; 'i' -> "ujko"; 'j' -> "huikmn"
        'k' -> "jiolm"; 'l' -> "kop"; 'm' -> "njk"; 'n' -> "bhjm"; 'o' -> "iklp"
        'p' -> "ol"; 'q' -> "wa"; 'r' -> "edft"; 's' -> "awedxz"; 't' -> "rfgy"
        'u' -> "yhji"; 'v' -> "cfgb"; 'w' -> "qase"; 'x' -> "zsdc"; 'y' -> "tghu"
        'z' -> "asx"; else -> ""
    }

    private fun findFirstPrefixGroup(prefix: String): Int {
        var lo = 0
        var hi = groups.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (groups[mid].reading < prefix) lo = mid + 1 else hi = mid
        }
        return if (lo < groups.size && groups[lo].reading.startsWith(prefix)) lo else -1
    }

    override fun inputChar(ch: Char): MozcCompositionState {
        if (japaneseMode) processRomaji(ch) else rawEnglish.append(ch)
        return state()
    }

    override fun inputText(text: String): MozcCompositionState {
        for (ch in text) {
            if (ch.code < 0x80) {
                if (japaneseMode) processRomaji(ch) else rawEnglish.append(ch)
            } else {
                if (japaneseMode) {
                    if (pendingRomaji.isNotEmpty()) {
                        committedHiragana.append(if (pendingRomaji.toString() == "n") "ん" else pendingRomaji.toString())
                        pendingRomaji.clear()
                    }
                    committedHiragana.append(ch)
                } else {
                    rawEnglish.append(ch)
                }
            }
        }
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

    override fun commitCandidate(index: Int): String = commitCandidateAndContinue(index).committedText

    override fun commitCandidateAndContinue(index: Int): MozcCommitResult {
        val st = state()
        if (st.composingDisplay.isEmpty()) {
            return MozcCommitResult("", MozcCompositionState("", emptyList()), false)
        }
        val key = if (japaneseMode) {
            committedHiragana.toString() + (if (pendingRomaji.toString() == "n") "ん" else pendingRomaji.toString())
        } else {
            rawEnglish.toString().lowercase(Locale.ROOT)
        }
        val cand = lastCandidatesInternal.getOrNull(index)
        val chosen = cand?.text ?: st.composingDisplay
        val consumed = cand?.consumedChars ?: 0

        if (consumed in 1 until key.length && japaneseMode) {
            val consumedReading = key.substring(0, consumed)
            val remReading = key.substring(consumed)
            if (learningEnabled && consumedReading.isNotEmpty() && chosen.isNotEmpty()) {
                historyBoost["$consumedReading\t$chosen"] = (historyBoost["$consumedReading\t$chosen"] ?: 0) + 1
                if (lastCommittedWord.isNotEmpty()) {
                    bigramBoost["$lastCommittedWord\t$chosen"] = (bigramBoost["$lastCommittedWord\t$chosen"] ?: 0) + 1
                }
                lastCommittedWord = chosen
            }
            committedHiragana.clear()
            committedHiragana.append(remReading)
            pendingRomaji.clear()
            return MozcCommitResult(chosen, state(), false)
        }

        if (learningEnabled && key.isNotEmpty() && chosen.isNotEmpty()) {
            historyBoost["$key\t$chosen"] = (historyBoost["$key\t$chosen"] ?: 0) + 1
            if (lastCommittedWord.isNotEmpty()) {
                bigramBoost["$lastCommittedWord\t$chosen"] = (bigramBoost["$lastCommittedWord\t$chosen"] ?: 0) + 1
            }
            lastCommittedWord = chosen
        }
        reset()
        val zq = getZeroQueryState(chosen)
        return MozcCommitResult(chosen, zq, zq.candidates.isNotEmpty())
    }

    override fun getZeroQueryState(prevCommitted: String): MozcCompositionState {
        if (prevCommitted.isEmpty() || !japaneseMode) return MozcCompositionState("", emptyList())
        val out = ArrayList<String>()
        val seen = HashSet<String>()
        if (learningEnabled) {
            val prefix = "$prevCommitted\t"
            bigramBoost.entries
                .filter { it.key.startsWith(prefix) }
                .sortedByDescending { it.value }
                .take(10)
                .forEach {
                    val w = it.key.substring(prefix.length)
                    if (seen.add(w)) out.add(w)
                }
        }
        fun addFromKey(k: String) {
            val vals = zeroQueryMap[k] ?: return
            for (v in vals) {
                if (seen.add(v)) {
                    out.add(v)
                    if (out.size >= 12) return
                }
            }
        }
        addFromKey(prevCommitted)
        if (out.size < 6 && prevCommitted.isNotEmpty()) {
            addFromKey(prevCommitted.substring(prevCommitted.length - 1))
        }
        return MozcCompositionState("", out)
    }

    override fun commitRawComposing(): String {
        val out = state().composingDisplay
        if (out.isNotEmpty()) lastCommittedWord = out
        reset()
        return out
    }

    override fun reset() {
        committedHiragana.clear()
        pendingRomaji.clear()
        rawEnglish.clear()
        lastCandidatesInternal = emptyList()
    }

    private fun isVowel(c: Char) = c in charArrayOf('a', 'i', 'u', 'e', 'o')
    private fun isConsonant(c: Char) = c in 'a'..'z' && !isVowel(c)

    private fun processRomaji(ch: Char) {
        val lower = ch.lowercaseChar()
        val isPunct = lower in charArrayOf(',', '.', '[', ']', '/', '~', '-')
        if ((lower !in 'a'..'z') && !isPunct && lower != '\'') {
            if (pendingRomaji.isNotEmpty()) {
                committedHiragana.append(if (pendingRomaji.toString() == "n") "ん" else pendingRomaji.toString())
                pendingRomaji.clear()
            }
            committedHiragana.append(ch)
            return
        }
        if (pendingRomaji.toString() == "n" && lower != 'n' && lower != 'y' && !isVowel(lower) && lower != '\'' && lower != 'x') {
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
            if (last != '\'') {
                pendingRomaji.append(last)
                romajiMap[pendingRomaji.toString()]?.let {
                    committedHiragana.append(it)
                    pendingRomaji.clear()
                }
            }
        }
    }

    private data class ClauseNode(
        val minCost: Int,
        val lid: Int,
        val rid: Int,
        val wcost: Int,
        val surface: String,
        val startChar: Int
    )

    private data class ViterbiResult(
        val nBest: List<String>,
        val firstClauseSurface: String,
        val firstClauseChars: Int,
        val forwardNodes: Array<MutableList<ClauseNode>>
    )

    private fun runViterbiNBest(key: String, maxResults: Int = 8): ViterbiResult {
        val n = key.length
        val forward = Array<MutableList<ClauseNode>>(n + 1) { ArrayList() }
        if (n == 0) return ViterbiResult(emptyList(), "", 0, forward)
        forward[0].add(ClauseNode(0, 0, 0, 0, "", 0))

        for (i in 0 until n) {
            if (forward[i].isEmpty()) continue
            val bestByRid = HashMap<Int, Pair<Int, String>>()
            for (nd in forward[i]) {
                val prev = bestByRid[nd.rid]
                if (prev == null || nd.minCost < prev.first) {
                    bestByRid[nd.rid] = nd.minCost to nd.surface
                }
            }
            val maxSpan = minOf(16, n - i)
            var found1 = false

            fun pushEdge(nextPos: Int, lid: Int, rid: Int, wcost: Int, surf: String) {
                var bestC = 1_000_000_000
                for ((prid, pair) in bestByRid) {
                    val cc = getConnCost(prid, lid)
                    val colBonus = if (collocations.isNotEmpty() && pair.second.isNotEmpty()) {
                        collocations["${pair.second}\t$surf"] ?: 0
                    } else 0
                    val tc = pair.first + cc + wcost - colBonus
                    if (tc < bestC) bestC = tc
                }
                forward[nextPos].add(ClauseNode(bestC, lid, rid, wcost, surf, i))
            }

            for (ue in userDict) {
                if (ue.reading.isNotEmpty() && ue.word.isNotEmpty() && key.startsWith(ue.reading, i)) {
                    if (ue.reading.length == 1) found1 = true
                    pushEdge(i + ue.reading.length, nounLid, nounLid, 1500, ue.word)
                }
            }

            if (groups.isNotEmpty()) {
                for (span in 1..maxSpan) {
                    val probe = key.substring(i, i + span)
                    val gIdx = findReadingGroup(probe)
                    if (gIdx < 0) continue
                    if (span == 1) found1 = true
                    val grp = groups[gIdx]
                    for (k in 0 until grp.count) {
                        val le = lexEntries[grp.offset + k]
                        var wc = le.cost
                        if (learningEnabled) {
                            historyBoost["$probe\t${le.surface}"]?.let { wc -= (it * 450).coerceAtMost(2200) }
                        }
                        pushEdge(i + span, le.lid, le.rid, wc, le.surface)
                    }
                }
            }

            if (!found1) {
                pushEdge(i + 1, nounLid, nounLid, 10000, key.substring(i, i + 1))
            }

            if (connN == 0) {
                val one = key.substring(i, i + 1)
                if (one in setOf("は", "が", "を", "に", "の", "で", "と", "も", "へ", "や", "か", "ね", "よ", "な", "て", "た", "だ")) {
                    pushEdge(i + 1, nounLid, nounLid, 200, one)
                }
            }

            if (forward[i + 1].size > 48) {
                val bestPerRid = HashMap<Int, ClauseNode>()
                for (nd in forward[i + 1]) {
                    val prev = bestPerRid[nd.rid]
                    if (prev == null || nd.minCost < prev.minCost) bestPerRid[nd.rid] = nd
                }
                val pruned = bestPerRid.values.sortedBy { it.minCost }.take(48)
                forward[i + 1] = pruned.toMutableList()
            }
        }

        data class AStarItem(
            val f: Int,
            val g: Int,
            val pos: Int,
            val nextLid: Int,
            val segsRev: List<Pair<String, Int>>
        ) : Comparable<AStarItem> {
            override fun compareTo(other: AStarItem): Int = f.compareTo(other.f)
        }

        val pq = PriorityQueue<AStarItem>()
        for (nd in forward[n]) {
            val ccEos = getConnCost(nd.rid, 0)
            pq.add(AStarItem(nd.minCost + ccEos, nd.wcost + ccEos, nd.startChar, nd.lid, listOf(nd.surface to nd.startChar)))
        }

        val nBest = ArrayList<String>()
        val seenOut = HashSet<String>()
        var firstSurface = ""
        var firstChars = 0
        var pops = 0
        while (pq.isNotEmpty() && nBest.size < maxResults && pops < 1500) {
            val top = pq.poll()!!
            pops++
            if (top.pos == 0) {
                val full = buildString {
                    for (idx in top.segsRev.size - 1 downTo 0) append(top.segsRev[idx].first)
                }
                if (full.isNotEmpty() && seenOut.add(full)) {
                    if (nBest.isEmpty() && top.segsRev.size >= 2) {
                        val clauseParticles = setOf("は", "が", "を", "に", "の", "で", "と", "も", "へ", "から", "まで")
                        val firstSeg = top.segsRev.last()
                        val secondStart = top.segsRev[top.segsRev.size - 2].second
                        if (top.segsRev.size >= 3 && top.segsRev[top.segsRev.size - 2].first in clauseParticles) {
                            val thirdStart = top.segsRev[top.segsRev.size - 3].second
                            if (thirdStart in 1 until n) {
                                firstSurface = firstSeg.first + top.segsRev[top.segsRev.size - 2].first
                                firstChars = thirdStart
                            }
                        } else if (secondStart in 1 until n) {
                            firstSurface = firstSeg.first
                            firstChars = secondStart
                        }
                    }
                    nBest.add(full)
                }
                continue
            }
            for (nd in forward[top.pos]) {
                val cc = getConnCost(nd.rid, top.nextLid)
                pq.add(
                    AStarItem(
                        nd.minCost + cc + top.g,
                        nd.wcost + cc + top.g,
                        nd.startChar,
                        nd.lid,
                        top.segsRev + (nd.surface to nd.startChar)
                    )
                )
            }
        }
        return ViterbiResult(nBest, firstSurface, firstChars, forward)
    }

    private fun hiraganaToHalfKatakana(s: String): String {
        val map = arrayOf(
            "ｧ","ｱ","ｨ","ｲ","ｩ","ｳ","ｪ","ｴ","ｫ","ｵ",
            "ｶ","ｶﾞ","ｷ","ｷﾞ","ｸ","ｸﾞ","ｹ","ｹﾞ","ｺ","ｺﾞ",
            "ｻ","ｻﾞ","ｼ","ｼﾞ","ｽ","ｽﾞ","ｾ","ｾﾞ","ｿ","ｿﾞ",
            "ﾀ","ﾀﾞ","ﾁ","ﾁﾞ","ｯ","ﾂ","ﾂﾞ","ﾃ","ﾃﾞ","ﾄ","ﾄﾞ",
            "ﾅ","ﾆ","ﾇ","ﾈ","ﾉ",
            "ﾊ","ﾊﾞ","ﾊﾟ","ﾋ","ﾋﾞ","ﾋﾟ","ﾌ","ﾌﾞ","ﾌﾟ","ﾍ","ﾍﾞ","ﾍﾟ","ﾎ","ﾎﾞ","ﾎﾟ",
            "ﾏ","ﾐ","ﾑ","ﾒ","ﾓ",
            "ｬ","ﾔ","ｭ","ﾕ","ｮ","ﾖ",
            "ﾗ","ﾘ","ﾙ","ﾚ","ﾛ",
            "ﾜ","ﾜ","ｲ","ｴ","ｦ","ﾝ",
            "ｳﾞ","ｶ","ｹ"
        )
        return buildString(s.length) {
            for (c in s) {
                when (c) {
                    in '\u3041'..'\u3096' -> append(map[c.code - 0x3041])
                    'ー' -> append('ｰ')
                    '、' -> append('､')
                    '。' -> append('｡')
                    else -> append(c)
                }
            }
        }
    }

    private fun state(): MozcCompositionState {
        val display = if (japaneseMode) committedHiragana.toString() + pendingRomaji.toString() else rawEnglish.toString()
        if (display.isEmpty()) {
            lastCandidatesInternal = emptyList()
            return MozcCompositionState("", emptyList())
        }
        val key = if (japaneseMode) {
            committedHiragana.toString() + (if (pendingRomaji.toString() == "n") "ん" else pendingRomaji.toString())
        } else {
            display.lowercase(Locale.ROOT)
        }
        val lowerKey = key.lowercase(Locale.ROOT)

        data class Scored(val text: String, val score: Int, val consumedChars: Int)
        val scored = ArrayList<Scored>()
        val seenFull = HashSet<String>()

        fun add(word: String, base: Int, rKey: String = key, consumed: Int = 0) {
            if (word.isEmpty()) return
            if (consumed == 0 && !seenFull.add(word)) return
            var boost = 0
            if (learningEnabled) {
                historyBoost["$rKey\t$word"]?.let { boost += it * 600 }
                if (lastCommittedWord.isNotEmpty()) {
                    bigramBoost["$lastCommittedWord\t$word"]?.let { boost += it * 450 }
                }
            }
            scored.add(Scored(word, base + boost, consumed))
        }

        var hasExactMatch = false
        for (e in userDict) {
            val rLow = e.reading.lowercase(Locale.ROOT)
            if (e.reading == key || rLow == lowerKey) {
                hasExactMatch = true
                add(e.word, 11000, key)
            } else if (e.reading.startsWith(key) || rLow.startsWith(lowerKey)) {
                add(e.word, 9200 - e.reading.length * 10, e.reading)
            }
        }

        if (japaneseMode) {
            if (learningEnabled && key.isNotEmpty()) {
                for ((hk, _) in historyBoost) {
                    val tab = hk.indexOf('\t')
                    if (tab < 0) continue
                    val r = hk.substring(0, tab)
                    val w = hk.substring(tab + 1)
                    if (r == key) add(w, 8800, r)
                    else if (r.startsWith(key)) add(w, 6900 - r.length * 15, r)
                }
            }

            for (rc in readingCorrections) {
                if (rc.errReading == key) add(rc.word, 7600, key)
            }

            if (key.isNotEmpty() && groups.isNotEmpty()) {
                val gIdx = findReadingGroup(key)
                if (gIdx >= 0) {
                    hasExactMatch = true
                    val grp = groups[gIdx]
                    for (k in 0 until grp.count) {
                        val le = lexEntries[grp.offset + k]
                        val pathCost = getConnCost(0, le.lid) + le.cost + getConnCost(le.rid, 0)
                        add(le.surface, 9500 - (pathCost / 2).coerceAtMost(6200), key)
                    }
                }
            }

            var vit: ViterbiResult? = null
            if (key.length >= 2) {
                vit = runViterbiNBest(key, 12)
                val baseV = if (hasExactMatch) 7600 else 8600
                vit.nBest.forEachIndexed { i, w -> add(w, baseV - i * 160, key) }
                if (vit.firstClauseSurface.isNotEmpty() && vit.firstClauseChars in 1 until key.length) {
                    if (!seenFull.contains(vit.firstClauseSurface)) {
                        add(vit.firstClauseSurface, 6150, key.substring(0, vit.firstClauseChars), vit.firstClauseChars)
                    }
                }
            }

            if (key.isNotEmpty() && groups.isNotEmpty()) {
                val startIdx = findFirstPrefixGroup(key)
                if (startIdx >= 0) {
                    data class PHit(val surface: String, val reading: String, val score: Int)
                    val phits = ArrayList<PHit>()
                    var scannedGroups = 0
                    for (gi in startIdx until groups.size) {
                        if (scannedGroups++ >= 12000) break
                        val grp = groups[gi]
                        if (!grp.reading.startsWith(key)) break
                        if (grp.reading != key) {
                            val lenDelta = grp.reading.length - key.length
                            val take = minOf(grp.count, 3)
                            for (k in 0 until take) {
                                val le = lexEntries[grp.offset + k]
                                if (key.length == 1 && le.cost > 5500) continue
                                val pathCost = getConnCost(0, le.lid) + le.cost + getConnCost(le.rid, 0)
                                val sc = 7300 - (pathCost / 3).coerceAtMost(4200) - lenDelta * 25
                                phits.add(PHit(le.surface, grp.reading, sc))
                            }
                        }
                    }
                    phits.sortByDescending { it.score }
                    for (h in phits.take(32)) add(h.surface, h.score, h.reading)
                }
            }

            if (key.length >= 3 && vit != null && groups.isNotEmpty()) {
                class MultiPred(val prefixIdx: Int, val entryIdx: Int, val score: Int)
                val convPrefixes = ArrayList<String>()
                val mpreds = ArrayList<MultiPred>()
                val minSplit = maxOf(1, key.length - 6)
                for (p in (key.length - 1) downTo minSplit) {
                    val nodesAtP = vit.forwardNodes[p]
                    if (nodesAtP.isEmpty()) continue
                    val tail = key.substring(p)
                    val startIdx = findFirstPrefixGroup(tail)
                    if (startIdx < 0) continue

                    val prevNode = nodesAtP.minByOrNull { it.minCost }!!
                    val prefixVit = runViterbiNBest(key.substring(0, p), 1)
                    val convPrefix = prefixVit.nBest.firstOrNull() ?: key.substring(0, p)
                    val prefixIdx = convPrefixes.size
                    convPrefixes.add(convPrefix)

                    var scanned = 0
                    for (gi in startIdx until groups.size) {
                        if (scanned++ >= 12000) break
                        val grp = groups[gi]
                        if (!grp.reading.startsWith(tail)) break
                        if (grp.reading == tail) continue
                        val lenDelta = grp.reading.length - tail.length
                        val take = minOf(grp.count, 2)
                        for (k in 0 until take) {
                            val entryIdx = grp.offset + k
                            val le = lexEntries[entryIdx]
                            if (tail.length == 1 && le.cost > 5200) continue
                            val cc = getConnCost(prevNode.rid, le.lid)
                            if (cc > 6000) continue
                            val totalC = prevNode.minCost + cc + le.cost + lenDelta * 25
                            val sc = 7600 - (totalC / 4).coerceAtMost(4800)
                            mpreds.add(MultiPred(prefixIdx, entryIdx, sc))
                        }
                    }
                }
                mpreds.sortByDescending { it.score }
                for (m in mpreds.take(18)) add(convPrefixes[m.prefixIdx] + lexEntries[m.entryIdx].surface, m.score, key)
            }

            if (key.length >= 2 && suffixes.isNotEmpty() && groups.isNotEmpty()) {
                val gIdx = findReadingGroup(key)
                if (gIdx >= 0) {
                    val grp = groups[gIdx]
                    for (k in 0 until minOf(grp.count, 2)) {
                        val le = lexEntries[grp.offset + k]
                        for (suf in suffixes) {
                            val cc = getConnCost(le.rid, suf.lid)
                            if (cc < 3600 && le.cost < 5000) {
                                add(le.surface + suf.surface, 6500 - (cc + le.cost + suf.cost) / 6, key + suf.reading)
                            }
                        }
                    }
                }
            }

            if (pendingRomaji.isNotEmpty() && pendingRomaji.toString() != "n" && groups.isNotEmpty()) {
                val pStr = pendingRomaji.toString()
                val kanaPrefixes = romajiRules
                    .filter { it.first.startsWith(pStr) }
                    .sortedBy { it.first.length }
                    .map { committedHiragana.toString() + it.second }
                    .distinct()
                    .take(10)
                for (kp in kanaPrefixes) {
                    val sIdx = findFirstPrefixGroup(kp)
                    if (sIdx >= 0) {
                        var scanned = 0
                        for (gi in sIdx until groups.size) {
                            if (scanned++ >= 60) break
                            val grp = groups[gi]
                            if (!grp.reading.startsWith(kp)) break
                            val le = lexEntries[grp.offset]
                            val sc = (if (grp.reading == kp) 6800 else 6100) - (le.cost / 3).coerceAtMost(3000)
                            add(le.surface, sc, grp.reading)
                        }
                    } else if (kp.length >= 3) {
                        val kpVit = runViterbiNBest(kp, 1)
                        kpVit.nBest.firstOrNull()?.let { add(it, 6050, kp) }
                    }
                }
            }

            if (key == "きょう" || key == "あした" || key == "きのう" || key == "いま" || key == "ことし") {
                val cal = Calendar.getInstance()
                if (key == "あした") cal.add(Calendar.DAY_OF_MONTH, 1)
                else if (key == "きのう") cal.add(Calendar.DAY_OF_MONTH, -1)
                when (key) {
                    "いま" -> add(SimpleDateFormat("HH:mm", Locale.US).format(cal.time), 5200, key)
                    "ことし" -> add("${cal.get(Calendar.YEAR)}年", 5200, key)
                    else -> {
                        add("${cal.get(Calendar.MONTH) + 1}月${cal.get(Calendar.DAY_OF_MONTH)}日", 5200, key)
                        add(SimpleDateFormat("yyyy/MM/dd", Locale.US).format(cal.time), 5000, key)
                    }
                }
            }

            if (key.length <= 4) {
                singleKanji[key]?.let { ks ->
                    ks.take(20).forEachIndexed { idx, ch ->
                        add(ch.toString(), 3400 - idx * 30, key)
                    }
                }
            }

            val hira = if (pendingRomaji.toString() == "n") committedHiragana.toString() + "ん" else display
            add(hira, 4800, key)
            val kata = buildString {
                for (c in hira) append(if (c in '\u3041'..'\u3096') (c.code + 0x60).toChar() else c)
            }
            if (kata != hira) add(kata, 4700, key)
            val halfKata = hiraganaToHalfKatakana(hira)
            if (halfKata != hira && halfKata != kata) add(halfKata, 4500, key)
        } else {
            add(display, 8000, key)
            val lowerDisplay = display.lowercase(Locale.ROOT)
            if (lowerDisplay.isNotEmpty() && systemEn.isNotEmpty()) {
                class EnHit(val idx: Int, val score: Int)
                val prefixHits = ArrayList<EnHit>(64)
                var prefixHitCount = 0

                val startIdx = findFirstEnWithPrefix(lowerDisplay)
                if (startIdx >= 0) {
                    var scanned = 0
                    for (i in startIdx until systemEn.size) {
                        if (scanned++ >= 4000) break
                        val e = systemEn[i]
                        if (!e.lowerWord.startsWith(lowerDisplay)) break
                        prefixHitCount++
                        if (e.lowerWord == lowerDisplay) {
                            val adapted = applyEnglishCasing(e.word, display)
                            val sc = if (adapted != display) 8400 else 7900
                            prefixHits.add(EnHit(i, sc))
                        } else {
                            val lenDelta = e.lowerWord.length - lowerDisplay.length
                            val rankPenalty = (e.rank / 12).coerceAtMost(3200)
                            val sc = 7400 - rankPenalty - (lenDelta * 35).coerceAtMost(700)
                            prefixHits.add(EnHit(i, sc))
                        }
                    }
                    prefixHits.sortByDescending { it.score }
                    for (h in prefixHits.take(60)) {
                        val e = systemEn[h.idx]
                        add(applyEnglishCasing(e.word, display), h.score, key)
                    }
                }

                if (lowerDisplay.length >= 3 && prefixHitCount < 3) {
                    val fuzzyHits = ArrayList<EnHit>(32)
                    val dlen = lowerDisplay.length

                    fun scanBucket(lead: Char, sameFirstOnly: Boolean) {
                        val bIdx = findFirstEnWithPrefix(lead.toString())
                        if (bIdx < 0) return
                        for (i in bIdx until systemEn.size) {
                            val e = systemEn[i]
                            if (e.lowerWord.isEmpty() || e.lowerWord[0] != lead) break
                            val wlen = e.lowerWord.length
                            if (sameFirstOnly) {
                                if (wlen != dlen) continue
                                if (!e.lowerWord.regionMatches(1, lowerDisplay, 1, dlen - 1)) continue
                            } else {
                                if (wlen + 1 < dlen || wlen > dlen + 1) continue
                                if (!isDamerauDist1(lowerDisplay, e.lowerWord)) continue
                            }
                            val base = if (prefixHitCount == 0) 8200 else 7100
                            val penalty = (e.rank / 10).coerceAtMost(2600) + if (lead != lowerDisplay[0]) 120 else 0
                            fuzzyHits.add(EnHit(i, base - penalty))
                        }
                    }

                    val c0 = lowerDisplay[0]
                    if (c0 in 'a'..'z') scanBucket(c0, false)
                    val c1 = lowerDisplay[1]
                    if (c1 in 'a'..'z' && c1 != c0) scanBucket(c1, false)
                    if (fuzzyHits.size < 5 && c0 in 'a'..'z') {
                        for (nc in qwertyNeighbors(c0)) {
                            if (nc != c1) scanBucket(nc, true)
                        }
                    }
                    fuzzyHits.sortByDescending { it.score }
                    for (h in fuzzyHits.take(16)) {
                        val e = systemEn[h.idx]
                        add(applyEnglishCasing(e.word, display), h.score, key)
                    }
                }
            }
        }

        val sorted = scored.sortedByDescending { it.score }.take(120)
        lastCandidatesInternal = sorted.map { CandInternal(it.text, it.consumedChars) }
        return MozcCompositionState(display, sorted.map { it.text })
    }
}
