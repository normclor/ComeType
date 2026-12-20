package com.antigravity.ime.normal

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.antigravity.ime.normal.core.AutoInputMode
import com.antigravity.ime.normal.core.AutoInputResolver
import com.antigravity.ime.normal.core.BackgroundType
import com.antigravity.ime.normal.core.ClipboardHistoryStore
import com.antigravity.ime.normal.core.EnterActionHandler
import com.antigravity.ime.normal.core.ExtraDictManager
import com.antigravity.ime.normal.core.ExtraDictMeta
import com.antigravity.ime.normal.core.EnterDecision
import com.antigravity.ime.normal.core.FieldOverride
import com.antigravity.ime.normal.core.GridCellRole
import com.antigravity.ime.normal.core.GridHitTester
import com.antigravity.ime.normal.core.ImeMode
import com.antigravity.ime.normal.core.InputFieldClassifier
import com.antigravity.ime.normal.core.KeyboardProfile
import com.antigravity.ime.normal.core.Key1Mode
import com.antigravity.ime.normal.core.NormalPrefs
import com.antigravity.ime.normal.core.NormalPrefsSnapshot
import com.antigravity.ime.normal.core.RandomSelector
import com.antigravity.ime.normal.core.SpecialCharConfig
import com.antigravity.ime.normal.core.UndoTracker
import com.antigravity.ime.normal.ui.keyboard.QwertyHitTester
import com.antigravity.ime.normal.data.CustomDictEntryEntity
import com.antigravity.ime.normal.data.ImportExportManager
import com.antigravity.ime.normal.data.KaomojiPresetCatalog
import com.antigravity.ime.normal.data.TextCategoryEntity
import com.antigravity.ime.normal.data.TextPoolItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NormalImeCoreTest {

    @Test
    fun gridHitTesterIdentifiesKey2AtBottomLeftOnly() {
        val w = 900
        val h = 500
        for (row in 0 until 5) {
            for (col in 0 until 9) {
                val cell = GridHitTester.resolveCell(col * 100f + 50f, row * 100f + 50f, w, h)
                val expected = row * 9 + col
                assertEquals(expected, cell)
                if (row == 4 && col == 0) {
                    assertTrue(GridHitTester.isKey2(cell))
                } else {
                    assertFalse(GridHitTester.isKey2(cell))
                }
            }
        }
    }

    @Test
    fun specialCharsFollowVerticalNameJsAndNeverEmitStandardLf() {
        // Default newline is U+2029 (Paragraph Separator)
        val defaultNl = SpecialCharConfig.resolveNewline(
            SpecialCharConfig.NewlinePreset.U2029.id, ""
        )
        assertEquals("\u2029", defaultNl)
        assertFalse(defaultNl.contains("\n"))
        assertFalse(defaultNl.contains("\r"))

        // Prefix shift-prevention newline: U+0020 + U+200C + U+2029
        val prefixNl = SpecialCharConfig.resolveNewline(
            SpecialCharConfig.NewlinePreset.PREFIX_U2029.id, ""
        )
        assertEquals(" \u200C\u2029", prefixNl)

        // Custom newline rejects \n and \r, falling back to U+2029 if empty
        assertEquals("\u2029", SpecialCharConfig.resolveNewline("custom", "\n\r"))
        assertEquals("\u2028", SpecialCharConfig.resolveNewline("custom", "U+2028\n"))

        // Default whitespace is U+0020 + U+200C (shift-prevention space from vertical-name.js)
        val defaultWs = SpecialCharConfig.resolveWhitespace(
            SpecialCharConfig.WhitespacePreset.SPACE_ZWNJ.id, ""
        )
        assertEquals(" \u200C", defaultWs)

        // Full-width space U+3000
        assertEquals("\u3000", SpecialCharConfig.resolveWhitespace("u3000", ""))
    }

    @Test
    fun enterActionHandlerPreventsSendAndCommitsSpecialNewline() {
        // 1. Composing text -> commit composing only
        assertEquals(
            EnterDecision.CommitComposingOnly,
            EnterActionHandler.decide(
                hasComposingText = true,
                imeOptions = EditorInfo.IME_ACTION_SEND,
                allowSearchAction = true,
                specialNewline = "\u2029"
            )
        )

        // 2. Chat SEND / DONE -> never sends, always commits special newline
        assertEquals(
            EnterDecision.CommitSpecialNewline("\u2029"),
            EnterActionHandler.decide(
                hasComposingText = false,
                imeOptions = EditorInfo.IME_ACTION_SEND,
                allowSearchAction = true,
                specialNewline = "\u2029"
            )
        )
        assertEquals(
            EnterDecision.CommitSpecialNewline("\u2029"),
            EnterActionHandler.decide(
                hasComposingText = false,
                imeOptions = EditorInfo.IME_ACTION_DONE,
                allowSearchAction = false,
                specialNewline = "\u2029"
            )
        )

        // 3. SEARCH action: blocked by default, allowed when allowSearchAction=true
        assertEquals(
            EnterDecision.CommitSpecialNewline("\u2029"),
            EnterActionHandler.decide(
                hasComposingText = false,
                imeOptions = EditorInfo.IME_ACTION_SEARCH,
                allowSearchAction = false,
                specialNewline = "\u2029"
            )
        )
        assertEquals(
            EnterDecision.PerformSearchAction(EditorInfo.IME_ACTION_SEARCH),
            EnterActionHandler.decide(
                hasComposingText = false,
                imeOptions = EditorInfo.IME_ACTION_SEARCH,
                allowSearchAction = true,
                specialNewline = "\u2029"
            )
        )
    }

    @Test
    fun randomSelectorHandlesEmptyAndConsecutiveAvoidance() {
        assertNull(RandomSelector.select(emptyList(), avoidConsecutive = true, lastChosen = null))
        assertEquals("only", RandomSelector.select(listOf("only"), true, "only"))

        val pool = listOf("A", "B")
        var prev: String? = "A"
        repeat(50) {
            val next = RandomSelector.select(pool, avoidConsecutive = true, lastChosen = prev)!!
            assertNotEquals(prev, next)
            prev = next
        }
    }

    @Test
    fun undoTrackerHandlesUtf16SurrogatePairsAndSpecialChars() {
        val tracker = UndoTracker(capacity = 3)
        val emojiText = "🎀\u2029" // surrogate pair (2) + U+2029 (1) = 3 UTF-16 code units
        tracker.recordCommit("a")
        tracker.recordCommit(emojiText)
        assertEquals(3, tracker.popLastLength())
        assertEquals(1, tracker.popLastLength())
        assertNull(tracker.popLastLength())
    }

    @Test
    fun inputFieldClassifierForcesOverridesOnPasswordAndNumberFields() {
        assertEquals(
            FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE,
            InputFieldClassifier.classify(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        )
        assertEquals(
            FieldOverride.FORCE_MOZC_SYMBOL_NUMBER,
            InputFieldClassifier.classify(InputType.TYPE_CLASS_NUMBER)
        )
        assertEquals(
            FieldOverride.FORCE_MOZC_SYMBOL_NUMBER,
            InputFieldClassifier.classify(InputType.TYPE_CLASS_PHONE)
        )
        assertEquals(
            FieldOverride.NONE,
            InputFieldClassifier.classify(InputType.TYPE_CLASS_TEXT)
        )
    }

    @Test
    fun importExportJsonAndGboardTsvRoundTrip() {
        val cats = listOf(TextCategoryEntity(id = 10, name = "配信", sortOrder = 0))
        val items = listOf(
            TextPoolItemEntity(id = 1, categoryId = 10, text = "わこつ\u2029", isSelectedForKey1Random = true),
            TextPoolItemEntity(id = 2, categoryId = null, text = " \u200C", isSelectedForKey1Random = false)
        )
        val json = ImportExportManager.exportTextPoolJson(cats, items, fixedItemId = 1)
        val parsed = ImportExportManager.parseTextPoolJson(json)
        assertEquals(1, parsed.categories.size)
        assertEquals(2, parsed.items.size)
        assertEquals(0, parsed.fixedItemIndex)
        assertEquals("わこつ\u2029", parsed.items[0].text)

        val dict = listOf(
            CustomDictEntryEntity(reading = "@m", word = "配信用定型文", pos = "短縮よみ"),
            CustomDictEntryEntity(reading = "しらす", word = "しらす🎀", pos = "人名")
        )
        val tsv = ImportExportManager.exportCustomDictTsv(dict)
        val parsedDict = ImportExportManager.parseCustomDictTsv(tsv)
        assertEquals(2, parsedDict.size)
        assertEquals("@m", parsedDict[0].reading)
        assertEquals("短縮よみ", parsedDict[0].pos)
        assertEquals("しらす🎀", parsedDict[1].word)
    }

    @Test
    fun gridTapDispatchLatencyIsSubMillisecond() {
        val pool = listOf("あ", "い", "う", "え", "お")
        var hits = 0
        val startNs = System.nanoTime()
        val iterations = 10_000
        for (i in 0 until iterations) {
            val cell = GridHitTester.resolveCell((i % 900).toFloat(), (i % 500).toFloat(), 900, 500)
            if (GridHitTester.isKey2(cell)) {
                RandomSelector.select(pool, avoidConsecutive = true, lastChosen = "あ")
            } else {
                RandomSelector.select(pool, avoidConsecutive = false, lastChosen = null)
            }
            hits++
        }
        val avgMs = ((System.nanoTime() - startNs) / 1_000_000.0) / iterations
        assertEquals(iterations, hits)
        assertTrue("Average dispatch latency was $avgMs ms (expected < 1.0 ms)", avgMs < 1.0)
    }

    @Test
    fun perKeyCustomTextOverridesKey1AndKey2WhenPresent() {
        val perKey = MutableList(GridHitTester.TOTAL_CELLS) { "" }
        perKey[0] = "上段左"
        perKey[GridHitTester.KEY2_INDEX] = "キー2上書き"

        fun resolve(cell: Int): String {
            val custom = perKey.getOrNull(cell)
            if (!custom.isNullOrEmpty()) return custom
            return if (GridHitTester.isKey2(cell)) "KEY2_FALLBACK" else "KEY1_FALLBACK"
        }

        assertEquals("上段左", resolve(0))
        assertEquals("KEY1_FALLBACK", resolve(1))
        assertEquals("キー2上書き", resolve(GridHitTester.KEY2_INDEX))
    }

    @Test
    fun kaomojiPresetCatalogParsesAndFilters() {
        val assetFile = File("src/main/assets/kaomoji_presets.json")
        assertTrue("Expected bundled kaomoji_presets.json at ${assetFile.absolutePath}", assetFile.exists())
        val categories = KaomojiPresetCatalog.parseJson(assetFile.readText(Charsets.UTF_8))
        assertTrue("Expected >= 30 merged categories, got ${categories.size}", categories.size >= 30)
        val total = categories.sumOf { it.items.size }
        assertTrue("Expected > 1200 kaomoji entries, got $total", total > 1200)

        val kawaii = KaomojiPresetCatalog.filter(categories, "かわいい", "")
        assertTrue(kawaii.isNotEmpty())
        val catSearch = KaomojiPresetCatalog.filter(categories, null, "かわいい")
        assertTrue(catSearch.containsAll(kawaii))
    }

    @Test
    fun normalPrefsJsonRoundTripWorks() {
        val perKey = MutableList(GridHitTester.MAX_TOTAL_CELLS) { "" }
        perKey[0] = "先頭キー"
        perKey[36] = "左下上書き"
        val roles = GridHitTester.defaultRoles(3, 4).toMutableList()
        roles[0] = GridCellRole.BACKSPACE
        roles[11] = GridCellRole.ENTER
        val orig = NormalPrefsSnapshot(
            lastImeMode = ImeMode.MOZC,
            lastMozcJapanese = false,
            key1Mode = Key1Mode.SELECTED_RANDOM,
            fixedItemId = 42L,
            avoidConsecutiveDuplicate = true,
            newlinePresetId = SpecialCharConfig.NewlinePreset.PREFIX_U2029.id,
            customNewlineSpec = "\\u2028",
            whitespacePresetId = SpecialCharConfig.WhitespacePreset.IDEOGRAPHIC.id,
            customWhitespaceSpec = "\\u3000",
            allowSearchAction = true,
            learningEnabled = false,
            backgroundType = BackgroundType.IMAGE,
            backgroundMediaPath = "/data/user/0/bg.png",
            keyAlphaPercent = 65,
            heightPortraitDp = 240,
            heightLandscapeDp = 165,
            bottomOffsetDp = 12,
            ultraFastRenderMode = true,
            gridRows = 3,
            gridCols = 4,
            cellRoles = roles,
            perKeyTexts = perKey,
            autoInputMode = AutoInputMode.CUSTOM_RANDOM,
            autoFixedText = "自動テスト",
            autoCustomRandomLines = listOf("候補A", "候補B"),
            autoReduceKeyboardRender = true
        )
        val restored = NormalPrefs.deserializeSnapshot(NormalPrefs.serializeSnapshot(orig))
        val expected = orig.copy(profiles = listOf(NormalPrefs.snapshotToProfile(orig, "default", "デフォルト")))
        assertEquals(expected, restored)
    }

    @Test
    fun autoInputResolverCoversAllModesAndGuards() {
        assertNull(
            AutoInputResolver.resolve(
                isRestarting = true,
                fieldOverride = FieldOverride.NONE,
                mode = AutoInputMode.FIXED,
                autoFixedText = "固定",
                poolFixedText = null,
                poolSelectedRandom = emptyList(),
                poolAllRandom = emptyList(),
                customRandomLines = emptyList(),
                avoidConsecutive = false,
                lastChosen = null
            )
        )
        assertNull(
            AutoInputResolver.resolve(
                isRestarting = false,
                fieldOverride = FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE,
                mode = AutoInputMode.FIXED,
                autoFixedText = "固定",
                poolFixedText = null,
                poolSelectedRandom = emptyList(),
                poolAllRandom = emptyList(),
                customRandomLines = emptyList(),
                avoidConsecutive = false,
                lastChosen = null
            )
        )
        assertEquals(
            "プール固定",
            AutoInputResolver.resolve(
                isRestarting = false,
                fieldOverride = FieldOverride.NONE,
                mode = AutoInputMode.FIXED,
                autoFixedText = "",
                poolFixedText = "プール固定",
                poolSelectedRandom = emptyList(),
                poolAllRandom = emptyList(),
                customRandomLines = emptyList(),
                avoidConsecutive = false,
                lastChosen = null
            )
        )
        assertEquals(
            "選択B",
            AutoInputResolver.resolve(
                isRestarting = false,
                fieldOverride = FieldOverride.NONE,
                mode = AutoInputMode.SELECTED_RANDOM,
                autoFixedText = "",
                poolFixedText = null,
                poolSelectedRandom = listOf("選択A", "選択B"),
                poolAllRandom = listOf("全1"),
                customRandomLines = emptyList(),
                avoidConsecutive = true,
                lastChosen = "選択A"
            )
        )
        assertEquals(
            "専用2",
            AutoInputResolver.resolve(
                isRestarting = false,
                fieldOverride = FieldOverride.NONE,
                mode = AutoInputMode.CUSTOM_RANDOM,
                autoFixedText = "",
                poolFixedText = null,
                poolSelectedRandom = emptyList(),
                poolAllRandom = emptyList(),
                customRandomLines = listOf("専用1", "専用2"),
                avoidConsecutive = true,
                lastChosen = "専用1"
            )
        )
    }

    @Test
    fun dynamicGridHitTesterSupports1x1To8x12() {
        assertEquals(0, GridHitTester.resolveCell(450f, 250f, 900, 500, rows = 1, cols = 1))
        assertEquals(0, GridHitTester.resolveCell(50f, 50f, 1200, 800, rows = 8, cols = 12))
        assertEquals(95, GridHitTester.resolveCell(1190f, 790f, 1200, 800, rows = 8, cols = 12))
        assertEquals(8, GridHitTester.defaultKey2Index(3, 4))
    }

    @Test
    fun qwertyHitTesterResolvesAllLayersFast() {
        val jpRows = QwertyHitTester.buildRows(isJapanese = true, isSymbolLayer = false, isShifted = false)
        val qKey = QwertyHitTester.resolveKey(10f, 10f, 1000, 400, jpRows)
        assertEquals("q", qKey?.label)
        val enterKey = QwertyHitTester.resolveKey(950f, 380f, 1000, 400, jpRows)
        assertEquals(QwertyHitTester.KeyAction.ENTER, enterKey?.action)
        val spaceKey = QwertyHitTester.resolveKey(500f, 380f, 1000, 400, jpRows)
        assertEquals(QwertyHitTester.KeyAction.SPACE, spaceKey?.action)

        val symRows = QwertyHitTester.buildRows(isJapanese = false, isSymbolLayer = true, isShifted = false)
        assertEquals("1", QwertyHitTester.resolveKey(10f, 10f, 1000, 400, symRows)?.label)
    }

    @Test
    fun keyboardProfileSerializationAndSwitchingRoundTrip() {
        val p1 = KeyboardProfile(
            id = "p1",
            name = "IRIAM",
            gridRows = 4,
            gridCols = 6,
            perKeyTexts = List(GridHitTester.MAX_TOTAL_CELLS) { idx -> if (idx == 0) "わこつ！" else "" }
        )
        val p2 = KeyboardProfile(
            id = "p2",
            name = "YouTube",
            gridRows = 5,
            gridCols = 9,
            ultraFastRenderMode = true
        )
        val snap = NormalPrefsSnapshot(
            lastImeMode = com.antigravity.ime.normal.core.ImeMode.GRID,
            lastMozcJapanese = true,
            key1Mode = com.antigravity.ime.normal.core.Key1Mode.FIXED,
            fixedItemId = -1L,
            avoidConsecutiveDuplicate = false,
            newlinePresetId = SpecialCharConfig.NewlinePreset.U2029.id,
            customNewlineSpec = "\\u2029",
            whitespacePresetId = SpecialCharConfig.WhitespacePreset.SPACE_ZWNJ.id,
            customWhitespaceSpec = "\\u0020\\u200C",
            allowSearchAction = false,
            learningEnabled = true,
            backgroundType = com.antigravity.ime.normal.core.BackgroundType.DARK,
            backgroundMediaPath = null,
            keyAlphaPercent = 78,
            heightPortraitDp = 250,
            heightLandscapeDp = 170,
            activeProfileId = "p1",
            profiles = listOf(p1, p2)
        )
        val json = NormalPrefs.serializeSnapshot(snap)
        val restored = NormalPrefs.deserializeSnapshot(json)
        assertEquals(2, restored.profiles.size)
        assertEquals("p1", restored.activeProfileId)
        assertEquals("IRIAM", restored.activeProfileName)

        val switched = NormalPrefs.applyProfileToSnapshot(restored, restored.profiles[1])
        assertEquals("p2", switched.activeProfileId)
        assertEquals(5, switched.gridRows)
        assertEquals(9, switched.gridCols)
        assertTrue(switched.ultraFastRenderMode)
    }

    @Test
    fun clipboardHistoryStoreDeduplicatesPinsAndRoundTrips() {
        var list = ClipboardHistoryStore.addOrBump(emptyList(), "first", nowMs = 100L)
        list = ClipboardHistoryStore.addOrBump(list, "second", nowMs = 200L)
        list = ClipboardHistoryStore.addOrBump(list, "first", nowMs = 300L)
        assertEquals(2, list.size)
        assertEquals("first", list[0].text)

        val secondId = list[1].id
        list = ClipboardHistoryStore.togglePin(list, secondId)
        assertTrue(list[0].pinned)
        assertEquals("second", list[0].text)

        val restored = ClipboardHistoryStore.deserialize(ClipboardHistoryStore.serialize(list))
        assertEquals(2, restored.size)
        assertEquals("second", restored[0].text)
        assertTrue(restored[0].pinned)

        val cleared = ClipboardHistoryStore.clearUnpinned(restored)
        assertEquals(1, cleared.size)
        assertEquals("second", cleared[0].text)
    }

    @Test
    fun extraDictManagerParsesNeologdSkkAndTsvAndRoundTripsIndex() {
        val (fmt1, neologd) = ExtraDictManager.parseLineToTsv(
            "初音ミク,1288,1288,2500,名詞,固有名詞,人名,一般,*,*,初音ミク,ハツネミク,ハツネミク"
        )
        assertEquals("NEologd/MeCab", fmt1)
        assertEquals(1, neologd.size)
        assertEquals("はつねみく", neologd[0].first)
        assertEquals("初音ミク", neologd[0].second)

        val (fmt2, skk) = ExtraDictManager.parseLineToTsv("しらす /しらす🎀;推し/白子/")
        assertEquals("SKK", fmt2)
        assertEquals(2, skk.size)
        assertEquals("しらす🎀", skk[0].second)
        assertEquals("白子", skk[1].second)

        val (fmt3, tsv) = ExtraDictManager.parseLineToTsv("こめたいぷ\tC₀meType\t100")
        assertEquals("TSV", fmt3)
        assertEquals("C₀meType", tsv[0].second)
        assertEquals(100, tsv[0].third)

        val metas = listOf(
            ExtraDictMeta("ed_1", "NEologd人名", "NEologd/MeCab", "ed_1.tsv", 12000, enabled = true, installedAtMs = 1000L)
        )
        val restored = ExtraDictManager.deserializeIndex(ExtraDictManager.serializeIndex(metas))
        assertEquals(metas, restored)
    }

    @Test
    fun jvmMozcBackendLoadsExtraDictionaryFromFile() {
        val tmp = File.createTempFile("extra_proper", ".tsv")
        try {
            tmp.writeText("にじさんじ\tにじさんじ\t100\n", Charsets.UTF_8)
            val backend = com.antigravity.ime.normal.mozc.JvmMozcBackend()
            backend.loadSystemDictionariesWithFiles("", "", listOf(tmp.absolutePath))
            var st = backend.inputChar('n')
            for (c in "ijisannji") st = backend.inputChar(c)
            assertTrue(st.candidates.contains("にじさんじ"))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun jvmMozcBackendHandlesMultiWordClausesAndTailPredictions() {
        val backend = com.antigravity.ime.normal.mozc.JvmMozcBackend()
        val sampleDict = """
            きょう	今日	100
            は	葉	500
            てんき	天気	100
            にほんご	日本語	100
            へんかん	変換	100
            ありがとう	ありがとう	100
        """.trimIndent()
        backend.loadSystemDictionaries(sampleDict, "")

        // 1. Multi-word conversion keeping particle "は" as Hiragana
        backend.reset()
        var st = backend.inputChar('k')
        for (c in "youhatennki") st = backend.inputChar(c)
        assertTrue(
            "Expected 今日は天気 in ${st.candidates}",
            st.candidates.contains("今日は天気")
        )

        // 2. Multi-word conversion with "の" particle
        backend.reset()
        st = backend.inputChar('n')
        for (c in "ihonngonohennkann") st = backend.inputChar(c)
        assertTrue(
            "Expected 日本語の変換 in ${st.candidates}",
            st.candidates.contains("日本語の変換")
        )

        // 3. Multi-word + tail predictive completion ("きょうのて" -> "今日の天気")
        backend.reset()
        st = backend.inputChar('k')
        for (c in "younot") st = backend.inputChar(c)
        st = backend.inputChar('e')
        assertTrue(
            "Expected 今日の天気 in ${st.candidates}",
            st.candidates.contains("今日の天気")
        )

        // 4. Pending-romaji consonant prefix expansion ("arigat" -> "ありがとう")
        backend.reset()
        st = backend.inputChar('a')
        for (c in "rigat") st = backend.inputChar(c)
        assertTrue(
            "Expected ありがとう in ${st.candidates}",
            st.candidates.contains("ありがとう")
        )
    }

    @Test
    fun extraDictManagerSupportsExtendedFormatsCharsetsAndArchives() {
        // 1. Mozc OSS 5-col TSV
        val (fmtMozc, mozc) = ExtraDictManager.parseLineToTsv("とうきょう\t1851\t1851\t2100\t東京")
        assertEquals("Mozc OSS", fmtMozc)
        assertEquals(Triple("とうきょう", "東京", 2100), mozc.single())

        // 2. SudachiDict 18-col CSV (with quoted comma)
        val sudachiLine = "\"令和,記念\",1285,1285,3500,令和記念,名詞,固有名詞,一般,*,*,*,レイワキネン,令和記念,*,A,*,*,*"
        val (fmtSudachi, sudachi) = ExtraDictManager.parseLineToTsv(sudachiLine)
        assertEquals("SudachiDict CSV", fmtSudachi)
        assertEquals("れいわきねん", sudachi[0].first)
        assertEquals("令和,記念", sudachi[0].second)

        // 3. UniDic 17-col CSV
        val unidicLine = "吾輩,4786,4786,5200,名詞,普通名詞,一般,*,*,*,ワガハイ,ワガハイ,吾輩,ワガハイ,和,*,*,*"
        val (fmtUnidic, unidic) = ExtraDictManager.parseLineToTsv(unidicLine)
        assertEquals("UniDic CSV", fmtUnidic)
        assertEquals("わがはい", unidic[0].first)
        assertEquals("吾輩", unidic[0].second)

        // 4. Japan Post KEN_ALL.CSV
        val kenAll = "13101,\"100  \",\"1000001\",ﾄｳｷｮｳﾄ,ﾁﾖﾀﾞｸ,ﾁﾖﾀﾞ,\"東京都\",\"千代田区\",\"千代田（次のビルを除く）\",1,0,1,0,0,0"
        val (fmtPostal, postal) = ExtraDictManager.parseLineToTsv(kenAll)
        assertEquals("郵便番号CSV", fmtPostal)
        assertEquals(2, postal.size)
        assertEquals("1000001", postal[0].first)
        assertEquals("100-0001", postal[1].first)
        assertEquals("東京都千代田区千代田", postal[0].second)

        // 5. SKK okuri-ari skip & Lisp (concat "...") decode
        val (fmtOkuri, okuri) = ExtraDictManager.parseLineToTsv("たべr /食べ/")
        assertEquals("", fmtOkuri)
        assertTrue(okuri.isEmpty())

        val (fmtSkkConcat, skkConcat) = ExtraDictManager.parseLineToTsv("すらっしゅ /(concat \"a\\057b\\073c\")/")
        assertEquals("SKK", fmtSkkConcat)
        assertEquals("a/b;c", skkConcat[0].second)

        // 6. macOS .plist XML
        val plistXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <plist version="1.0"><array>
              <dict><key>phrase</key><string>お疲れ様です！</string><key>shortcut</key><string>おつ</string></dict>
              <dict><key>phrase</key><string>A &amp; B</string><key>shortcut</key><string>えーびー</string></dict>
            </array></plist>
        """.trimIndent()
        val plistEntries = ExtraDictManager.parsePlistXml(plistXml)
        assertEquals(2, plistEntries.size)
        assertEquals("おつ", plistEntries[0].first)
        assertEquals("お疲れ様です！", plistEntries[0].second)
        assertEquals("A & B", plistEntries[1].second)

        // 7. Charset auto-detection (UTF-8, UTF-16LE BOM, EUC-JP, Shift_JIS/MS932)
        assertEquals(Charsets.UTF_8, ExtraDictManager.detectCharset("とうきょう\t東京\n".toByteArray(Charsets.UTF_8)))
        val msImeBytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "!Microsoft IME Dictionary Tool\nきょう\t今日\t名詞\n".toByteArray(Charsets.UTF_16LE)
        assertEquals(Charsets.UTF_16LE, ExtraDictManager.detectCharset(msImeBytes))
        val eucBytes = ";; okuri-nasi entries.\nとうきょう /東京/\n".toByteArray(java.nio.charset.Charset.forName("EUC-JP"))
        assertEquals("EUC-JP", ExtraDictManager.detectCharset(eucBytes).name())
        val sjisBytes = "!!ATOK_TANGO_TEXT_HEADER\nきょう\t今日\t名詞\n".toByteArray(java.nio.charset.Charset.forName("MS932"))
        val sjisDetected = ExtraDictManager.detectCharset(sjisBytes).name()
        val sjisLow = sjisDetected.lowercase()
        assertTrue("Expected Shift_JIS/MS932, got $sjisDetected", sjisLow.contains("31j") || sjisLow.contains("shift") || sjisLow.contains("932"))

        // 8. End-to-end .zip streaming (Gboard PersonalDictionary.zip) & EUC-JP SKK okuri-ari section skip
        val zipBaos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(zipBaos).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("dictionary.txt"))
            zos.write("# Gboard Dictionary version:1\nこめたいぷ\tC₀meType\tja-JP\n".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        val zipOut = ArrayList<Triple<String, String, Int>>()
        val (zipFmt, zipCnt) = ExtraDictManager.parseStreamToEntries(java.io.ByteArrayInputStream(zipBaos.toByteArray())) { r, w, c ->
            zipOut.add(Triple(r, w, c))
        }
        assertEquals("Gboard", zipFmt)
        assertEquals(1, zipCnt)
        assertEquals("C₀meType", zipOut[0].second)

        val skkStreamBytes = (
            ";; okuri-ari entries.\n" +
                "おくr /送/\n" +
                ";; okuri-nasi entries.\n" +
                "とうきょう /東京/\n"
            ).toByteArray(java.nio.charset.Charset.forName("EUC-JP"))
        val skkOut = ArrayList<Triple<String, String, Int>>()
        val (skkFmt, skkCnt) = ExtraDictManager.parseStreamToEntries(java.io.ByteArrayInputStream(skkStreamBytes)) { r, w, c ->
            skkOut.add(Triple(r, w, c))
        }
        assertEquals("SKK", skkFmt)
        assertEquals(1, skkCnt)
        assertEquals("東京", skkOut[0].second)
    }

    @Test
    fun imfSendDispatcherAutoSendPrefsAndEnhancedQwertyLayoutWork() {
        // 1. ImfSendDispatcher.resolveSendAction
        val sendOpt = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        val goOpt = android.view.inputmethod.EditorInfo.IME_ACTION_GO
        val searchOpt = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        val doneOpt = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
        val noEnterOpt = sendOpt or android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
        assertEquals(sendOpt, com.antigravity.ime.normal.core.ImfSendDispatcher.resolveSendAction(sendOpt))
        assertEquals(goOpt, com.antigravity.ime.normal.core.ImfSendDispatcher.resolveSendAction(goOpt))
        assertEquals(searchOpt, com.antigravity.ime.normal.core.ImfSendDispatcher.resolveSendAction(searchOpt))
        assertEquals(doneOpt, com.antigravity.ime.normal.core.ImfSendDispatcher.resolveSendAction(doneOpt))
        assertEquals(sendOpt, com.antigravity.ime.normal.core.ImfSendDispatcher.resolveSendAction(noEnterOpt))
        assertEquals(sendOpt, com.antigravity.ime.normal.core.ImfSendDispatcher.resolveSendAction(android.view.inputmethod.EditorInfo.IME_ACTION_NONE))

        // 2. NormalPrefs autoSendEnabled / autoSendDelayMs round-trip
        val updated = NormalPrefsSnapshot(
            lastImeMode = ImeMode.GRID,
            lastMozcJapanese = true,
            key1Mode = Key1Mode.FIXED,
            fixedItemId = -1L,
            avoidConsecutiveDuplicate = false,
            newlinePresetId = SpecialCharConfig.NewlinePreset.U2029.id,
            customNewlineSpec = "\\u2029",
            whitespacePresetId = SpecialCharConfig.WhitespacePreset.SPACE_ZWNJ.id,
            customWhitespaceSpec = "\\u0020\\u200C",
            allowSearchAction = false,
            learningEnabled = true,
            backgroundType = BackgroundType.DARK,
            backgroundMediaPath = null,
            keyAlphaPercent = 78,
            heightPortraitDp = 250,
            heightLandscapeDp = 170,
            autoSendEnabled = true,
            autoSendDelayMs = 100
        )
        val restored = NormalPrefs.deserializeSnapshot(NormalPrefs.serializeSnapshot(updated))
        assertEquals(true, restored.autoSendEnabled)
        assertEquals(100, restored.autoSendDelayMs)

        // 3. QwertyHitTester symbol page 2 and Caps Lock
        val sym2 = com.antigravity.ime.normal.ui.keyboard.QwertyHitTester.buildRows(
            isJapanese = true,
            isSymbolLayer = true,
            isShifted = false,
            symbolPage = 1
        )
        assertTrue(sym2[0].any { it.label == "「" } && sym2[0].any { it.label == "」" })
        assertTrue(sym2[1].any { it.label == "=" } && sym2[1].any { it.label == "<" })
        assertTrue(sym2[2].any { it.label == "123" })

        val caps = com.antigravity.ime.normal.ui.keyboard.QwertyHitTester.buildRows(
            isJapanese = false,
            isSymbolLayer = false,
            isShifted = true,
            symbolPage = 0,
            isCapsLocked = true
        )
        assertEquals("⇪", caps[2].first().label)
        assertEquals("Q", caps[0].first().label)
    }

    @Test
    fun autoSendAppFilterFlick12KeyNumberRowAndPrefsRoundTripWork() {
        // 1. AutoSendAppFilter
        val pkgs = com.antigravity.ime.normal.core.AutoSendAppFilter.normalizePackages(
            listOf(" com.example.chat ", "", "com.example.stream", "com.example.chat")
        )
        assertEquals(listOf("com.example.chat", "com.example.stream"), pkgs)
        val pkgSet = pkgs.toSet()
        assertFalse(
            com.antigravity.ime.normal.core.AutoSendAppFilter.shouldAutoSend(
                false, com.antigravity.ime.normal.core.AutoSendFilterMode.ALL, pkgSet, "com.example.chat"
            )
        )
        assertTrue(
            com.antigravity.ime.normal.core.AutoSendAppFilter.shouldAutoSend(
                true, com.antigravity.ime.normal.core.AutoSendFilterMode.ALL, pkgSet, "com.other"
            )
        )
        assertTrue(
            com.antigravity.ime.normal.core.AutoSendAppFilter.shouldAutoSend(
                true, com.antigravity.ime.normal.core.AutoSendFilterMode.ALLOWLIST, pkgSet, "com.example.chat"
            )
        )
        assertFalse(
            com.antigravity.ime.normal.core.AutoSendAppFilter.shouldAutoSend(
                true, com.antigravity.ime.normal.core.AutoSendFilterMode.ALLOWLIST, pkgSet, "com.other"
            )
        )
        assertFalse(
            com.antigravity.ime.normal.core.AutoSendAppFilter.shouldAutoSend(
                true, com.antigravity.ime.normal.core.AutoSendFilterMode.BLOCKLIST, pkgSet, "com.example.stream"
            )
        )
        assertTrue(
            com.antigravity.ime.normal.core.AutoSendAppFilter.shouldAutoSend(
                true, com.antigravity.ime.normal.core.AutoSendFilterMode.BLOCKLIST, pkgSet, "com.other"
            )
        )

        // 2. NormalPrefs round-trip for app filter + layout + number row + one-handed + emoji
        val snap = NormalPrefsSnapshot(
            lastImeMode = ImeMode.MOZC,
            lastMozcJapanese = true,
            key1Mode = Key1Mode.FIXED,
            fixedItemId = -1L,
            avoidConsecutiveDuplicate = false,
            newlinePresetId = SpecialCharConfig.NewlinePreset.U2029.id,
            customNewlineSpec = "\\u2029",
            whitespacePresetId = SpecialCharConfig.WhitespacePreset.SPACE_ZWNJ.id,
            customWhitespaceSpec = "\\u0020\\u200C",
            allowSearchAction = false,
            learningEnabled = true,
            backgroundType = BackgroundType.DARK,
            backgroundMediaPath = null,
            keyAlphaPercent = 78,
            heightPortraitDp = 250,
            heightLandscapeDp = 170,
            autoSendEnabled = true,
            autoSendDelayMs = 50,
            autoSendFilterMode = com.antigravity.ime.normal.core.AutoSendFilterMode.ALLOWLIST,
            autoSendFilterPackages = listOf("com.example.chat"),
            lastAutoPackageName = "com.example.stream",
            jpInputLayout = "flick12",
            showNumberRow = false,
            oneHandedMode = "right",
            autoSpacePeriodEn = false,
            recentEmojis = listOf("😊", "🔥")
        )
        val restored = NormalPrefs.deserializeSnapshot(NormalPrefs.serializeSnapshot(snap))
        assertEquals(com.antigravity.ime.normal.core.AutoSendFilterMode.ALLOWLIST, restored.autoSendFilterMode)
        assertEquals(listOf("com.example.chat"), restored.autoSendFilterPackages)
        assertEquals("com.example.stream", restored.lastAutoPackageName)
        assertEquals("flick12", restored.jpInputLayout)
        assertFalse(restored.showNumberRow)
        assertEquals("right", restored.oneHandedMode)
        assertFalse(restored.autoSpacePeriodEn)
        assertEquals(listOf("😊", "🔥"), restored.recentEmojis)

        // 3. Flick12KeyLayout directions & dakuten/handakuten/small cycles
        val aRow = listOf("あ", "い", "う", "え", "お")
        assertEquals("あ", com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.resolveFlickChar(aRow, 0f, 0f, 24f))
        assertEquals("い", com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.resolveFlickChar(aRow, -40f, 0f, 24f))
        assertEquals("う", com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.resolveFlickChar(aRow, 0f, -40f, 24f))
        assertEquals("え", com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.resolveFlickChar(aRow, 40f, 0f, 24f))
        assertEquals("お", com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.resolveFlickChar(aRow, 0f, 40f, 24f))
        assertEquals('が', com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.cycleDakutenSmall('か'))
        assertEquals('ば', com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.cycleDakutenSmall('は'))
        assertEquals('ぱ', com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.cycleDakutenSmall('ば'))
        assertEquals('は', com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.cycleDakutenSmall('ぱ'))
        assertEquals('っ', com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.cycleDakutenSmall('つ'))
        assertEquals('づ', com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.cycleDakutenSmall('っ'))
        assertEquals('ゔ', com.antigravity.ime.normal.ui.keyboard.Flick12KeyLayout.cycleDakutenSmall('ぅ'))

        // 4. QwertyHitTester number row & longPressChar
        val withNum = com.antigravity.ime.normal.ui.keyboard.QwertyHitTester.buildRows(
            isJapanese = false,
            isSymbolLayer = false,
            isShifted = false,
            showNumberRow = true
        )
        assertEquals(5, withNum.size)
        assertEquals("1", withNum[0].first().label)
        assertEquals("0", withNum[0].last().label)
        val noNum = com.antigravity.ime.normal.ui.keyboard.QwertyHitTester.buildRows(
            isJapanese = false,
            isSymbolLayer = false,
            isShifted = false,
            showNumberRow = false
        )
        assertEquals("1", com.antigravity.ime.normal.ui.keyboard.QwertyHitTester.longPressChar(noNum[0][0], false))
        assertEquals(null, com.antigravity.ime.normal.ui.keyboard.QwertyHitTester.longPressChar(withNum[1][0], true))
        assertEquals("?", com.antigravity.ime.normal.ui.keyboard.QwertyHitTester.longPressChar(noNum[3][1], false))
    }
}
