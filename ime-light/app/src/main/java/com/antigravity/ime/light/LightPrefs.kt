package com.antigravity.ime.light

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Immutable in-memory snapshot for zero-I/O tap dispatch.
 */
data class LightSnapshot(
    val activeText: String,
    val isDarkTheme: Boolean,
    val heightPortraitDp: Int,
    val heightLandscapeDp: Int,
    val bottomOffsetDp: Int,
    val perKeyTexts: List<String>,
    val autoInputRandomMode: Boolean = false,
    val autoRandomCandidates: List<String> = emptyList(),
    val autoReduceKeyboardRender: Boolean = false,
    val autoSendEnabled: Boolean = false,
    val autoSendDelayMs: Int = 0,
    val autoSendFilterMode: AutoSendFilterMode = AutoSendFilterMode.ALL,
    val autoSendFilterPackages: List<String> = emptyList(),
    val lastAutoPackageName: String = ""
)

/**
 * Multi-process safe atomic JSON config storage (+ SharedPreferences fallback migration)
 * so :settings process edits sync cleanly to the resident IME process.
 */
class LightPrefs(context: Context) {

    companion object {
        const val PREFS_NAME = "light_ime_prefs"
        const val CONFIG_FILE_NAME = "light_config.json"
        const val ACTION_CONFIG_CHANGED = "com.antigravity.ime.light.CONFIG_CHANGED"
        const val SLOT_COUNT = 5
        const val MAX_TEXT_LENGTH = 10_000

        private const val KEY_SELECTED_SLOT = "selected_slot"
        private const val KEY_DARK_THEME = "is_dark_theme"
        private const val KEY_HEIGHT_PORTRAIT = "height_portrait_dp"
        private const val KEY_HEIGHT_LANDSCAPE = "height_landscape_dp"
        private const val KEY_BOTTOM_OFFSET = "bottom_offset_dp"

        private fun slotKey(index: Int): String = "slot_$index"
        private fun perKeySlot(cellIndex: Int): String = "per_key_text_$cellIndex"

        fun clampText(text: String): String =
            if (text.length > MAX_TEXT_LENGTH) text.substring(0, MAX_TEXT_LENGTH) else text

        fun serializeState(
            selectedSlot: Int,
            slots: List<String>,
            isDarkTheme: Boolean,
            heightPortraitDp: Int,
            heightLandscapeDp: Int,
            bottomOffsetDp: Int,
            perKeyTexts: List<String>,
            autoInputRandomMode: Boolean = false,
            autoRandomCandidates: List<String> = emptyList(),
            autoReduceKeyboardRender: Boolean = false,
            autoSendEnabled: Boolean = false,
            autoSendDelayMs: Int = 0,
            autoSendFilterMode: AutoSendFilterMode = AutoSendFilterMode.ALL,
            autoSendFilterPackages: List<String> = emptyList(),
            lastAutoPackageName: String = ""
        ): String {
            val root = JSONObject()
            root.put("selectedSlot", selectedSlot.coerceIn(0, SLOT_COUNT - 1))
            root.put("isDarkTheme", isDarkTheme)
            root.put("heightPortraitDp", heightPortraitDp.coerceIn(150, 400))
            root.put("heightLandscapeDp", heightLandscapeDp.coerceIn(120, 280))
            root.put("bottomOffsetDp", bottomOffsetDp.coerceIn(0, 120))
            root.put("autoInputRandomMode", autoInputRandomMode)
            root.put("autoReduceKeyboardRender", autoReduceKeyboardRender)
            root.put("autoSendEnabled", autoSendEnabled)
            root.put("autoSendDelayMs", autoSendDelayMs.coerceIn(0, 1000))
            root.put("autoSendFilterMode", autoSendFilterMode.id)
            val pkgArr = JSONArray()
            for (p in AutoSendAppFilter.normalizePackages(autoSendFilterPackages)) pkgArr.put(p)
            root.put("autoSendFilterPackages", pkgArr)
            root.put("lastAutoPackageName", lastAutoPackageName)
            val autoArr = JSONArray()
            for (line in autoRandomCandidates) {
                if (line.isNotEmpty()) autoArr.put(clampText(line))
            }
            root.put("autoRandomCandidates", autoArr)
            val slotArr = JSONArray()
            for (i in 0 until SLOT_COUNT) {
                slotArr.put(clampText(slots.getOrElse(i) { "" }))
            }
            root.put("slots", slotArr)
            val pkArr = JSONArray()
            for (i in 0 until GridHitTester.TOTAL_CELLS) {
                pkArr.put(clampText(perKeyTexts.getOrElse(i) { "" }))
            }
            root.put("perKeyTexts", pkArr)
            return root.toString()
        }

        fun deserializeToSnapshot(jsonStr: String): LightSnapshot {
            val root = JSONObject(jsonStr)
            val selectedSlot = root.optInt("selectedSlot", 0).coerceIn(0, SLOT_COUNT - 1)
            val slotArr = root.optJSONArray("slots")
            val activeText = if (slotArr != null && selectedSlot < slotArr.length()) {
                clampText(slotArr.optString(selectedSlot, ""))
            } else ""
            val pkArr = root.optJSONArray("perKeyTexts")
            val perKey = List(GridHitTester.TOTAL_CELLS) { idx ->
                if (pkArr != null && idx < pkArr.length()) clampText(pkArr.optString(idx, "")) else ""
            }
            val autoArr = root.optJSONArray("autoRandomCandidates")
            val autoCands = if (autoArr != null) {
                List(autoArr.length()) { idx -> clampText(autoArr.optString(idx, "")) }.filter { it.isNotEmpty() }
            } else emptyList()
            return LightSnapshot(
                activeText = activeText,
                isDarkTheme = root.optBoolean("isDarkTheme", true),
                heightPortraitDp = root.optInt("heightPortraitDp", 250).coerceIn(150, 400),
                heightLandscapeDp = root.optInt("heightLandscapeDp", 170).coerceIn(120, 280),
                bottomOffsetDp = root.optInt("bottomOffsetDp", 8).coerceIn(0, 120),
                perKeyTexts = perKey,
                autoInputRandomMode = root.optBoolean("autoInputRandomMode", false),
                autoRandomCandidates = autoCands,
                autoReduceKeyboardRender = root.optBoolean("autoReduceKeyboardRender", false),
                autoSendEnabled = root.optBoolean("autoSendEnabled", false),
                autoSendDelayMs = root.optInt("autoSendDelayMs", 0).coerceIn(0, 1000),
                autoSendFilterMode = AutoSendFilterMode.fromId(root.optString("autoSendFilterMode", AutoSendFilterMode.ALL.id)),
                autoSendFilterPackages = root.optJSONArray("autoSendFilterPackages")?.let { arr ->
                    AutoSendAppFilter.normalizePackages((0 until arr.length()).map { arr.optString(it, "") })
                } ?: emptyList(),
                lastAutoPackageName = root.optString("lastAutoPackageName", "")
            )
        }
    }

