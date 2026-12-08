package com.antigravity.ime.normal.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream

data class ExtraDictMeta(
    val id: String,
    val name: String,
    val format: String,
    val fileName: String,
    val entryCount: Int,
    val enabled: Boolean = true,
    val installedAtMs: Long = System.currentTimeMillis()
)

data class ExtraDictInstallResult(
    val meta: ExtraDictMeta?,
    val entryCount: Int,
    val detectedFormat: String
)

/**
 * Multi-dictionary manager for external proper-noun dictionaries:
 * - MeCab / NEologd CSV (surface,lid,rid,cost,pos1,...,reading_kata)
 * - SKK-JISYO (reading /cand1/cand2;note/)
 * - Mozc / Gboard / MS-IME TSV (reading<TAB>word[<TAB>cost_or_pos])
 * Supports plain text and gzip (.gz) streaming without OOM.
 */
class ExtraDictManager(context: Context) {

    companion object {
        const val INDEX_FILE_NAME = "extra_dicts_index.json"
        const val DICT_DIR_NAME = "extra_dicts"
        const val MAX_ENTRIES_PER_DICT = 300_000

        fun kataToHira(text: String): String {
            val sb = StringBuilder(text.length)
            for (ch in text) {
                if (ch in '\u30A1'..'\u30F6') {
                    sb.append((ch.code - 0x60).toChar())
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun sanitize(s: String): String {
            return s.replace("\t", " ").replace("\r", "").replace("\n", "").trim()
        }

        fun parseLineToTsv(rawLine: String): Pair<String, List<Triple<String, String, Int>>> {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";") || line.startsWith("!")) {
                return "" to emptyList()
            }

            // 1. TSV (Mozc / Gboard / MS-IME): reading\tword[\tcost_or_pos]
            if (line.contains('\t')) {
                val cols = line.split('\t')
                if (cols.size >= 2) {
                    val reading = sanitize(cols[0])
                    val word = sanitize(cols[1])
                    if (reading.isNotEmpty() && word.isNotEmpty() && reading.length <= 64 && word.length <= 80) {
                        val cost = cols.getOrNull(2)?.trim()?.toIntOrNull() ?: 1500
                        return "TSV" to listOf(Triple(reading, word, cost.coerceIn(50, 12000)))
                    }
                }
                return "" to emptyList()
            }

            // 2. SKK-JISYO: "reading /cand1/cand2;annotation/"
            val sp = line.indexOf(' ')
            if (sp > 0) {
                val reading = sanitize(line.substring(0, sp))
                val rest = line.substring(sp + 1).trim()
                if (rest.startsWith("/") && reading.isNotEmpty() && reading.length <= 64) {
                    val out = ArrayList<Triple<String, String, Int>>()
                    for (rawCand in rest.split('/')) {
                        val semi = rawCand.indexOf(';')
                        val cand = sanitize(if (semi >= 0) rawCand.substring(0, semi) else rawCand)
                        if (cand.isNotEmpty() && cand.length <= 80) {
                            out.add(Triple(reading, cand, 1400))
                        }
                    }
                    if (out.isNotEmpty()) return "SKK" to out
                }
            }

            // 3. MeCab / IPAdic / NEologd CSV: surface,lid,rid,cost,pos1,pos2,pos3,pos4,cform,ctype,base,reading,pron
            if (line.contains(',')) {
                val cols = line.split(',')
                if (cols.size >= 12) {
                    val surface = sanitize(cols[0])
                    val rawReading = sanitize(cols[11])
                    if (surface.isNotEmpty() && rawReading.isNotEmpty() && rawReading != "*") {
                        val reading = kataToHira(rawReading)
                        if (reading.isNotEmpty() && reading.length <= 64 && surface.length <= 80) {
                            val rawCost = cols[3].trim().toIntOrNull() ?: 3000
                            val normCost = (rawCost + 1000).coerceIn(50, 12000)
                            return "NEologd/MeCab" to listOf(Triple(reading, surface, normCost))
                        }
                    }
                }
            }

            return "" to emptyList()
        }

        fun serializeIndex(list: List<ExtraDictMeta>): String {
            val arr = JSONArray()
            for (m in list) {
                arr.put(
                    JSONObject()
                        .put("id", m.id)
                        .put("name", m.name)
                        .put("format", m.format)
                        .put("fileName", m.fileName)
                        .put("entryCount", m.entryCount)
                        .put("enabled", m.enabled)
                        .put("installedAtMs", m.installedAtMs)
                )
            }
            return arr.toString()
        }

        fun deserializeIndex(jsonStr: String): List<ExtraDictMeta> {
            val arr = JSONArray(jsonStr)
            val out = ArrayList<ExtraDictMeta>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val fileName = obj.optString("fileName", "").trim()
                if (id.isEmpty() || fileName.isEmpty()) continue
                out.add(
                    ExtraDictMeta(
                        id = id,
                        name = obj.optString("name", "拡張辞書"),
                        format = obj.optString("format", "TSV"),
                        fileName = fileName,
                        entryCount = obj.optInt("entryCount", 0),
                        enabled = obj.optBoolean("enabled", true),
                        installedAtMs = obj.optLong("installedAtMs", 0L)
                    )
                )
            }
            return out
        }
    }

