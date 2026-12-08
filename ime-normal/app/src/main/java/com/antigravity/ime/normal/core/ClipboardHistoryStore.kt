package com.antigravity.ime.normal.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ClipboardItem(
    val id: String,
    val text: String,
    val pinned: Boolean = false,
    val timestampMs: Long
)

/**
 * Atomic JSON store for Clipboard History & Pin Bar (max 30 items, pinned items preserved).
 */
class ClipboardHistoryStore(context: Context) {

    companion object {
        const val FILE_NAME = "clipboard_history.json"
        const val MAX_ITEMS = 30
        const val MAX_TEXT_LENGTH = 5000

        fun sortItems(items: List<ClipboardItem>): List<ClipboardItem> {
            return items.sortedWith(
                compareByDescending<ClipboardItem> { it.pinned }
                    .thenByDescending { it.timestampMs }
            )
        }

        fun addOrBump(
            current: List<ClipboardItem>,
            rawText: String,
            nowMs: Long = System.currentTimeMillis()
        ): List<ClipboardItem> {
            if (rawText.isEmpty()) return current
            val clamped = if (rawText.length > MAX_TEXT_LENGTH) rawText.substring(0, MAX_TEXT_LENGTH) else rawText
            val existing = current.firstOrNull { it.text == clamped }
            val updated = if (existing != null) {
                current.map {
                    if (it.id == existing.id) it.copy(timestampMs = nowMs) else it
                }
            } else {
                val newItem = ClipboardItem(
                    id = "clip_${nowMs}_${clamped.hashCode()}",
                    text = clamped,
                    pinned = false,
                    timestampMs = nowMs
                )
                current + newItem
            }
            return trimToMax(sortItems(updated))
        }

        private fun trimToMax(sorted: List<ClipboardItem>): List<ClipboardItem> {
            if (sorted.size <= MAX_ITEMS) return sorted
            val pinned = sorted.filter { it.pinned }
            val unpinned = sorted.filterNot { it.pinned }
            val keepUnpinned = (MAX_ITEMS - pinned.size).coerceAtLeast(0)
            return sortItems(pinned.take(MAX_ITEMS) + unpinned.take(keepUnpinned))
        }

        fun togglePin(current: List<ClipboardItem>, id: String): List<ClipboardItem> {
            return sortItems(current.map { if (it.id == id) it.copy(pinned = !it.pinned) else it })
        }

        fun remove(current: List<ClipboardItem>, id: String): List<ClipboardItem> {
            return current.filterNot { it.id == id }
        }

        fun clearUnpinned(current: List<ClipboardItem>): List<ClipboardItem> {
            return current.filter { it.pinned }
        }

        fun serialize(items: List<ClipboardItem>): String {
            val arr = JSONArray()
            for (item in items) {
                arr.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("text", item.text)
                        .put("pinned", item.pinned)
                        .put("ts", item.timestampMs)
                )
            }
            return arr.toString()
        }

        fun deserialize(jsonStr: String): List<ClipboardItem> {
            val arr = JSONArray(jsonStr)
            val list = ArrayList<ClipboardItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("text", "")
                if (text.isEmpty()) continue
                list.add(
                    ClipboardItem(
                        id = obj.optString("id", "clip_$i"),
                        text = text,
                        pinned = obj.optBoolean("pinned", false),
                        timestampMs = obj.optLong("ts", 0L)
                    )
                )
            }
            return sortItems(list)
        }
    }

    private val appContext = context.applicationContext
    private val storeFile = File(appContext.filesDir, FILE_NAME)

    @Synchronized
    fun load(): List<ClipboardItem> {
        if (!storeFile.exists()) return emptyList()
        return try {
            deserialize(storeFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun save(items: List<ClipboardItem>) {
        val json = serialize(items)
        val tmp = File(appContext.filesDir, "$FILE_NAME.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(storeFile)) {
            storeFile.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
    }

    @Synchronized
    fun recordCopy(text: String): List<ClipboardItem> {
        val next = addOrBump(load(), text)
        save(next)
        return next
    }

    @Synchronized
    fun togglePin(id: String): List<ClipboardItem> {
        val next = togglePin(load(), id)
        save(next)
        return next
    }

    @Synchronized
    fun delete(id: String): List<ClipboardItem> {
        val next = remove(load(), id)
        save(next)
        return next
    }

    @Synchronized
    fun clearUnpinned(): List<ClipboardItem> {
        val next = clearUnpinned(load())
        save(next)
        return next
    }
}