    private val appContext = context.applicationContext
    private val configFile = File(appContext.filesDir, CONFIG_FILE_NAME)
    private val legacyPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var cachedJson: JSONObject? = null

    private fun readRoot(): JSONObject {
        if (configFile.exists()) {
            try {
                val obj = JSONObject(configFile.readText(Charsets.UTF_8))
                cachedJson = obj
                return obj
            } catch (_: Exception) {
            }
        }
        // Migrate from legacy SharedPreferences if present
        val slots = List(SLOT_COUNT) { idx -> legacyPrefs.getString(slotKey(idx), "") ?: "" }
        val perKey = List(GridHitTester.TOTAL_CELLS) { idx -> legacyPrefs.getString(perKeySlot(idx), "") ?: "" }
        val migrated = serializeState(
            selectedSlot = legacyPrefs.getInt(KEY_SELECTED_SLOT, 0),
            slots = slots,
            isDarkTheme = legacyPrefs.getBoolean(KEY_DARK_THEME, true),
            heightPortraitDp = legacyPrefs.getInt(KEY_HEIGHT_PORTRAIT, 250),
            heightLandscapeDp = legacyPrefs.getInt(KEY_HEIGHT_LANDSCAPE, 170),
            bottomOffsetDp = legacyPrefs.getInt(KEY_BOTTOM_OFFSET, 8),
            perKeyTexts = perKey
        )
        writeAtomic(migrated)
        return JSONObject(migrated).also { cachedJson = it }
    }

    private fun writeAtomic(jsonStr: String) {
        val tmp = File(appContext.filesDir, "$CONFIG_FILE_NAME.tmp")
        tmp.writeText(jsonStr, Charsets.UTF_8)
        if (!tmp.renameTo(configFile)) {
            configFile.writeText(jsonStr, Charsets.UTF_8)
            tmp.delete()
        }
        appContext.sendBroadcast(
            Intent(ACTION_CONFIG_CHANGED).setPackage(appContext.packageName)
        )
    }

    private inline fun mutate(block: (JSONObject) -> Unit) {
        val obj = readRoot()
        block(obj)
        cachedJson = obj
        writeAtomic(obj.toString())
    }

    fun configLastModified(): Long = if (configFile.exists()) configFile.lastModified() else 0L

    fun getSelectedSlot(): Int = readRoot().optInt("selectedSlot", 0).coerceIn(0, SLOT_COUNT - 1)

    fun setSelectedSlot(slot: Int) = mutate {
        it.put("selectedSlot", slot.coerceIn(0, SLOT_COUNT - 1))
    }

    fun getSlotText(slot: Int): String {
        val idx = slot.coerceIn(0, SLOT_COUNT - 1)
        val arr = readRoot().optJSONArray("slots") ?: return ""
        return if (idx < arr.length()) arr.optString(idx, "") else ""
    }