    private val appContext = context.applicationContext
    private val indexFile = File(appContext.filesDir, INDEX_FILE_NAME)
    private val indexBakFile = File(appContext.filesDir, "$INDEX_FILE_NAME.bak")
    private val dictDir = File(appContext.filesDir, DICT_DIR_NAME).apply { mkdirs() }

    @Synchronized
    fun listDicts(): List<ExtraDictMeta> {
        for (f in listOf(indexFile, indexBakFile)) {
            if (f.exists()) {
                try {
                    return deserializeIndex(f.readText(Charsets.UTF_8))
                } catch (_: Exception) {
                }
            }
        }
        return emptyList()
    }

    @Synchronized
    private fun saveIndex(list: List<ExtraDictMeta>) {
        val json = serializeIndex(list)
        if (indexFile.exists()) {
            try {
                indexFile.copyTo(indexBakFile, overwrite = true)
            } catch (_: Exception) {
            }
        }
        val tmp = File(appContext.filesDir, "$INDEX_FILE_NAME.tmp")
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(json, Charsets.UTF_8)
            tmp.delete()
        }
    }

    @Synchronized
    fun installFromStream(displayName: String, inputStream: InputStream): ExtraDictInstallResult {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(4)
        val b0 = buffered.read()
        val b1 = buffered.read()
        buffered.reset()
        val textStream: InputStream = if (b0 == 0x1F && b1 == 0x8B) {
            GZIPInputStream(buffered)
        } else {
            buffered
        }

        val id = "ed_${System.currentTimeMillis()}"
        val fileName = "$id.tsv"
        val destFile = File(dictDir, fileName)
        val tmpFile = File(dictDir, "$fileName.tmp")
        var count = 0
        var detectedFormat = "TSV"

        textStream.bufferedReader(Charsets.UTF_8).use { reader ->
            tmpFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                for (rawLine in reader.lineSequence()) {
                    if (count >= MAX_ENTRIES_PER_DICT) break
                    val (fmt, entries) = parseLineToTsv(rawLine)
                    if (fmt.isNotEmpty()) detectedFormat = fmt
                    for ((r, w, c) in entries) {
                        if (count >= MAX_ENTRIES_PER_DICT) break
                        writer.write("$r\t$w\t$c")
                        writer.newLine()
                        count++
                    }
                }
            }
        }

        if (count == 0) {
            tmpFile.delete()
            return ExtraDictInstallResult(null, 0, "")
        }

        if (!tmpFile.renameTo(destFile)) {
            tmpFile.copyTo(destFile, overwrite = true)
            tmpFile.delete()
        }

        val meta = ExtraDictMeta(
            id = id,
            name = displayName.trim().ifEmpty { "固有名詞辞書 ($detectedFormat)" },
            format = detectedFormat,
            fileName = fileName,
            entryCount = count,
            enabled = true,
            installedAtMs = System.currentTimeMillis()
        )
        val updated = listDicts() + meta
        saveIndex(updated)
        return ExtraDictInstallResult(meta, count, detectedFormat)
    }

    @Synchronized
    fun setEnabled(id: String, enabled: Boolean): List<ExtraDictMeta> {
        val updated = listDicts().map { if (it.id == id) it.copy(enabled = enabled) else it }
        saveIndex(updated)
        return updated
    }

    @Synchronized
    fun delete(id: String): List<ExtraDictMeta> {
        val current = listDicts()
        current.firstOrNull { it.id == id }?.let { meta ->
            File(dictDir, meta.fileName).delete()
        }
        val updated = current.filterNot { it.id == id }
        saveIndex(updated)
        return updated
    }

    @Synchronized
    fun getEnabledDictPaths(): List<String> {
        return listDicts()
            .filter { it.enabled }
            .mapNotNull { meta ->
                val f = File(dictDir, meta.fileName)
                if (f.exists()) f.absolutePath else null
            }
    }
}
