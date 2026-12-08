package com.antigravity.ime.normal.core

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class ImeMode(val id: String) {
    GRID("grid"),
    MOZC("mozc");

    companion object {
        fun fromId(id: String?): ImeMode = entries.firstOrNull { it.id == id } ?: GRID
    }
}

enum class Key1Mode(val id: String) {
    FIXED("fixed"),
    SELECTED_RANDOM("selected_random");

    companion object {
        fun fromId(id: String?): Key1Mode = entries.firstOrNull { it.id == id } ?: FIXED
    }
}

enum class BackgroundType(val id: String) {
    DARK("dark"),
    LIGHT("light"),
    IMAGE("image"),
    VIDEO("video");

    companion object {
        fun fromId(id: String?): BackgroundType = entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class AutoInputMode(val id: String, val label: String) {
    FIXED("fixed", "指定メッセージ"),
    SELECTED_RANDOM("selected_random", "指定ランダム（プール選択）"),
    ALL_RANDOM("all_random", "全ランダム（プール全件）"),
    CUSTOM_RANDOM("custom_random", "専用ランダム候補");

    companion object {
        fun fromId(id: String?): AutoInputMode = entries.firstOrNull { it.id == id } ?: FIXED
    }
}

enum class SudachiDictTier(val id: String) {
    CORE("core"),
    FULL("full");

    companion object {
        fun fromId(id: String?): SudachiDictTier = entries.firstOrNull { it.id == id } ?: CORE
    }
}

data class NormalPrefsSnapshot(
    val lastImeMode: ImeMode,
    val lastMozcJapanese: Boolean,
    val key1Mode: Key1Mode,
    val fixedItemId: Long,
    val avoidConsecutiveDuplicate: Boolean,
    val newlinePresetId: String,
    val customNewlineSpec: String,
    val whitespacePresetId: String,
    val customWhitespaceSpec: String,
    val allowSearchAction: Boolean,
    val learningEnabled: Boolean,
    val backgroundType: BackgroundType,
    val backgroundMediaPath: String?,
    val keyAlphaPercent: Int,
    val heightPortraitDp: Int,
    val heightLandscapeDp: Int,
    val bottomOffsetDp: Int = 8,
    val ultraFastRenderMode: Boolean = false,
    val gridRows: Int = GridHitTester.ROWS,
    val gridCols: Int = GridHitTester.COLS,
    val cellRoles: List<GridCellRole> = GridHitTester.defaultRoles(GridHitTester.ROWS, GridHitTester.COLS),
    val perKeyTexts: List<String> = List(GridHitTester.MAX_TOTAL_CELLS) { "" },
    val autoInputMode: AutoInputMode = AutoInputMode.FIXED,
    val autoFixedText: String = "",
    val autoCustomRandomLines: List<String> = emptyList(),
    val sudachiDictTier: SudachiDictTier = SudachiDictTier.CORE,
    val sudachiFullEntryCount: Int = 0
) {
    val resolvedNewline: String
        get() = SpecialCharConfig.resolveNewline(newlinePresetId, customNewlineSpec)

    val resolvedWhitespace: String
        get() = SpecialCharConfig.resolveWhitespace(whitespacePresetId, customWhitespaceSpec)

    val whitespaceShortTag: String
        get() = SpecialCharConfig.WhitespacePreset.fromId(whitespacePresetId).shortTag
}

/**
 * Multi-process safe atomic JSON config storage (+ one-time migration from SharedPreferences)
 * so :settings process edits sync cleanly to the resident IME process.
 */
class NormalPrefs(context: Context) {
    companion object {
        const val PREFS_NAME = "normal_ime_prefs"
        const val CONFIG_FILE_NAME = "normal_config.json"
        const val ACTION_CONFIG_CHANGED = "com.antigravity.ime.normal.CONFIG_CHANGED"

        private const val KEY_IME_MODE = "last_ime_mode"
        private const val KEY_MOZC_JP = "last_mozc_jp"
        private const val KEY_KEY1_MODE = "key1_mode"
        private const val KEY_FIXED_ITEM_ID = "fixed_item_id"
        private const val KEY_AVOID_CONSEC = "avoid_consecutive"
        private const val KEY_NEWLINE_PRESET = "newline_preset"
        private const val KEY_NEWLINE_CUSTOM = "newline_custom"
        private const val KEY_SPACE_PRESET = "space_preset"
        private const val KEY_SPACE_CUSTOM = "space_custom"
        private const val KEY_ALLOW_SEARCH = "allow_search_action"
        private const val KEY_LEARNING = "mozc_learning"
        private const val KEY_BG_TYPE = "bg_type"
        private const val KEY_BG_PATH = "bg_media_path"
        private const val KEY_KEY_ALPHA = "key_alpha_percent"
        private const val KEY_H_PORT = "height_portrait_dp"
        private const val KEY_H_LAND = "height_landscape_dp"
        private const val KEY_BOTTOM_OFFSET = "bottom_offset_dp"
        private const val KEY_ULTRA_FAST = "ultra_fast_render"
        private const val KEY_GRID_ROWS = "grid_rows"
        private const val KEY_GRID_COLS = "grid_cols"
        private const val KEY_CELL_ROLES = "cell_roles"
        private const val KEY_AUTO_MODE = "auto_input_mode"
        private const val KEY_AUTO_FIXED = "auto_fixed_text"
        private const val KEY_AUTO_RANDOM_LINES = "auto_custom_random_lines"
        private const val KEY_SUDACHI_TIER = "sudachi_dict_tier"
        private const val KEY_SUDACHI_FULL_COUNT = "sudachi_full_count"
        private fun perKeySlot(cellIndex: Int): String = "per_key_text_$cellIndex"

        fun serializeSnapshot(s: NormalPrefsSnapshot): String {
            val root = JSONObject()
            root.put(KEY_IME_MODE, s.lastImeMode.id)
            root.put(KEY_MOZC_JP, s.lastMozcJapanese)
            root.put(KEY_KEY1_MODE, s.key1Mode.id)
            root.put(KEY_FIXED_ITEM_ID, s.fixedItemId)
            root.put(KEY_AVOID_CONSEC, s.avoidConsecutiveDuplicate)
            root.put(KEY_NEWLINE_PRESET, s.newlinePresetId)
            root.put(KEY_NEWLINE_CUSTOM, s.customNewlineSpec)
            root.put(KEY_SPACE_PRESET, s.whitespacePresetId)
            root.put(KEY_SPACE_CUSTOM, s.customWhitespaceSpec)
            root.put(KEY_ALLOW_SEARCH, s.allowSearchAction)
            root.put(KEY_LEARNING, s.learningEnabled)
            root.put(KEY_BG_TYPE, s.backgroundType.id)
            root.put(KEY_BG_PATH, s.backgroundMediaPath ?: JSONObject.NULL)
            root.put(KEY_KEY_ALPHA, s.keyAlphaPercent.coerceIn(0, 100))
            root.put(KEY_H_PORT, s.heightPortraitDp.coerceIn(150, 400))
            root.put(KEY_H_LAND, s.heightLandscapeDp.coerceIn(120, 280))
            root.put(KEY_BOTTOM_OFFSET, s.bottomOffsetDp.coerceIn(0, 120))
            root.put(KEY_ULTRA_FAST, s.ultraFastRenderMode)
            root.put(KEY_GRID_ROWS, s.gridRows.coerceIn(GridHitTester.MIN_ROWS, GridHitTester.MAX_ROWS))
            root.put(KEY_GRID_COLS, s.gridCols.coerceIn(GridHitTester.MIN_COLS, GridHitTester.MAX_COLS))
            val roleArr = JSONArray()
            for (i in 0 until GridHitTester.MAX_TOTAL_CELLS) {
                roleArr.put((s.cellRoles.getOrNull(i) ?: GridCellRole.KEY1).id)
            }
            root.put(KEY_CELL_ROLES, roleArr)
            val pk = JSONArray()
            for (i in 0 until GridHitTester.MAX_TOTAL_CELLS) {
                pk.put(s.perKeyTexts.getOrElse(i) { "" })
            }
            root.put("perKeyTexts", pk)
            root.put(KEY_AUTO_MODE, s.autoInputMode.id)
            root.put(KEY_AUTO_FIXED, s.autoFixedText)
            val autoLines = JSONArray()
            for (line in s.autoCustomRandomLines) {
                if (line.isNotEmpty()) autoLines.put(line)
            }
            root.put(KEY_AUTO_RANDOM_LINES, autoLines)
            root.put(KEY_SUDACHI_TIER, s.sudachiDictTier.id)
            root.put(KEY_SUDACHI_FULL_COUNT, s.sudachiFullEntryCount.coerceAtLeast(0))
            return root.toString()
        }

        fun deserializeSnapshot(jsonStr: String): NormalPrefsSnapshot {
            val root = JSONObject(jsonStr)
            val bgPathRaw = if (root.isNull(KEY_BG_PATH)) null else root.optString(KEY_BG_PATH, "").ifEmpty { null }
            val rows = root.optInt(KEY_GRID_ROWS, GridHitTester.ROWS)
                .coerceIn(GridHitTester.MIN_ROWS, GridHitTester.MAX_ROWS)
            val cols = root.optInt(KEY_GRID_COLS, GridHitTester.COLS)
                .coerceIn(GridHitTester.MIN_COLS, GridHitTester.MAX_COLS)
            val roleArr = root.optJSONArray(KEY_CELL_ROLES)
            val defaults = GridHitTester.defaultRoles(rows, cols)
            val cellRoles = List(GridHitTester.MAX_TOTAL_CELLS) { idx ->
                if (roleArr != null && idx < roleArr.length()) {
                    GridCellRole.fromId(roleArr.optString(idx, GridCellRole.KEY1.id))
                } else {
                    defaults[idx]
                }
            }
            val pkArr = root.optJSONArray("perKeyTexts")
            val perKey = List(GridHitTester.MAX_TOTAL_CELLS) { idx ->
                if (pkArr != null && idx < pkArr.length()) pkArr.optString(idx, "") else ""
            }
            val autoArr = root.optJSONArray(KEY_AUTO_RANDOM_LINES)
            val autoLines = if (autoArr != null) {
                List(autoArr.length()) { idx -> autoArr.optString(idx, "") }.filter { it.isNotEmpty() }
            } else emptyList()
            return NormalPrefsSnapshot(
                lastImeMode = ImeMode.fromId(root.optString(KEY_IME_MODE, ImeMode.GRID.id)),
                lastMozcJapanese = root.optBoolean(KEY_MOZC_JP, true),
                key1Mode = Key1Mode.fromId(root.optString(KEY_KEY1_MODE, Key1Mode.FIXED.id)),
                fixedItemId = root.optLong(KEY_FIXED_ITEM_ID, -1L),
                avoidConsecutiveDuplicate = root.optBoolean(KEY_AVOID_CONSEC, false),
                newlinePresetId = root.optString(KEY_NEWLINE_PRESET, SpecialCharConfig.NewlinePreset.U2029.id),
                customNewlineSpec = root.optString(KEY_NEWLINE_CUSTOM, "\\u2029"),
                whitespacePresetId = root.optString(KEY_SPACE_PRESET, SpecialCharConfig.WhitespacePreset.SPACE_ZWNJ.id),
                customWhitespaceSpec = root.optString(KEY_SPACE_CUSTOM, "\\u0020\\u200C"),
                allowSearchAction = root.optBoolean(KEY_ALLOW_SEARCH, false),
                learningEnabled = root.optBoolean(KEY_LEARNING, true),
                backgroundType = BackgroundType.fromId(root.optString(KEY_BG_TYPE, BackgroundType.DARK.id)),
                backgroundMediaPath = bgPathRaw,
                keyAlphaPercent = root.optInt(KEY_KEY_ALPHA, 78).coerceIn(0, 100),
                heightPortraitDp = root.optInt(KEY_H_PORT, 250).coerceIn(150, 400),
                heightLandscapeDp = root.optInt(KEY_H_LAND, 170).coerceIn(120, 280),
                bottomOffsetDp = root.optInt(KEY_BOTTOM_OFFSET, 8).coerceIn(0, 120),
                ultraFastRenderMode = root.optBoolean(KEY_ULTRA_FAST, false),
                gridRows = rows,
                gridCols = cols,
                cellRoles = cellRoles,
                perKeyTexts = perKey,
                autoInputMode = AutoInputMode.fromId(root.optString(KEY_AUTO_MODE, AutoInputMode.FIXED.id)),
                autoFixedText = root.optString(KEY_AUTO_FIXED, ""),
                autoCustomRandomLines = autoLines,
                sudachiDictTier = SudachiDictTier.fromId(root.optString(KEY_SUDACHI_TIER, SudachiDictTier.CORE.id)),
                sudachiFullEntryCount = root.optInt(KEY_SUDACHI_FULL_COUNT, 0).coerceAtLeast(0)
            )
        }
    }

    private val appContext = context.applicationContext
    private val configFile = File(appContext.filesDir, CONFIG_FILE_NAME)
    private val legacyPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun readSnapshotInternal(): NormalPrefsSnapshot {
        if (configFile.exists()) {
            try {
                return deserializeSnapshot(configFile.readText(Charsets.UTF_8))
            } catch (_: Exception) {
            }
        }
        val migrated = NormalPrefsSnapshot(
            lastImeMode = ImeMode.fromId(legacyPrefs.getString(KEY_IME_MODE, ImeMode.GRID.id)),
            lastMozcJapanese = legacyPrefs.getBoolean(KEY_MOZC_JP, true),
            key1Mode = Key1Mode.fromId(legacyPrefs.getString(KEY_KEY1_MODE, Key1Mode.FIXED.id)),
            fixedItemId = legacyPrefs.getLong(KEY_FIXED_ITEM_ID, -1L),
            avoidConsecutiveDuplicate = legacyPrefs.getBoolean(KEY_AVOID_CONSEC, false),
            newlinePresetId = legacyPrefs.getString(KEY_NEWLINE_PRESET, SpecialCharConfig.NewlinePreset.U2029.id)
                ?: SpecialCharConfig.NewlinePreset.U2029.id,
            customNewlineSpec = legacyPrefs.getString(KEY_NEWLINE_CUSTOM, "\\u2029") ?: "\\u2029",
            whitespacePresetId = legacyPrefs.getString(KEY_SPACE_PRESET, SpecialCharConfig.WhitespacePreset.SPACE_ZWNJ.id)
                ?: SpecialCharConfig.WhitespacePreset.SPACE_ZWNJ.id,
            customWhitespaceSpec = legacyPrefs.getString(KEY_SPACE_CUSTOM, "\\u0020\\u200C") ?: "\\u0020\\u200C",
            allowSearchAction = legacyPrefs.getBoolean(KEY_ALLOW_SEARCH, false),
            learningEnabled = legacyPrefs.getBoolean(KEY_LEARNING, true),
            backgroundType = BackgroundType.fromId(legacyPrefs.getString(KEY_BG_TYPE, BackgroundType.DARK.id)),
            backgroundMediaPath = legacyPrefs.getString(KEY_BG_PATH, null),
            keyAlphaPercent = legacyPrefs.getInt(KEY_KEY_ALPHA, 78).coerceIn(0, 100),
            heightPortraitDp = legacyPrefs.getInt(KEY_H_PORT, 250).coerceIn(150, 400),
            heightLandscapeDp = legacyPrefs.getInt(KEY_H_LAND, 170).coerceIn(120, 280),
            bottomOffsetDp = legacyPrefs.getInt(KEY_BOTTOM_OFFSET, 8).coerceIn(0, 120),
            perKeyTexts = List(GridHitTester.MAX_TOTAL_CELLS) { idx ->
                legacyPrefs.getString(perKeySlot(idx), "") ?: ""
            }
        )
        writeAtomic(migrated, broadcast = false)
        return migrated
    }

    private fun writeAtomic(s: NormalPrefsSnapshot, broadcast: Boolean = true) {
        val json = serializeSnapshot(s)
        val tmp = File(appContext.filesDir, "$CONFIG_FILE_NAME.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(configFile)) {
            configFile.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
        if (broadcast) {
            appContext.sendBroadcast(
                Intent(ACTION_CONFIG_CHANGED).setPackage(appContext.packageName)
            )
        }
    }

    private inline fun mutate(broadcast: Boolean = true, block: (NormalPrefsSnapshot) -> NormalPrefsSnapshot) {
        val updated = block(readSnapshotInternal())
        writeAtomic(updated, broadcast = broadcast)
    }

    fun configLastModified(): Long = if (configFile.exists()) configFile.lastModified() else 0L

    fun snapshot(): NormalPrefsSnapshot = readSnapshotInternal()

    fun setLastImeMode(mode: ImeMode) = mutate(broadcast = false) { it.copy(lastImeMode = mode) }
    fun setLastMozcJapanese(jp: Boolean) = mutate(broadcast = false) { it.copy(lastMozcJapanese = jp) }
    fun setKey1Mode(mode: Key1Mode) = mutate { it.copy(key1Mode = mode) }
    fun setFixedItemId(id: Long) = mutate { it.copy(fixedItemId = id) }
    fun setAvoidConsecutiveDuplicate(avoid: Boolean) = mutate { it.copy(avoidConsecutiveDuplicate = avoid) }
    fun setNewlinePreset(id: String) = mutate { it.copy(newlinePresetId = id) }
    fun setCustomNewlineSpec(spec: String) = mutate { it.copy(customNewlineSpec = spec) }
    fun setWhitespacePreset(id: String) = mutate { it.copy(whitespacePresetId = id) }
    fun setCustomWhitespaceSpec(spec: String) = mutate { it.copy(customWhitespaceSpec = spec) }
    fun setAllowSearchAction(allow: Boolean) = mutate { it.copy(allowSearchAction = allow) }
    fun setLearningEnabled(enabled: Boolean) = mutate { it.copy(learningEnabled = enabled) }
    fun setBackground(type: BackgroundType, mediaPath: String?) = mutate {
        it.copy(backgroundType = type, backgroundMediaPath = mediaPath)
    }
    fun setKeyAlphaPercent(pct: Int) = mutate { it.copy(keyAlphaPercent = pct.coerceIn(0, 100)) }
    fun setHeightPortraitDp(dp: Int) = mutate { it.copy(heightPortraitDp = dp.coerceIn(150, 400)) }
    fun setHeightLandscapeDp(dp: Int) = mutate { it.copy(heightLandscapeDp = dp.coerceIn(120, 280)) }
    fun setBottomOffsetDp(dp: Int) = mutate { it.copy(bottomOffsetDp = dp.coerceIn(0, 120)) }
    fun setUltraFastRenderMode(enabled: Boolean) = mutate { it.copy(ultraFastRenderMode = enabled) }

    fun getPerKeyText(cellIndex: Int): String {
        if (cellIndex !in 0 until GridHitTester.MAX_TOTAL_CELLS) return ""
        return readSnapshotInternal().perKeyTexts.getOrElse(cellIndex) { "" }
    }

    fun setPerKeyText(cellIndex: Int, text: String) {
        if (cellIndex !in 0 until GridHitTester.MAX_TOTAL_CELLS) return
        val clamped = if (text.length > 10_000) text.substring(0, 10_000) else text
        mutate { s ->
            val next = s.perKeyTexts.toMutableList()
            while (next.size < GridHitTester.MAX_TOTAL_CELLS) next.add("")
            next[cellIndex] = clamped
            s.copy(perKeyTexts = next)
        }
    }

    fun clearAllPerKeyTexts() = mutate { s ->
        s.copy(perKeyTexts = List(GridHitTester.MAX_TOTAL_CELLS) { "" })
    }

    fun setGridDimensions(rows: Int, cols: Int) {
        val r = rows.coerceIn(GridHitTester.MIN_ROWS, GridHitTester.MAX_ROWS)
        val c = cols.coerceIn(GridHitTester.MIN_COLS, GridHitTester.MAX_COLS)
        mutate { s ->
            val oldVisibleTotal = s.gridRows * s.gridCols
            val oldDefaultKey2 = GridHitTester.defaultKey2Index(s.gridRows, s.gridCols)
            val newVisibleTotal = r * c
            val nextRoles = s.cellRoles.toMutableList()
            while (nextRoles.size < GridHitTester.MAX_TOTAL_CELLS) nextRoles.add(GridCellRole.KEY1)

            // If Key 2 was at the previous default bottom-left, move it to the new bottom-left
            if (oldVisibleTotal > 1 && oldDefaultKey2 < nextRoles.size && nextRoles[oldDefaultKey2] == GridCellRole.KEY2) {
                nextRoles[oldDefaultKey2] = GridCellRole.KEY1
            }
            val hasVisibleKey2 = (0 until newVisibleTotal).any { nextRoles[it] == GridCellRole.KEY2 }
            if (newVisibleTotal > 1 && !hasVisibleKey2) {
                nextRoles[GridHitTester.defaultKey2Index(r, c)] = GridCellRole.KEY2
            }
            s.copy(gridRows = r, gridCols = c, cellRoles = nextRoles)
        }
    }

    fun setCellRole(cellIndex: Int, role: GridCellRole) {
        if (cellIndex !in 0 until GridHitTester.MAX_TOTAL_CELLS) return
        mutate { s ->
            val next = s.cellRoles.toMutableList()
            while (next.size < GridHitTester.MAX_TOTAL_CELLS) next.add(GridCellRole.KEY1)
            next[cellIndex] = role
            s.copy(cellRoles = next)
        }
    }

    fun swapCells(indexA: Int, indexB: Int) {
        if (indexA == indexB ||
            indexA !in 0 until GridHitTester.MAX_TOTAL_CELLS ||
            indexB !in 0 until GridHitTester.MAX_TOTAL_CELLS
        ) return
        mutate { s ->
            val nextRoles = s.cellRoles.toMutableList()
            while (nextRoles.size < GridHitTester.MAX_TOTAL_CELLS) nextRoles.add(GridCellRole.KEY1)
            val tmpRole = nextRoles[indexA]
            nextRoles[indexA] = nextRoles[indexB]
            nextRoles[indexB] = tmpRole

            val nextTexts = s.perKeyTexts.toMutableList()
            while (nextTexts.size < GridHitTester.MAX_TOTAL_CELLS) nextTexts.add("")
            val tmpText = nextTexts[indexA]
            nextTexts[indexA] = nextTexts[indexB]
            nextTexts[indexB] = tmpText

            s.copy(cellRoles = nextRoles, perKeyTexts = nextTexts)
        }
    }

    fun resetGridLayoutToDefault() = mutate { s ->
        s.copy(
            gridRows = GridHitTester.ROWS,
            gridCols = GridHitTester.COLS,
            cellRoles = GridHitTester.defaultRoles(GridHitTester.ROWS, GridHitTester.COLS),
            perKeyTexts = List(GridHitTester.MAX_TOTAL_CELLS) { "" }
        )
    }

    fun setAutoInputMode(mode: AutoInputMode) = mutate { it.copy(autoInputMode = mode) }
    fun setAutoFixedText(text: String) = mutate {
        val clamped = if (text.length > 10_000) text.substring(0, 10_000) else text
        it.copy(autoFixedText = clamped)
    }
    fun setAutoCustomRandomLines(lines: List<String>) = mutate {
        it.copy(autoCustomRandomLines = lines.filter { l -> l.isNotEmpty() })
    }
    fun setSudachiDictTier(tier: SudachiDictTier, entryCount: Int) = mutate {
        it.copy(sudachiDictTier = tier, sudachiFullEntryCount = entryCount.coerceAtLeast(0))
    }
}