    fun setSlotText(slot: Int, text: String) = mutate { obj ->
        val idx = slot.coerceIn(0, SLOT_COUNT - 1)
        val arr = obj.optJSONArray("slots") ?: JSONArray()
        while (arr.length() < SLOT_COUNT) arr.put("")
        arr.put(idx, clampText(text))
        obj.put("slots", arr)
    }

    fun isDarkTheme(): Boolean = readRoot().optBoolean("isDarkTheme", true)

    fun setDarkTheme(dark: Boolean) = mutate { it.put("isDarkTheme", dark) }

    fun getHeightPortraitDp(): Int = readRoot().optInt("heightPortraitDp", 250).coerceIn(150, 400)

    fun setHeightPortraitDp(dp: Int) = mutate { it.put("heightPortraitDp", dp.coerceIn(150, 400)) }

    fun getHeightLandscapeDp(): Int = readRoot().optInt("heightLandscapeDp", 170).coerceIn(120, 280)

    fun setHeightLandscapeDp(dp: Int) = mutate { it.put("heightLandscapeDp", dp.coerceIn(120, 280)) }

    fun getBottomOffsetDp(): Int = readRoot().optInt("bottomOffsetDp", 8).coerceIn(0, 120)

    fun setBottomOffsetDp(dp: Int) = mutate { it.put("bottomOffsetDp", dp.coerceIn(0, 120)) }

    fun getPerKeyText(cellIndex: Int): String {
        if (cellIndex !in 0 until GridHitTester.TOTAL_CELLS) return ""
        val arr = readRoot().optJSONArray("perKeyTexts") ?: return ""
        return if (cellIndex < arr.length()) arr.optString(cellIndex, "") else ""
    }

    fun setPerKeyText(cellIndex: Int, text: String) {
        if (cellIndex !in 0 until GridHitTester.TOTAL_CELLS) return
        mutate { obj ->
            val arr = obj.optJSONArray("perKeyTexts") ?: JSONArray()
            while (arr.length() < GridHitTester.TOTAL_CELLS) arr.put("")
            arr.put(cellIndex, clampText(text))
            obj.put("perKeyTexts", arr)
        }
    }

    fun clearAllPerKeyTexts() = mutate { obj ->
        val arr = JSONArray()
        repeat(GridHitTester.TOTAL_CELLS) { arr.put("") }
        obj.put("perKeyTexts", arr)
    }

    fun getAutoInputRandomMode(): Boolean = readRoot().optBoolean("autoInputRandomMode", false)

    fun setAutoInputRandomMode(random: Boolean) = mutate { it.put("autoInputRandomMode", random) }

    fun getAutoReduceKeyboardRender(): Boolean = readRoot().optBoolean("autoReduceKeyboardRender", false)

    fun setAutoReduceKeyboardRender(enabled: Boolean) = mutate { it.put("autoReduceKeyboardRender", enabled) }

    fun getAutoSendEnabled(): Boolean = readRoot().optBoolean("autoSendEnabled", false)

    fun setAutoSendEnabled(enabled: Boolean) = mutate { it.put("autoSendEnabled", enabled) }

    fun getAutoSendDelayMs(): Int = readRoot().optInt("autoSendDelayMs", 0).coerceIn(0, 1000)

    fun setAutoSendDelayMs(delayMs: Int) = mutate { it.put("autoSendDelayMs", delayMs.coerceIn(0, 1000)) }

    fun getAutoSendFilterMode(): AutoSendFilterMode =
        AutoSendFilterMode.fromId(readRoot().optString("autoSendFilterMode", AutoSendFilterMode.ALL.id))

    fun setAutoSendFilterMode(mode: AutoSendFilterMode) = mutate { it.put("autoSendFilterMode", mode.id) }

    fun getAutoSendFilterPackages(): List<String> {
        val arr = readRoot().optJSONArray("autoSendFilterPackages") ?: return emptyList()
        return AutoSendAppFilter.normalizePackages((0 until arr.length()).map { arr.optString(it, "") })
    }

    fun setAutoSendFilterPackages(packages: List<String>) = mutate { obj ->
        val arr = JSONArray()
        for (p in AutoSendAppFilter.normalizePackages(packages)) arr.put(p)
        obj.put("autoSendFilterPackages", arr)
    }

    fun getLastAutoPackageName(): String = readRoot().optString("lastAutoPackageName", "")

    fun setLastAutoPackageName(pkg: String) = mutate { it.put("lastAutoPackageName", pkg.trim()) }

    fun getAutoRandomCandidates(): List<String> {
        val arr = readRoot().optJSONArray("autoRandomCandidates") ?: return emptyList()
        return List(arr.length()) { idx -> arr.optString(idx, "") }.filter { it.isNotEmpty() }
    }

    fun setAutoRandomCandidates(lines: List<String>) = mutate { obj ->
        val arr = JSONArray()
        for (line in lines) {
            if (line.isNotEmpty()) arr.put(clampText(line))
        }
        obj.put("autoRandomCandidates", arr)
    }

    fun snapshot(): LightSnapshot {
        val obj = readRoot()
        return deserializeToSnapshot(obj.toString())
    }
}
