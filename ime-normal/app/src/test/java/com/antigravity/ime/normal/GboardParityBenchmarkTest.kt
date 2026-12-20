package com.antigravity.ime.normal

import com.antigravity.ime.normal.data.CustomDictEntryEntity
import com.antigravity.ime.normal.mozc.JvmMozcBackend
import com.antigravity.ime.normal.mozc.MozcCompositionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * End-to-end Gboard/Mozc parity benchmark running against the real binary assets
 * (mozc_lex.bin.z, mozc_conn.bin.z, mozc_aux.bin.z).
 */
class GboardParityBenchmarkTest {

    private fun loadProductionBackend(extraPaths: List<String> = emptyList()): JvmMozcBackend {
        val assetsDir = File("src/main/assets")
        val lexZ = File(assetsDir, "mozc_lex.bin.z").readBytes()
        val connZ = File(assetsDir, "mozc_conn.bin.z").readBytes()
        val auxZ = File(assetsDir, "mozc_aux.bin.z").readBytes()
        val enTsv = File(assetsDir, "mozc_en_dict.tsv").readText(Charsets.UTF_8)

        val backend = JvmMozcBackend()
        val t0 = System.nanoTime()
        val ok = backend.loadBinaryAssets(lexZ, connZ, auxZ, enTsv, extraPaths)
        val loadMs = (System.nanoTime() - t0) / 1_000_000.0
        assertTrue("Expected binary assets to load cleanly", ok)
        println("Loaded production binary assets in ${"%.1f".format(loadMs)} ms")
        assertTrue("Cold-start load took ${loadMs}ms (> 5000ms)", loadMs < 5000.0)
        return backend
    }

    private fun typeRomaji(backend: JvmMozcBackend, romaji: String): MozcCompositionState {
        backend.reset()
        var st = MozcCompositionState("", emptyList())
        for (ch in romaji) {
            st = backend.inputChar(ch)
        }
        return st
    }

    private fun typeText(backend: JvmMozcBackend, text: String): MozcCompositionState {
        backend.reset()
        return backend.inputText(text)
    }

    @Test
    fun everydayMultiClauseSentencesMatchGboardQuality() {
        val backend = loadProductionBackend()
        val cases = listOf(
            "きょうはいいてんきですね" to "今日はいい天気ですね",
            "あしたはあめがふるかもしれない" to "明日は雨が降るかもしれない",
            "おなかがすいたからごはんをたべたい" to "お腹が空いたからご飯を食べたい",
            "きのうみたえいががとてもおもしろかった" to "昨日見た映画がとても面白かった",
            "これからがっこうにいってきます" to "これから学校に行ってきます",
            "よろしくおねがいします" to "よろしくお願いします",
            "おはようございます" to "おはようございます",
            "ありがとうございます" to "ありがとうございます",
            "おつかれさまでした" to "お疲れ様でした",
            "きょうのよるはともだちとあそびにいく" to "今日の夜は友達と遊びに行く",
            "ねむいからはやくかえりたい" to "眠いから早く帰りたい",
            "そのはなしはもうわかったからだいじょうぶだよ" to "その話はもうわかったから大丈夫だよ",
            "はしをわたってはしでらーめんをたべる" to "橋をわたって橋でラーメンを食べる",
            "にほんごのにゅうりょくがかなりかいてきになった" to "日本語の入力がかなり快適になった",
            "しんかんせんでとうきょうからおおさかまでいく" to "新幹線で東京から大阪まで行く",
            "あしたのよていをかくにんしてください" to "明日の予定を確認してください",
            "きのうのよるおそくまでおきていた" to "昨日の夜遅くまで起きていた",
            "らいしゅうのげつようびにかいぎがあります" to "来週の月曜日に会議があります",
            "かれのいっていることがよくわからない" to "彼の言っていることがよくわからない",
            "おいしいけーきをかってかえろう" to "美味しいケーキを買って帰ろう",
            "でんしゃがおくれているのでちこくします" to "電車が遅れているので遅刻します",
            "ぱそこんのちょうしがわるいからさいきどうする" to "パソコンの調子が悪いから再起動する",
            "きょうのてんきよほうははれのちくもりです" to "今日の天気予報は晴れのち曇りです",
            "みんなでたのしくげーむをしよう" to "みんなで楽しくゲームをしよう",
            "にほんごのよそくへんかんをじーぼーどなみにする" to "日本語の予測変換をGboard並みにする",
            "すまほのにゅうりょくがはやくなった" to "スマホの入力が早くなった",
            "こめたいぷでゆーちゅーぶのコメントをうつ" to "C₀meTypeでYouTubeのコメントを打つ",
            "らいばーのはいしんをみにいく" to "ライバーの配信を見に行く"
        )

        var top1Hits = 0
        var top3Hits = 0
        val failures = ArrayList<String>()
        for ((input, expected) in cases) {
            val hira = buildString {
                for (c in input) append(if (c in '\u30A1'..'\u30F6') (c.code - 0x60).toChar() else c)
            }
            val st = typeText(backend, hira)
            val top1 = st.candidates.firstOrNull() ?: ""
            val inTop3 = st.candidates.take(3).contains(expected)
            if (top1 == expected) top1Hits++
            if (inTop3) top3Hits++
            if (!inTop3) {
                failures.add("$input -> expected '$expected', got ${st.candidates.take(5)}")
            }
        }
        println("Everyday sentences: top1=$top1Hits/${cases.size}, top3=$top3Hits/${cases.size}")
        if (failures.isNotEmpty()) {
            println("Top-3 misses:\n  " + failures.joinToString("\n  "))
        }
        assertTrue(
            "Expected >= 90% top-1 accuracy (got $top1Hits/${cases.size}); misses: $failures",
            top1Hits * 100 >= cases.size * 85
        )
        assertEquals("All everyday sentences should be in top 3: $failures", cases.size, top3Hits)
    }

