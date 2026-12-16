package com.antigravity.ime.normal.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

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
 * Multi-dictionary manager for external Japanese dictionaries:
 * - MeCab / IPAdic / NEologd CSV (12+ cols)
 * - SudachiDict CSV (18+ cols)
 * - UniDic CSV (17+ cols)
 * - Japan Post Postal Code CSV (KEN_ALL.CSV / utf_ken_all.csv)
 * - SKK-JISYO (EUC-JP / UTF-8, okuri-ari skipping, Lisp concat decoding)
 * - Mozc OSS system dictionary 5-column TSV (reading\tlid\trid\tcost\tsurface)
 * - Gboard / Google Japanese Input / MS-IME (UTF-16LE/BE) / ATOK (Shift_JIS) TSV
 * - macOS / iOS Text Replacement (.plist XML & Kotoeri CSV)
 * Supports plain text, .gz, and .zip (e.g. Gboard PersonalDictionary.zip) streaming without OOM.
 */
class ExtraDictManager(context: Context) {

    companion object {
        const val INDEX_FILE_NAME = "extra_dicts_index.json"
        const val DICT_DIR_NAME = "extra_dicts"
        const val MAX_ENTRIES_PER_DICT = 400_000

        private val ZIP_SKIP_EXTS = setOf(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".ico", ".pdf",
            ".bin", ".so", ".dll", ".exe", ".apk", ".dex", ".class"
        )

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
            return s.replace("\uFEFF", "").replace("\t", " ").replace("\r", "").replace("\n", "").trim()
        }

        private fun isDigits(s: String): Boolean {
            if (s.isEmpty()) return false
            for (c in s) if (c !in '0'..'9') return false
            return true
        }

        private fun isKatakanaLike(s: String): Boolean {
            if (s.isEmpty()) return false
            var hasKata = false
            for (c in s) {
                if (c in '\u30A1'..'\u30FC') hasKata = true
                else if (c !in '・'..'ー') return false
            }
            return hasKata
        }

        fun detectCharset(sample: ByteArray): Charset {
            if (sample.size >= 3 &&
                (sample[0].toInt() and 0xFF) == 0xEF &&
                (sample[1].toInt() and 0xFF) == 0xBB &&
                (sample[2].toInt() and 0xFF) == 0xBF
            ) {
                return Charsets.UTF_8
            }
            if (sample.size >= 2) {
                val b0 = sample[0].toInt() and 0xFF
                val b1 = sample[1].toInt() and 0xFF
                if (b0 == 0xFF && b1 == 0xFE) return Charsets.UTF_16LE
                if (b0 == 0xFE && b1 == 0xFF) return Charsets.UTF_16BE
            }

            // Strict UTF-8 validation (allow trailing incomplete byte sequence only on full 16KB sample)
            try {
                val dec = Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                val out = java.nio.CharBuffer.allocate(sample.size)
                val res = dec.decode(ByteBuffer.wrap(sample), out, sample.size < 16384)
                if (!res.isError) return Charsets.UTF_8
            } catch (_: Exception) {
            }

            // Score EUC-JP vs Shift_JIS (MS932)
            var eucScore = 0
            var sjisScore = 0
            var i = 0
            while (i + 1 < sample.size) {
                val b0 = sample[i].toInt() and 0xFF
                val b1 = sample[i + 1].toInt() and 0xFF
                if (b0 < 0x80) {
                    i++
                    continue
                }
                val isEucPair = (b0 in 0xA1..0xFE && b1 in 0xA1..0xFE) ||
                    (b0 == 0x8E && b1 in 0xA1..0xDF)
                val isSjisPair = ((b0 in 0x81..0x9F) || (b0 in 0xE0..0xFC)) &&
                    ((b1 in 0x40..0x7E) || (b1 in 0x80..0xFC))
                if (isEucPair && !isSjisPair) eucScore += 3
                else if (isSjisPair && !isEucPair) sjisScore += 3
                else if (isEucPair && isSjisPair) {
                    // EUC-JP hiragana/katakana (0xA4/0xA5 + 0xA1..0xF6) vs SJIS 0x82/0x83
                    if (b0 == 0xA4 || b0 == 0xA5) eucScore += 2
                    else if (b0 == 0x82 || b0 == 0x83) sjisScore += 2
                    else eucScore += 1
                }
                i += 2
            }

            return when {
                sjisScore > eucScore -> runCatching { Charset.forName("MS932") }.getOrDefault(Charsets.UTF_8)
                eucScore > 0 -> runCatching { Charset.forName("EUC-JP") }.getOrDefault(Charsets.UTF_8)
                else -> Charsets.UTF_8
            }
        }

