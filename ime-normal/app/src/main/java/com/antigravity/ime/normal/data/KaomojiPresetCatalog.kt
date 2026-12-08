package com.antigravity.ime.normal.data

import android.content.Context
import org.json.JSONObject

data class KaomojiCategory(
    val name: String,
    val items: List<String>
)

/**
 * Loads and filters the bundled kaomoji preset catalog (assets/kaomoji_presets.json),
 * merged from Simeji (simeji.me/kaomoji) and 顔文字屋 (kaomojiya.org).
 */
object KaomojiPresetCatalog {

    @Volatile
    private var cached: List<KaomojiCategory>? = null

    fun loadFromAssets(context: Context): List<KaomojiCategory> {
        cached?.let { return it }
        val json = context.assets.open("kaomoji_presets.json").bufferedReader().use { it.readText() }
        return parseJson(json).also { cached = it }
    }

    fun parseJson(jsonStr: String): List<KaomojiCategory> {
        val root = JSONObject(jsonStr)
        val arr = root.optJSONArray("categories") ?: return emptyList()
        val out = ArrayList<KaomojiCategory>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val name = obj.optString("name", "").trim()
            val itemsArr = obj.optJSONArray("items") ?: continue
            val items = ArrayList<String>(itemsArr.length())
            for (j in 0 until itemsArr.length()) {
                val w = itemsArr.optString(j, "").trim()
                if (w.isNotEmpty()) items.add(w)
            }
            if (name.isNotEmpty() && items.isNotEmpty()) {
                out.add(KaomojiCategory(name = name, items = items))
            }
        }
        return out
    }

    fun filter(
        categories: List<KaomojiCategory>,
        categoryName: String?,
        query: String
    ): List<String> {
        val q = query.trim()
        val targetCats = if (categoryName.isNullOrBlank()) {
            categories
        } else {
            categories.filter { it.name == categoryName }
        }
        val seen = LinkedHashSet<String>()
        for (cat in targetCats) {
            val catMatches = q.isNotEmpty() && cat.name.contains(q, ignoreCase = true)
            for (item in cat.items) {
                if (q.isEmpty() || catMatches || item.contains(q, ignoreCase = true)) {
                    seen.add(item)
                }
            }
        }
        return seen.toList()
    }
}