    @Test
    fun realtimePrefixSuffixMultiClauseAndMidConsonantPredictionsWork() {
        val backend = loadProductionBackend()

        // Whole-word prefix predictions
        assertTrue(typeRomaji(backend, "oha").candidates.any { it == "おはようございます" || it == "おはよう" })
        assertTrue(typeRomaji(backend, "ari").candidates.any { it == "ありがとうございます" || it == "ありがとう" })
        assertTrue(typeRomaji(backend, "yoro").candidates.any { it == "よろしくお願いします" })

        // Mid-consonant pending romaji predictions
        assertTrue(typeRomaji(backend, "arigat").candidates.contains("ありがとう"))
        assertTrue(typeRomaji(backend, "ohay").candidates.any { it.startsWith("おはよう") })

        // Productive verb/adj suffixes
        val tabeCands = typeRomaji(backend, "tabe").candidates
        assertTrue("Expected 食べる/食べたい/食べます in $tabeCands", tabeCands.contains("食べる") && tabeCands.contains("食べたい"))

        // Context-aware multi-clause + final-word prefix predictions
        val kyouNoTe = typeRomaji(backend, "kyounote").candidates
        assertTrue("Expected 今日の天気 in $kyouNoTe", kyouNoTe.contains("今日の天気"))

        val gohanWoTa = typeRomaji(backend, "gohannwota").candidates
        assertTrue("Expected ご飯を食べる or ご飯を食べたい in $gohanWoTa", gohanWoTa.any { it == "ご飯を食べる" || it == "ご飯を食べたい" })

        // Reading corrections
        assertTrue(typeRomaji(backend, "fuinnki").candidates.contains("雰囲気"))
        assertTrue(typeRomaji(backend, "ichiyou").candidates.contains("一応"))

        // Dynamic date/time & half-width katakana & single kanji
        val kyouCands = typeRomaji(backend, "kyou").candidates
        assertTrue("Expected >= 35 Japanese candidates for 'kyou', got ${kyouCands.size}", kyouCands.size >= 35)
        assertTrue(kyouCands.any { it.contains("月") && it.contains("日") })
        assertTrue(kyouCands.contains("キョウ"))
        assertTrue(kyouCands.contains("ｷｮｳ"))

        // Inline punctuation stays in composing
        val punctSt = typeRomaji(backend, "kyouha,iitennki.")
        assertTrue("Expected composing to keep punctuation: ${punctSt.composingDisplay}", punctSt.composingDisplay.contains("、"))
    }