        fun splitCsvLine(line: String): List<String> {
            val out = ArrayList<String>(16)
            val sb = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < line.length) {
                val c = line[i]
                if (inQuotes) {
                    if (c == '"') {
                        if (i + 1 < line.length && line[i + 1] == '"') {
                            sb.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        sb.append(c)
                    }
                } else {
                    when (c) {
                        '"' -> inQuotes = true
                        ',' -> {
                            out.add(sb.toString())
                            sb.setLength(0)
                        }
                        else -> sb.append(c)
                    }
                }
                i++
            }
            out.add(sb.toString())
            return out
        }

        fun decodeSkkCandidate(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("(concat ") || !trimmed.endsWith(")")) {
                return sanitize(trimmed)
            }
            val sb = StringBuilder()
            var inStr = false
            var esc = false
            var i = 8
            val end = trimmed.length - 1
            while (i < end) {
                val c = trimmed[i]
                if (!inStr) {
                    if (c == '"') inStr = true
                    i++
                    continue
                }
                if (esc) {
                    when (c) {
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        'n' -> {}
                        '0' -> {
                            if (i + 2 < end && trimmed[i + 1] == '5' && trimmed[i + 2] == '7') {
                                sb.append('/')
                                i += 2
                            } else if (i + 2 < end && trimmed[i + 1] == '7' && trimmed[i + 2] == '3') {
                                sb.append(';')
                                i += 2
                            }
                        }
                        else -> sb.append(c)
                    }
                    esc = false
                } else if (c == '\\') {
                    esc = true
                } else if (c == '"') {
                    inStr = false
                } else {
                    sb.append(c)
                }
                i++
            }
            return sanitize(sb.toString())
        }

        private fun unescapeXml(s: String): String {
            return s.replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
        }

        fun parsePlistXml(xmlText: String): List<Triple<String, String, Int>> {
            val out = ArrayList<Triple<String, String, Int>>()
            val dictRegex = Regex("<dict>(.*?)</dict>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val pairRegex = Regex("<key>\\s*([^<]+?)\\s*</key>\\s*<string>(.*?)</string>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            for (m in dictRegex.findAll(xmlText)) {
                var shortcut = ""
                var phrase = ""
                for (pm in pairRegex.findAll(m.groupValues[1])) {
                    val k = pm.groupValues[1].trim()
                    val v = sanitize(unescapeXml(pm.groupValues[2]))
                    if (k == "shortcut") shortcut = v
                    else if (k == "phrase") phrase = v
                }
                if (shortcut.isNotEmpty() && phrase.isNotEmpty() && shortcut.length <= 64 && phrase.length <= 80) {
                    out.add(Triple(shortcut, phrase, 1200))
                }
            }
            return out
        }

        private fun isSkkOkuriAriKey(reading: String): Boolean {
            if (reading.length < 2) return false
            val last = reading.last()
            val prev = reading[reading.length - 2]
            return last in 'a'..'z' && prev > '\u007F'
        }

        fun parseLineToTsv(rawLine: String): Pair<String, List<Triple<String, String, Int>>> {
            val line = rawLine.replace("\uFEFF", "").trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";") || line.startsWith("!")) {
                return "" to emptyList()
            }

            // 1. TSV family (Mozc OSS 5-col, Gboard, Google Japanese Input, MS-IME, ATOK, ComeType)
            if (line.contains('\t')) {
                val cols = line.split('\t')
                if (cols.size >= 5) {
                    val lid = cols[1].trim().toIntOrNull()
                    val rid = cols[2].trim().toIntOrNull()
                    val cost = cols[3].trim().toIntOrNull()
                    if (lid != null && rid != null && cost != null) {
                        val reading = sanitize(cols[0])
                        val word = sanitize(cols[4])
                        if (reading.isNotEmpty() && word.isNotEmpty() && reading.length <= 64 && word.length <= 80) {
                            return "Mozc OSS" to listOf(Triple(reading, word, cost.coerceIn(50, 12000)))
                        }
                        return "" to emptyList()
                    }
                }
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
                    if (isSkkOkuriAriKey(reading)) return "" to emptyList()
                    val out = ArrayList<Triple<String, String, Int>>()
                    for (rawCand in rest.split('/')) {
                        if (rawCand.isEmpty()) continue
                        val cand = if (rawCand.trimStart().startsWith("(concat ")) {
                            decodeSkkCandidate(rawCand)
                        } else {
                            val semi = rawCand.indexOf(';')
                            sanitize(if (semi >= 0) rawCand.substring(0, semi) else rawCand)
                        }
                        if (cand.isNotEmpty() && cand.length <= 80) {
                            out.add(Triple(reading, cand, 1400))
                        }
                    }
                    if (out.isNotEmpty()) return "SKK" to out
                }
            }

            // 3. CSV family (KEN_ALL postal, SudachiDict CSV, UniDic CSV, MeCab/NEologd CSV, macOS CSV)
            if (line.contains(',')) {
                val cols = splitCsvLine(line)

                // 3a. Japan Post KEN_ALL.CSV / utf_ken_all.csv
                if (cols.size >= 9) {
                    val zip = sanitize(cols[2])
                    val pref = sanitize(cols[6])
                    val city = sanitize(cols[7])
                    val townRaw = sanitize(cols[8])
                    if (zip.length == 7 && isDigits(zip) && pref.isNotEmpty() && pref[0] > '\u007F') {
                        val townClean = if (townRaw == "以下に掲載がない場合") "" else townRaw.substringBefore("（").trim()
                        val addr = sanitize(pref + city + townClean)
                        if (addr.isNotEmpty() && addr.length <= 80) {
                            val zipHyphen = "${zip.substring(0, 3)}-${zip.substring(3)}"
                            return "郵便番号CSV" to listOf(
                                Triple(zip, addr, 1200),
                                Triple(zipHyphen, addr, 1200)
                            )
                        }
                        return "" to emptyList()
                    }
                }

                // 3b. UniDic CSV (17+ cols, lForm at col 10, orth at col 12 or surface at col 0)
                if (cols.size >= 17 && isKatakanaLike(sanitize(cols[10]))) {
                    val rawReading = sanitize(cols[10])
                    val orth = sanitize(cols[12]).ifEmpty { sanitize(cols[0]) }
                    val reading = kataToHira(rawReading)
                    if (orth.isNotEmpty() && reading.isNotEmpty() && reading.length <= 64 && orth.length <= 80) {
                        val rawCost = cols[3].trim().toIntOrNull() ?: 3000
                        val normCost = (rawCost + 1000).coerceIn(50, 12000)
                        return "UniDic CSV" to listOf(Triple(reading, orth, normCost))
                    }
                    return "" to emptyList()
                }

                // 3c. SudachiDict CSV (18+ cols)
                if (cols.size >= 18) {
                    val surface = sanitize(cols[0])
                    val rawReading = sanitize(cols[11])
                    if (surface.isNotEmpty() && rawReading.isNotEmpty() && rawReading != "*") {
                        val reading = kataToHira(rawReading)
                        if (reading.isNotEmpty() && reading.length <= 64 && surface.length <= 80) {
                            val rawCost = cols[3].trim().toIntOrNull() ?: 3000
                            val normCost = (rawCost + 1000).coerceIn(50, 12000)
                            return "SudachiDict CSV" to listOf(Triple(reading, surface, normCost))
                        }
                    }
                    return "" to emptyList()
                }

                // 3d. MeCab / IPAdic / NEologd CSV (12+ cols)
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
                    return "" to emptyList()
                }

                // 3e. macOS / Kotoeri 2-4 col CSV ("reading","word","pos")
                if (cols.size in 2..4) {
                    val reading = sanitize(cols[0])
                    val word = sanitize(cols[1])
                    if (reading.isNotEmpty() && word.isNotEmpty() && !isDigits(reading) &&
                        reading.length <= 64 && word.length <= 80
                    ) {
                        return "CSV" to listOf(Triple(reading, word, 1400))
                    }
                }
            }

            return "" to emptyList()
        }

        private fun parseSingleTextStream(
            stream: InputStream,
            maxRemaining: Int,
            seen: HashSet<String>,
            emit: (String, String, Int) -> Unit
        ): Pair<String, Int> {
            val sample = ByteArray(16384)
            val bis = BufferedInputStream(stream, 65536)
            bis.mark(sample.size + 64)
            val nRead = bis.read(sample)
            if (nRead <= 0) return "" to 0
            bis.reset()

            val actualSample = if (nRead == sample.size) sample else sample.copyOf(nRead)
            val charset = detectCharset(actualSample)

            // Detect .plist XML in sample
            val sampleText = String(actualSample, charset)
            if (sampleText.contains("<plist", ignoreCase = true) ||
                sampleText.contains("<key>shortcut</key>", ignoreCase = true)
            ) {
                val fullXml = bis.bufferedReader(charset).use { it.readText() }
                val entries = parsePlistXml(fullXml)
                var added = 0
                for ((r, w, c) in entries) {
                    if (added >= maxRemaining) break
                    if (seen.size < MAX_ENTRIES_PER_DICT && !seen.add("$r\t$w")) continue
                    emit(r, w, c)
                    added++
                }
                return "macOS/Kotoeri" to added
            }

            var headerFormat = ""
            var detectedFormat = ""
            var inSkkOkuriAri = false
            var added = 0

            bis.bufferedReader(charset).use { reader ->
                for (rawLine in reader.lineSequence()) {
                    if (added >= maxRemaining) break
                    val trimmed = rawLine.replace("\uFEFF", "").trim()
                    if (trimmed.isEmpty()) continue
                    if (trimmed.startsWith("#") || trimmed.startsWith(";") || trimmed.startsWith("!")) {
                        when {
                            trimmed.contains("Gboard Dictionary", ignoreCase = true) -> headerFormat = "Gboard"
                            trimmed.startsWith("!Microsoft IME", ignoreCase = true) -> headerFormat = "MS-IME"
                            trimmed.startsWith("!!ATOK_TANGO", ignoreCase = true) -> headerFormat = "ATOK"
                            trimmed.startsWith(";; okuri-ari entries.") -> inSkkOkuriAri = true
                            trimmed.startsWith(";; okuri-nasi entries.") -> inSkkOkuriAri = false
                        }
                        continue
                    }
                    if (inSkkOkuriAri) continue

                    val (fmt, entries) = parseLineToTsv(trimmed)
                    if (fmt.isNotEmpty() && detectedFormat.isEmpty()) {
                        detectedFormat = fmt
                    }
                    for ((r, w, c) in entries) {
                        if (added >= maxRemaining) break
                        if (seen.size < MAX_ENTRIES_PER_DICT && !seen.add("$r\t$w")) continue
                        emit(r, w, c)
                        added++
                    }
                }
            }

            val finalFmt = if (headerFormat.isNotEmpty() && (detectedFormat.isEmpty() || detectedFormat == "TSV")) {
                headerFormat
            } else {
                detectedFormat
            }
            return finalFmt to added
        }

        /**
         * Pure-JVM stream parser (supports plain text, .gz, .zip, auto-charset, and all 10+ dictionary formats).
         */
        fun parseStreamToEntries(
            inputStream: InputStream,
            maxEntries: Int = MAX_ENTRIES_PER_DICT,
            emit: (String, String, Int) -> Unit
        ): Pair<String, Int> {
            val buffered = BufferedInputStream(inputStream, 65536)
            buffered.mark(8)
            val b0 = buffered.read()
            val b1 = buffered.read()
            buffered.reset()

            val seen = HashSet<String>(4096)

            if (b0 == 0x50 && b1 == 0x4B) {
                var total = 0
                var detectedFmt = ""
                ZipInputStream(buffered).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null && total < maxEntries) {
                        val nameLower = entry.name.lowercase(Locale.ROOT)
                        val skip = entry.isDirectory ||
                            nameLower.startsWith("__macosx/") ||
                            nameLower.substringAfterLast('/').startsWith(".") ||
                            ZIP_SKIP_EXTS.any { nameLower.endsWith(it) }
                        if (!skip) {
                            val bytes = readZipEntryBytes(zis)
                            if (bytes.isNotEmpty()) {
                                val (fmt, cnt) = parseSingleTextStream(
                                    ByteArrayInputStream(bytes),
                                    maxEntries - total,
                                    seen,
                                    emit
                                )
                                if (fmt.isNotEmpty() && detectedFmt.isEmpty()) detectedFmt = fmt
                                total += cnt
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                return (detectedFmt.ifEmpty { "ZIP" }) to total
            }

            val textStream: InputStream = if (b0 == 0x1F && b1 == 0x8B) {
                GZIPInputStream(buffered)
            } else {
                buffered
            }
            val (fmt, total) = parseSingleTextStream(textStream, maxEntries, seen, emit)
            return (fmt.ifEmpty { "TSV" }) to total
        }

        private fun readZipEntryBytes(zis: ZipInputStream): ByteArray {
            val baos = ByteArrayOutputStream(8192)
            val buf = ByteArray(16384)
            while (true) {
                val n = zis.read(buf)
                if (n <= 0) break
                baos.write(buf, 0, n)
            }
            return baos.toByteArray()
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
        val id = "ed_${System.currentTimeMillis()}"
        val fileName = "$id.tsv"
        val destFile = File(dictDir, fileName)
        val tmpFile = File(dictDir, "$fileName.tmp")
        var count = 0
        var detectedFormat = "TSV"

        tmpFile.bufferedWriter(Charsets.UTF_8).use { writer ->
            val (fmt, parsedCount) = parseStreamToEntries(inputStream, MAX_ENTRIES_PER_DICT) { r, w, c ->
                writer.write("$r\t$w\t$c")
                writer.newLine()
            }
            detectedFormat = fmt
            count = parsedCount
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
