package com.antigravity.ime.normal

import com.antigravity.ime.normal.data.CustomDictEntryEntity
import com.antigravity.ime.normal.data.ImportExportManager
import com.antigravity.ime.normal.data.WordPos
import com.antigravity.ime.normal.mozc.JvmMozcBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MozcEngineTest {

    @Test
    fun wordPosMapsJapaneseAndEnglishLabels() {
        assertEquals(WordPos.NOUN, WordPos.fromAny("名詞"))
        assertEquals(WordPos.PERSON_NAME, WordPos.fromAny("人名"))
        assertEquals(WordPos.EMOTICON, WordPos.fromAny("顔文字"))
        assertEquals(WordPos.ABBREVIATION, WordPos.fromAny("短縮よみ"))
        assertEquals(WordPos.NOUN, WordPos.fromAny("unknown_pos"))
    }

    @Test
    fun romajiCompositionKanjiAndKatakanaFallbackWork() {
        val engine = JvmMozcBackend().apply {
            init(File("test_history.tsv"))
            setJapaneseMode(true)
        }
        "kyou".forEach { engine.inputChar(it) }
        val st = engine.inputChar('u')
        // "kyouu" -> let's test exact "kyou"
        engine.reset()
        var last = engine.inputChar('k')
        for (c in "you") last = engine.inputChar(c)
        assertEquals("きょう", last.composingDisplay)
        assertTrue(last.candidates.contains("今日"))
        assertTrue(last.candidates.contains("キョウ"))

        // Gemination: yatta -> やった
        engine.reset()
        for (c in "yatta") last = engine.inputChar(c)
        assertEquals("やった", last.composingDisplay)

        // n + consonant & nn -> ん
        engine.reset()
        for (c in "kanji") last = engine.inputChar(c)
        assertEquals("かんじ", last.composingDisplay)
        assertTrue(last.candidates.contains("漢字"))

        engine.reset()
        for (c in "nn") last = engine.inputChar(c)
        assertEquals("ん", last.composingDisplay)
    }

    @Test
    fun englishRealtimePredictiveSuggestionsWork() {
        val engine = JvmMozcBackend().apply {
            init(File("test_history.tsv"))
            setJapaneseMode(false)
        }
        var last = engine.inputChar('h')
        last = engine.inputChar('e')
        last = engine.inputChar('l')
        assertEquals("hel", last.composingDisplay)
        assertTrue(last.candidates.contains("hello"))
        assertTrue(last.candidates.contains("help"))
    }

    @Test
    fun customDictionaryInstantReloadSupportsHiraganaAndSymbols() {
        val engine = JvmMozcBackend().apply {
            init(File("test_history.tsv"))
            setJapaneseMode(true)
        }
        val entries = listOf(
            CustomDictEntryEntity(reading = "@m", word = "配信タグ", pos = WordPos.ABBREVIATION.mozcTag),
            CustomDictEntryEntity(reading = "iriam", word = "IRIAM縦書き", pos = WordPos.PROPER_NOUN.mozcTag),
            CustomDictEntryEntity(reading = "わこつ", word = "わこつです〜！", pos = WordPos.NOUN.mozcTag)
        )
        engine.reloadUserDictionary(entries)

        // Hiragana reading
        var st = engine.inputChar('w')
        for (c in "akotsu") st = engine.inputChar(c)
        assertEquals("わこつです〜！", st.candidates.first())

        // Symbol/Alphanumeric reading in English mode
        engine.reset()
        engine.setJapaneseMode(false)
        engine.inputChar('@')
        st = engine.inputChar('m')
        assertEquals("配信タグ", st.candidates.first())

        engine.reset()
        for (c in "iriam") st = engine.inputChar(c)
        assertEquals("IRIAM縦書き", st.candidates.first())
    }

    @Test
    fun learningHistoryBoostsSelectedCandidateAndClears() {
        val engine = JvmMozcBackend().apply {
            init(File("test_history.tsv"))
            setJapaneseMode(true)
            setLearningEnabled(true)
        }
        var st = engine.inputChar('k')
        for (c in "you") st = engine.inputChar(c)
        val kyoIdx = st.candidates.indexOf("京")
        assertTrue(kyoIdx >= 0)
        // Select "京" twice to boost it above "今日"
        assertEquals("京", engine.commitCandidate(kyoIdx))

        for (c in "kyou") st = engine.inputChar(c)
        assertEquals("京", engine.commitCandidate(st.candidates.indexOf("京")))

        for (c in "kyou") st = engine.inputChar(c)
        assertEquals("京", st.candidates.first())

        engine.clearHistory()
        assertEquals("きょう", engine.commitRawComposing())
    }

    @Test
    fun systemDictionaryLoadAndMultiClauseConversionWork() {
        val engine = JvmMozcBackend().apply {
            init(File("test_history.tsv"))
            setJapaneseMode(true)
            loadSystemDictionaries(
                jpTsv = "きょうは\t今日は\t500\nてんきが\t天気が\t600\nいいです\t良いです\t700\n",
                enTsv = "awesome\t10\nawfully\t20\n"
            )
        }
        var st = engine.inputChar('k')
        for (c in "youhatennkigaiidesu") st = engine.inputChar(c)
        assertEquals("きょうはてんきがいいです", st.composingDisplay)
        assertTrue(st.candidates.contains("今日は天気が良いです"))

        engine.reset()
        engine.setJapaneseMode(false)
        engine.inputChar('a')
        st = engine.inputChar('w')
        assertTrue(st.candidates.contains("awesome"))
        assertTrue(st.candidates.contains("awfully"))
    }

    @Test
    fun importManagerParsesGboardMsImeAndSkkFormats() {
        val mixed = """
            # Gboard / Mozc comment
            !Microsoft IME Dictionary Tool
            きょう	今日	名詞
            わこつ	わこつ！	感動詞
            ;; SKK-JISYO comment
            かんじ /漢字;kanji/感じ/
        """.trimIndent()
        val parsed = ImportExportManager.parseCustomDictTsv(mixed)
        assertEquals(4, parsed.size)
        assertTrue(parsed.any { it.reading == "きょう" && it.word == "今日" })
        assertTrue(parsed.any { it.reading == "わこつ" && it.word == "わこつ！" })
        assertTrue(parsed.any { it.reading == "かんじ" && it.word == "漢字" })
        assertTrue(parsed.any { it.reading == "かんじ" && it.word == "感じ" })
    }
}
