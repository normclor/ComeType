package com.antigravity.ime.light

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LightImeCoreTest {

    @Test
    fun gridHitTesterCoversAll45CellsWithZeroDeadZones() {
        val width = 900
        val height = 500
        for (row in 0 until 5) {
            for (col in 0 until 9) {
                val x = col * 100f + 50f
                val y = row * 100f + 50f
                assertEquals(row * 9 + col, GridHitTester.resolveCell(x, y, width, height))
            }
        }
        // Boundary / gap edges clamp cleanly without returning -1
        assertEquals(0, GridHitTester.resolveCell(-10f, -10f, width, height))
        assertEquals(44, GridHitTester.resolveCell(9999f, 9999f, width, height))
        assertEquals(-1, GridHitTester.resolveCell(10f, 10f, 0, height))
    }

    @Test
    fun fastTapDispatcherFiresOnlyOnDownAndPointerDown() {
        val committed = mutableListOf<String>()

        assertTrue(
            FastTapDispatcher.handleTouch(
                FastTapDispatcher.ACTION_DOWN, 10f, 10f, 900, 500, "しらす\u2029"
            ) { committed.add(it) }
        )
        assertTrue(
            FastTapDispatcher.handleTouch(
                FastTapDispatcher.ACTION_POINTER_DOWN, 850f, 450f, 900, 500, "しらす\u2029"
            ) { committed.add(it) }
        )
        // MOVE (2) and UP (1) must be ignored
        assertFalse(
            FastTapDispatcher.handleTouch(2, 200f, 200f, 900, 500, "しらす\u2029") { committed.add(it) }
        )
        assertFalse(
            FastTapDispatcher.handleTouch(1, 200f, 200f, 900, 500, "しらす\u2029") { committed.add(it) }
        )
        assertEquals(listOf("しらす\u2029", "しらす\u2029"), committed)
    }

    @Test
    fun emptyTextDoesNotCommitAnd10000CharLimitWorks() {
        var count = 0
        assertTrue(
            FastTapDispatcher.handleTouch(FastTapDispatcher.ACTION_DOWN, 10f, 10f, 900, 500, "") {
                count++
            }
        )
        assertEquals(0, count)

        val longStr = "あ".repeat(12_000)
        assertEquals(10_000, LightPrefs.clampText(longStr).length)
    }

    @Test
    fun perKeyCustomTextOverridesDefaultAndWorksEvenWhenDefaultEmpty() {
        val perKey = MutableList(GridHitTester.TOTAL_CELLS) { "" }
        perKey[0] = "キー1専用"
        perKey[44] = "右下専用🎀"

        val committed = mutableListOf<String>()
        // Cell 0 (top-left) emits custom text even when default activeText is empty
        FastTapDispatcher.handleTouch(
            FastTapDispatcher.ACTION_DOWN, 50f, 50f, 900, 500, "", perKey
        ) { committed.add(it) }
        // Cell 1 (unassigned) emits default fallback
        FastTapDispatcher.handleTouch(
            FastTapDispatcher.ACTION_DOWN, 150f, 50f, 900, 500, "デフォルト", perKey
        ) { committed.add(it) }
        // Cell 44 (bottom-right) emits its own custom text
        FastTapDispatcher.handleTouch(
            FastTapDispatcher.ACTION_POINTER_DOWN, 850f, 450f, 900, 500, "デフォルト", perKey
        ) { committed.add(it) }

        assertEquals(listOf("キー1専用", "デフォルト", "右下専用🎀"), committed)
    }

    @Test
    fun dispatchLatencyIsSubMillisecond() {
        var hits = 0
        val startNs = System.nanoTime()
        val iterations = 10_000
        for (i in 0 until iterations) {
            FastTapDispatcher.handleTouch(
                FastTapDispatcher.ACTION_DOWN,
                (i % 900).toFloat(),
                (i % 500).toFloat(),
                900,
                500,
                "🎀"
            ) { hits++ }
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
        val avgMs = elapsedMs / iterations
        assertEquals(iterations, hits)
        assertTrue("Average dispatch latency was $avgMs ms (expected < 1.0 ms)", avgMs < 1.0)
    }

    @Test
    fun lightPrefsJsonRoundTripPreservesAllSettingsAndPerKeyTexts() {
        val slots = listOf("スロット1", "スロット2\u2029", "", "", "🎀")
        val perKey = MutableList(GridHitTester.TOTAL_CELLS) { "" }
        perKey[0] = "左上"
        perKey[44] = "右下 \u200C"
        val json = LightPrefs.serializeState(
            selectedSlot = 1,
            slots = slots,
            isDarkTheme = false,
            heightPortraitDp = 260,
            heightLandscapeDp = 180,
            bottomOffsetDp = 16,
            perKeyTexts = perKey,
            autoReduceKeyboardRender = true,
            autoSendEnabled = true,
            autoSendDelayMs = 50,
            autoSendFilterMode = AutoSendFilterMode.BLOCKLIST,
            autoSendFilterPackages = listOf("com.bank.app"),
            lastAutoPackageName = "com.example.stream"
        )
        val snap = LightPrefs.deserializeToSnapshot(json)
        assertEquals("スロット2\u2029", snap.activeText)
        assertFalse(snap.isDarkTheme)
        assertEquals(260, snap.heightPortraitDp)
        assertEquals(180, snap.heightLandscapeDp)
        assertEquals(16, snap.bottomOffsetDp)
        assertEquals("左上", snap.perKeyTexts[0])
        assertEquals("右下 \u200C", snap.perKeyTexts[44])
        assertTrue(snap.autoReduceKeyboardRender)
        assertTrue(snap.autoSendEnabled)
        assertEquals(50, snap.autoSendDelayMs)
        assertEquals(AutoSendFilterMode.BLOCKLIST, snap.autoSendFilterMode)
        assertEquals(listOf("com.bank.app"), snap.autoSendFilterPackages)
        assertEquals("com.example.stream", snap.lastAutoPackageName)

        assertFalse(
            AutoSendAppFilter.shouldAutoSend(
                true, AutoSendFilterMode.BLOCKLIST, setOf("com.bank.app"), "com.bank.app"
            )
        )
        assertTrue(
            AutoSendAppFilter.shouldAutoSend(
                true, AutoSendFilterMode.BLOCKLIST, setOf("com.bank.app"), "com.example.stream"
            )
        )
        assertTrue(
            AutoSendAppFilter.shouldAutoSend(
                true, AutoSendFilterMode.ALLOWLIST, setOf("com.example.stream"), "com.example.stream"
            )
        )
        assertFalse(
            AutoSendAppFilter.shouldAutoSend(
                true, AutoSendFilterMode.ALLOWLIST, setOf("com.example.stream"), "com.other.app"
            )
        )

        val sendOpt = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        val goOpt = android.view.inputmethod.EditorInfo.IME_ACTION_GO
        val noEnterOpt = sendOpt or android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
        assertEquals(sendOpt, ImfSendDispatcher.resolveSendAction(sendOpt))
        assertEquals(goOpt, ImfSendDispatcher.resolveSendAction(goOpt))
        assertEquals(sendOpt, ImfSendDispatcher.resolveSendAction(noEnterOpt))
    }

    @Test
    fun autoInputResolverHandlesFixedRandomAndGuards() {
        assertEquals(
            null,
            AutoInputResolver.resolveAutoText(
                isRestarting = true,
                isPasswordField = false,
                randomMode = false,
                fixedText = "固定",
                randomCandidates = listOf("A"),
                lastChosen = null
            )
        )
        assertEquals(
            null,
            AutoInputResolver.resolveAutoText(
                isRestarting = false,
                isPasswordField = true,
                randomMode = false,
                fixedText = "固定",
                randomCandidates = listOf("A"),
                lastChosen = null
            )
        )
        assertEquals(
            "固定",
            AutoInputResolver.resolveAutoText(
                isRestarting = false,
                isPasswordField = false,
                randomMode = false,
                fixedText = "固定",
                randomCandidates = listOf("A"),
                lastChosen = null
            )
        )
        val picked = AutoInputResolver.resolveAutoText(
            isRestarting = false,
            isPasswordField = false,
            randomMode = true,
            fixedText = "固定",
            randomCandidates = listOf("A", "B"),
            lastChosen = "A"
        )
        assertEquals("B", picked)
    }
}