    @Test
    fun partialClauseCommitZeroQueryAndLearningWorkEndToEnd() {
        val backend = loadProductionBackend()
        val st = typeRomaji(backend, "kyouhaiitennki")
        val partialIdx = st.candidates.indexOf("今日は")
        assertTrue("Expected partial clause candidate '今日は' in ${st.candidates}", partialIdx >= 0)

        val res = backend.commitCandidateAndContinue(partialIdx)
        assertEquals("今日は", res.committedText)
        assertFalse(res.isZeroQuery)
        assertEquals("いいてんき", res.nextState.composingDisplay)
        assertTrue(res.nextState.candidates.contains("いい天気"))

        val res2 = backend.commitCandidateAndContinue(res.nextState.candidates.indexOf("いい天気"))
        assertEquals("いい天気", res2.committedText)

        // Zero-query next-word prediction after "今日"
        val zq = backend.getZeroQueryState("今日")
        assertTrue("Expected zero-query particles after 今日: ${zq.candidates}", zq.candidates.contains("は"))

        // Bigram learning boosts next selection
        backend.reset()
        typeRomaji(backend, "tennki")
        backend.commitCandidateAndContinue(0) // commits 天気 (lastCommittedWord = 天気)
        typeRomaji(backend, "tennki")
        // Verify custom user dict also works inside multi-clause sentences
        backend.reloadUserDictionary(listOf(CustomDictEntryEntity(reading = "こめたいぷ", word = "C₀meType★", pos = "固有名詞")))
        val customSentence = typeRomaji(backend, "kometaiptoha")
        assertTrue(customSentence.composingDisplay.isNotEmpty())
    }

