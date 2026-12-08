package com.antigravity.ime.normal.data

import org.json.JSONArray
import org.json.JSONObject

data class PoolImportPayload(
    val categories: List<TextCategoryEntity>,
    val items: List<TextPoolItemEntity>,
    val fixedItemIndex: Int?
)

/**
 * Pure Kotlin/org.json serialization for:
 * 1) Text Pool JSON (with category structure) & newline-delimited bulk paste
 * 2) Custom Dictionary TSV (Google Japanese Input / Gboard compatible: reading<TAB>word<TAB>pos)
 */
object ImportExportManager {

    fun exportTextPoolJson(
        categories: List<TextCategoryEntity>,
        items: List<TextPoolItemEntity>,
        fixedItemId: Long
    ): String {
        val root = JSONObject()
        root.put("version", 1)

        val catArray = JSONArray()
        for (cat in categories) {
            catArray.put(
                JSONObject()
                    .put("id", cat.id)
                    .put("name", cat.name)
                    .put("sortOrder", cat.sortOrder)
            )
        }
        root.put("categories", catArray)

        val itemArray = JSONArray()
        for (item in items) {
            itemArray.put(
                JSONObject()
                    .put("categoryId", item.categoryId ?: JSONObject.NULL)
                    .put("text", item.text)
                    .put("isSelectedForKey1Random", item.isSelectedForKey1Random)
                    .put("isFixed", item.id == fixedItemId && fixedItemId > 0L)
            )
        }
        root.put("items", itemArray)
        return root.toString(2)
    }

    fun parseTextPoolJson(jsonStr: String): PoolImportPayload {
        val root = JSONObject(jsonStr)
        val catArray = root.optJSONArray("categories") ?: JSONArray()
        val categories = mutableListOf<TextCategoryEntity>()
        for (i in 0 until catArray.length()) {
            val obj = catArray.getJSONObject(i)
            categories.add(
                TextCategoryEntity(
                    id = obj.optLong("id", 0L),
                    name = obj.optString("name", "カテゴリ"),
                    sortOrder = obj.optInt("sortOrder", i)
                )
            )
        }

        val itemArray = root.optJSONArray("items") ?: JSONArray()
        val items = mutableListOf<TextPoolItemEntity>()
        var fixedIdx: Int? = null
        for (i in 0 until itemArray.length()) {
            val obj = itemArray.getJSONObject(i)
            val catId = if (obj.isNull("categoryId")) null else obj.optLong("categoryId")
            val text = obj.optString("text", "")
            if (text.isNotEmpty()) {
                if (obj.optBoolean("isFixed", false)) {
                    fixedIdx = items.size
                }
                items.add(
                    TextPoolItemEntity(
                        categoryId = catId,
                        text = text,
                        isSelectedForKey1Random = obj.optBoolean("isSelectedForKey1Random", false)
                    )
                )
            }
        }
        return PoolImportPayload(categories, items, fixedIdx)
    }

    fun parseBulkLines(rawText: String, categoryId: Long?, selectedForKey1Random: Boolean): List<TextPoolItemEntity> {
        return rawText
            .split('\n', '\r')
            .map { it.trimEnd() }
            .filter { it.isNotEmpty() }
            .map {
                TextPoolItemEntity(
                    categoryId = categoryId,
                    text = it,
                    isSelectedForKey1Random = selectedForKey1Random
                )
            }
    }

    fun exportCustomDictTsv(entries: List<CustomDictEntryEntity>): String {
        val sb = StringBuilder()
        sb.append("# Antigravity IME Custom Dictionary (Gboard / Google Japanese Input TSV)\n")
        for (e in entries) {
            val r = e.reading.replace("\t", " ").replace("\n", "")
            val w = e.word.replace("\t", " ").replace("\n", "")
            val p = WordPos.fromAny(e.pos).mozcTag
            if (r.isNotEmpty() && w.isNotEmpty()) {
                sb.append(r).append('\t').append(w).append('\t').append(p).append('\n')
            }
        }
        return sb.toString()
    }

    fun parseCustomDictTsv(tsv: String): List<CustomDictEntryEntity> {
        val result = mutableListOf<CustomDictEntryEntity>()
        val seen = HashSet<Pair<String, String>>()
        for (rawLine in tsv.split('\n', '\r')) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val cols = line.split('\t')
            if (cols.size < 2) continue
            val reading = cols[0].trim()
            val word = cols[1].trim()
            if (reading.isEmpty() || word.isEmpty()) continue
            val pos = if (cols.size >= 3) WordPos.fromAny(cols[2]).mozcTag else WordPos.NOUN.mozcTag
            val key = reading to word
            if (seen.add(key)) {
                result.add(CustomDictEntryEntity(reading = reading, word = word, pos = pos))
            }
        }
        return result
    }
}