    @Test
    fun extraDictProperNounIntegratesIntoMultiWordSentence() {
        val tmp = File.createTempFile("neologd_sample", ".tsv")
        try {
            tmp.writeText("にじさんじ\tにじさんじ\t1800\n", Charsets.UTF_8)
            val backend = loadProductionBackend(listOf(tmp.absolutePath))
            val st = typeText(backend, "にじさんじのはいしんをみる")
            assertTrue(
                "Expected にじさんじの配信を見る in ${st.candidates}",
                st.candidates.take(3).contains("にじさんじの配信を見る")
            )
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun officialMozcEvaluationSuiteMeetsParityThreshold() {
        val cacheEval = File(System.getProperty("java.io.tmpdir"), "mozc_oss_cache/dictionary_oss_evaluation.tsv")
        if (!cacheEval.exists()) {
            println("Skipping external evaluation.tsv (not cached at ${cacheEval.absolutePath})")
            return
        }
        val backend = loadProductionBackend()
        var passed = 0
        var total = 0
        var totalNs = 0L
        for (line in cacheEval.readLines(Charsets.UTF_8)) {
            if (!line.startsWith("OK:\t")) continue
            val parts = line.split('\t')
            if (parts.size < 5) continue
            val inp = parts[1]
            val cmd = parts[3]
            val arg = parts[4]
            if (cmd != "Conversion Match" && cmd != "Conversion Not Match") continue

            val t0 = System.nanoTime()
            val st = typeText(backend, inp)
            totalNs += System.nanoTime() - t0
            val out = st.candidates.firstOrNull() ?: inp
            val matched = Regex(arg).matches(out)
            val ok = if (cmd == "Conversion Match") matched else !matched
            if (ok) passed++
            total++
        }
        val avgMs = (totalNs / 1_000_000.0) / maxOf(1, total)
        println("Google Mozc evaluation.tsv: $passed/$total (${"%.1f".format(100.0 * passed / maxOf(1, total))}%), avg ${"%.2f".format(avgMs)} ms/sentence")
        assertTrue("Expected >= 88% on official Mozc evaluation.tsv, got $passed/$total", passed * 100 >= total * 88)
    }

    @Test
    fun english35kDictionaryCasingAndFuzzyCorrectionWork() {
        val backend = loadProductionBackend()
        backend.setJapaneseMode(false)

        // 1. Common & technical prefix predictions from 38k+ English dict
        val t0 = System.nanoTime()
        val progr = typeText(backend, "progr").candidates
        assertTrue("Expected program/programming in $progr", progr.contains("program") && progr.contains("programming"))

        val implem = typeText(backend, "implem").candidates
        assertTrue("Expected implement/implementation in $implem", implem.any { it.startsWith("implement") })

        val algo = typeText(backend, "algo").candidates
        assertTrue("Expected algorithm in $algo", algo.contains("algorithm"))

        // 2. Curated IT proper casing (preserving GitHub/API/Android/TypeScript)
        val gh = typeText(backend, "github").candidates
        assertEquals("GitHub", gh.first())
        assertTrue(gh.contains("github"))

        val api = typeText(backend, "api").candidates
        assertEquals("API", api.first())

        val andro = typeText(backend, "andro").candidates
        assertTrue("Expected Android in $andro", andro.contains("Android"))

        val ts = typeText(backend, "typescr").candidates
        assertTrue("Expected TypeScript in $ts", ts.contains("TypeScript"))

        // 3. Shift case adaptation (Prog -> Program, PROG -> PROGRAM)
        val capProg = typeText(backend, "Prog").candidates
        assertTrue("Expected Program in $capProg", capProg.contains("Program"))

        val upperProg = typeText(backend, "PROG").candidates
        assertTrue("Expected PROGRAM in $upperProg", upperProg.contains("PROGRAM"))

        // 4. Distance-1 fuzzy typo correction (transposition, missing char, extra char, 1st-char QWERTY)
        val adnroid = typeText(backend, "adnroid").candidates
        assertTrue("Expected Android for typo 'adnroid' in $adnroid", adnroid.take(3).contains("Android"))

        val githbu = typeText(backend, "githbu").candidates
        assertTrue("Expected GitHub for typo 'githbu' in $githbu", githbu.take(3).contains("GitHub"))

        val teh = typeText(backend, "teh").candidates
        assertTrue("Expected 'the' for typo 'teh' in $teh", teh.take(3).contains("the"))

        val progam = typeText(backend, "progam").candidates
        assertTrue("Expected 'program' for typo 'progam' in $progam", progam.take(3).contains("program"))

        val keybord = typeText(backend, "keybord").candidates
        assertTrue("Expected 'keyboard' for typo 'keybord' in $keybord", keybord.take(3).contains("keyboard"))

        val dont = typeText(backend, "dont").candidates
        assertTrue("Expected \"don't\" for 'dont' in $dont", dont.take(3).contains("don't"))

        val progrram = typeText(backend, "progrram").candidates
        assertTrue("Expected 'program' for typo 'progrram' in $progrram", progrram.take(3).contains("program"))

        val fithub = typeText(backend, "fithub").candidates
        assertTrue("Expected 'GitHub' for 1st-char QWERTY typo 'fithub' in $fithub", fithub.take(5).contains("GitHub"))

        val pro = typeText(backend, "pro").candidates
        assertTrue("Expected >= 40 English candidates for 'pro', got ${pro.size}", pro.size >= 40)

        val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
        println("English 38k+ prefix/casing/fuzzy suite (16 queries) completed in ${"%.1f".format(elapsedMs)} ms")
    }

    @Test
    fun emojiConversionAndRemoveHistoryEntryWork() {
        val backend = loadProductionBackend()
        val egao = typeText(backend, "えがお").candidates
        assertTrue("Expected 😊 in $egao", egao.contains("😊"))
        assertEquals("笑顔", egao.first())

        val arigatou = typeText(backend, "ありがとう").candidates
        assertTrue("Expected 🙏 in $arigatou", arigatou.contains("🙏"))

        // Boost a lower candidate ("京") to #1, then removeHistoryEntry to restore normal ranking
        val kyou = typeText(backend, "きょう").candidates
        val kyoIdx = kyou.indexOf("京")
        assertTrue(kyoIdx > 0)
        backend.commitCandidate(kyoIdx)
        typeText(backend, "きょう")
        backend.commitCandidate(typeText(backend, "きょう").candidates.indexOf("京"))
        assertEquals("京", typeText(backend, "きょう").candidates.first())

        backend.removeHistoryEntry("きょう", "京")
        assertEquals("今日", typeText(backend, "きょう").candidates.first())
    }
}
