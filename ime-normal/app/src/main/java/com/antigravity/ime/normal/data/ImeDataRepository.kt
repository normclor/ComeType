package com.antigravity.ime.normal.data

import android.content.Context
import android.content.Intent
import com.antigravity.ime.normal.core.ExtraDictInstallResult
import com.antigravity.ime.normal.core.ExtraDictManager
import com.antigravity.ime.normal.core.ExtraDictMeta
import com.antigravity.ime.normal.core.NormalPrefs
import com.antigravity.ime.normal.core.SudachiDictTier
import com.antigravity.ime.normal.mozc.MozcBackend
import com.antigravity.ime.normal.mozc.MozcBackendFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream

data class TextPoolSnapshot(
    val allItems: List<TextPoolItemEntity> = emptyList(),
    val selectedKey1Texts: List<String> = emptyList(),
    val allKey2Texts: List<String> = emptyList(),
    val itemsById: Map<Long, String> = emptyMap()
)

/**
 * Thread-safe repository keeping an immutable in-memory TextPoolSnapshot for 0ms tap reads,
 * and pushing CustomDict mutations immediately to the JNI Mozc engine.
 */
class ImeDataRepository private constructor(context: Context) {

    companion object {
        const val ACTION_POOL_CHANGED = "com.antigravity.ime.normal.POOL_CHANGED"
        const val ACTION_DICT_CHANGED = "com.antigravity.ime.normal.DICT_CHANGED"
        const val ACTION_HISTORY_CLEAR = "com.antigravity.ime.normal.HISTORY_CLEAR"

        @Volatile
        private var INSTANCE: ImeDataRepository? = null

        fun getInstance(context: Context): ImeDataRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ImeDataRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val appContext = context.applicationContext
    private val db: AppDatabase by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppDatabase.getInstance(appContext)
    }
    private val textPoolDao: TextPoolDao by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        db.textPoolDao()
    }
    private val customDictDao: CustomDictDao by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        db.customDictDao()
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var isMozcInitialized: Boolean = false
        private set

    @Volatile
    private var pendingLearningEnabled: Boolean = true

    @Volatile
    private var loadedSudachiTier: SudachiDictTier = SudachiDictTier.CORE

    @Volatile
    private var loadedExtraDictSignature: String = ""

    private val sudachiFullFile = File(appContext.filesDir, "sudachi_full_dict.tsv")
    val extraDictManager = ExtraDictManager(appContext)

    val mozcBackend: MozcBackend by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MozcBackendFactory.create().apply {
            init(File(appContext.filesDir, "mozc_history.tsv"))
            val tier = NormalPrefs(appContext).snapshot().sudachiDictTier
            loadCombinedSystemDictionaries(this, tier)
            loadedSudachiTier = tier
            setLearningEnabled(pendingLearningEnabled)
            isMozcInitialized = true
        }
    }

    private fun loadCombinedSystemDictionaries(backend: MozcBackend, tier: SudachiDictTier) {
        try {
            val lexZ = appContext.assets.open("mozc_lex.bin.z").use { it.readBytes() }
            val connZ = appContext.assets.open("mozc_conn.bin.z").use { it.readBytes() }
            val auxZ = appContext.assets.open("mozc_aux.bin.z").use { it.readBytes() }
            val enTsv = appContext.assets.open("mozc_en_dict.tsv").bufferedReader().use { it.readText() }
            val extraPaths = ArrayList<String>()
            if (tier == SudachiDictTier.FULL && sudachiFullFile.exists()) {
                extraPaths.add(sudachiFullFile.absolutePath)
            }
            extraPaths.addAll(extraDictManager.getEnabledDictPaths())
            loadedExtraDictSignature = extraPaths.joinToString("|")
            backend.loadBinaryAssets(lexZ, connZ, auxZ, enTsv, extraPaths)
        } catch (_: Exception) {
            // Fallback to built-in lexicon if asset files are unavailable
        }
    }

    private val poolSnapshotRef = AtomicReference(TextPoolSnapshot())
    private val syncStampFile = File(appContext.filesDir, "db_sync.stamp")

    init {
        scope.launch {
            refreshTextPoolCache()
            // Prewarm native Mozc & user dictionary in background without blocking main thread
            mozcBackend
            pushCustomDictToMozc()
        }
    }

    fun syncStampLastModified(): Long = if (syncStampFile.exists()) syncStampFile.lastModified() else 0L

    private fun touchSyncAndBroadcast(action: String) {
        try {
            syncStampFile.writeText(System.currentTimeMillis().toString())
        } catch (_: Exception) {
        }
        appContext.sendBroadcast(Intent(action).setPackage(appContext.packageName))
    }

    fun refreshAsyncFromSync() {
        scope.launch {
            refreshTextPoolCache()
            val targetTier = NormalPrefs(appContext).snapshot().sudachiDictTier
            val extraSig = buildString {
                if (targetTier == SudachiDictTier.FULL && sudachiFullFile.exists()) {
                    append(sudachiFullFile.absolutePath)
                }
                val paths = extraDictManager.getEnabledDictPaths()
                if (paths.isNotEmpty()) {
                    if (isNotEmpty()) append('|')
                    append(paths.joinToString("|"))
                }
            }
            if (isMozcInitialized && (targetTier != loadedSudachiTier || extraSig != loadedExtraDictSignature)) {
                loadCombinedSystemDictionaries(mozcBackend, targetTier)
                loadedSudachiTier = targetTier
            }
            pushCustomDictToMozc()
        }
    }

    fun listExtraDicts(): List<ExtraDictMeta> = extraDictManager.listDicts()

    fun installExtraDict(name: String, inputStream: InputStream): ExtraDictInstallResult {
        val result = extraDictManager.installFromStream(name, inputStream)
        if (result.entryCount > 0) {
            if (isMozcInitialized) {
                val tier = NormalPrefs(appContext).snapshot().sudachiDictTier
                loadCombinedSystemDictionaries(mozcBackend, tier)
                loadedSudachiTier = tier
            }
            touchSyncAndBroadcast(ACTION_DICT_CHANGED)
        }
        return result
    }

    fun toggleExtraDict(id: String, enabled: Boolean): List<ExtraDictMeta> {
        val updated = extraDictManager.setEnabled(id, enabled)
        if (isMozcInitialized) {
            val tier = NormalPrefs(appContext).snapshot().sudachiDictTier
            loadCombinedSystemDictionaries(mozcBackend, tier)
            loadedSudachiTier = tier
        }
        touchSyncAndBroadcast(ACTION_DICT_CHANGED)
        return updated
    }

    fun deleteExtraDict(id: String): List<ExtraDictMeta> {
        val updated = extraDictManager.delete(id)
        if (isMozcInitialized) {
            val tier = NormalPrefs(appContext).snapshot().sudachiDictTier
            loadCombinedSystemDictionaries(mozcBackend, tier)
            loadedSudachiTier = tier
        }
        touchSyncAndBroadcast(ACTION_DICT_CHANGED)
        return updated
    }

    fun installSudachiFullFromStream(inputStream: InputStream): Int {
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
        val tmpFile = File(appContext.filesDir, "sudachi_full_dict.tsv.tmp")
        var count = 0
        textStream.bufferedReader(Charsets.UTF_8).use { reader ->
            tmpFile.bufferedWriter(Charsets.UTF_8).use { writer ->
                reader.lineSequence().forEach { raw ->
                    val line = raw.trimEnd('\r')
                    if (line.isNotEmpty() && !line.startsWith("#") && line.contains('\t')) {
                        writer.write(line)
                        writer.newLine()
                        count++
                    }
                }
            }
        }
        if (count == 0) {
            tmpFile.delete()
            return 0
        }
        if (sudachiFullFile.exists()) sudachiFullFile.delete()
        if (!tmpFile.renameTo(sudachiFullFile)) {
            tmpFile.copyTo(sudachiFullFile, overwrite = true)
            tmpFile.delete()
        }
        NormalPrefs(appContext).setSudachiDictTier(SudachiDictTier.FULL, count)
        if (isMozcInitialized) {
            loadCombinedSystemDictionaries(mozcBackend, SudachiDictTier.FULL)
            loadedSudachiTier = SudachiDictTier.FULL
        }
        touchSyncAndBroadcast(ACTION_DICT_CHANGED)
        return count
    }

    fun revertToSudachiCore() {
        if (sudachiFullFile.exists()) {
            sudachiFullFile.delete()
        }
        NormalPrefs(appContext).setSudachiDictTier(SudachiDictTier.CORE, 0)
        if (isMozcInitialized) {
            loadCombinedSystemDictionaries(mozcBackend, SudachiDictTier.CORE)
            loadedSudachiTier = SudachiDictTier.CORE
        }
        touchSyncAndBroadcast(ACTION_DICT_CHANGED)
    }

    fun refreshTextPoolAsync() {
        scope.launch { refreshTextPoolCache() }
    }

    fun pushCustomDictAsync() {
        scope.launch { pushCustomDictToMozc() }
    }

    fun clearHistoryFromSettings() {
        if (isMozcInitialized) {
            mozcBackend.clearHistory()
        } else {
            File(appContext.filesDir, "mozc_history.tsv").delete()
        }
        appContext.sendBroadcast(Intent(ACTION_HISTORY_CLEAR).setPackage(appContext.packageName))
    }

    fun setLearningEnabledIfReady(enabled: Boolean) {
        pendingLearningEnabled = enabled
        if (isMozcInitialized) {
            mozcBackend.setLearningEnabled(enabled)
        }
    }

    fun getPoolSnapshot(): TextPoolSnapshot = poolSnapshotRef.get()

    suspend fun refreshTextPoolCache() {
        val items = textPoolDao.getAllItems()
        val selected = items.filter { it.isSelectedForKey1Random }.map { it.text }
        val all = items.map { it.text }
        val map = items.associate { it.id to it.text }
        poolSnapshotRef.set(
            TextPoolSnapshot(
                allItems = items,
                selectedKey1Texts = selected,
                allKey2Texts = all,
                itemsById = map
            )
        )
    }

    suspend fun pushCustomDictToMozc() {
        val entries = customDictDao.getAll()
        mozcBackend.reloadUserDictionary(entries)
    }

    fun observeCategories(): Flow<List<TextCategoryEntity>> = textPoolDao.observeCategories()
    fun observePoolItems(): Flow<List<TextPoolItemEntity>> = textPoolDao.observeItems()
    fun observeCustomDict(): Flow<List<CustomDictEntryEntity>> = customDictDao.observeAll()

    suspend fun addCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        textPoolDao.insertCategory(TextCategoryEntity(name = trimmed))
    }

    suspend fun renameCategory(category: TextCategoryEntity, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        textPoolDao.updateCategory(category.copy(name = trimmed))
    }

    suspend fun deleteCategory(category: TextCategoryEntity) {
        textPoolDao.deleteCategory(category)
        refreshTextPoolCache()
    }

    suspend fun addPoolItem(categoryId: Long?, text: String, selectedForKey1: Boolean): Long {
        val id = textPoolDao.insertItem(
            TextPoolItemEntity(
                categoryId = categoryId,
                text = text,
                isSelectedForKey1Random = selectedForKey1
            )
        )
        refreshTextPoolCache()
        touchSyncAndBroadcast(ACTION_POOL_CHANGED)
        return id
    }

    suspend fun addBulkPoolItems(items: List<TextPoolItemEntity>) {
        if (items.isEmpty()) return
        textPoolDao.insertItems(items)
        refreshTextPoolCache()
        touchSyncAndBroadcast(ACTION_POOL_CHANGED)
    }

    suspend fun updatePoolItem(item: TextPoolItemEntity) {
        textPoolDao.updateItem(item)
        refreshTextPoolCache()
        touchSyncAndBroadcast(ACTION_POOL_CHANGED)
    }

    suspend fun deletePoolItem(item: TextPoolItemEntity) {
        textPoolDao.deleteItem(item)
        refreshTextPoolCache()
        touchSyncAndBroadcast(ACTION_POOL_CHANGED)
    }

    suspend fun exportPoolJson(fixedItemId: Long): String {
        val cats = textPoolDao.getAllCategories()
        val items = textPoolDao.getAllItems()
        return ImportExportManager.exportTextPoolJson(cats, items, fixedItemId)
    }

    suspend fun importPoolJson(json: String, replaceExisting: Boolean): Long? {
        val payload = ImportExportManager.parseTextPoolJson(json)
        if (replaceExisting) {
            textPoolDao.deleteAllItems()
            textPoolDao.deleteAllCategories()
        }
        val catIdMap = HashMap<Long, Long>()
        for (cat in payload.categories) {
            val newId = textPoolDao.insertCategory(cat.copy(id = 0))
            if (cat.id > 0) catIdMap[cat.id] = newId
        }
        var fixedNewId: Long? = null
        payload.items.forEachIndexed { idx, item ->
            val mappedCat = item.categoryId?.let { catIdMap[it] }
            val newId = textPoolDao.insertItem(item.copy(id = 0, categoryId = mappedCat))
            if (payload.fixedItemIndex == idx) {
                fixedNewId = newId
            }
        }
        refreshTextPoolCache()
        touchSyncAndBroadcast(ACTION_POOL_CHANGED)
        return fixedNewId
    }

    suspend fun addCustomDictEntry(reading: String, word: String, pos: WordPos): Boolean {
        val r = reading.trim()
        val w = word.trim()
        if (r.isEmpty() || w.isEmpty()) return false
        val id = customDictDao.insertIgnore(
            CustomDictEntryEntity(reading = r, word = w, pos = pos.mozcTag)
        )
        if (id == -1L) return false // duplicate (reading, word)
        pushCustomDictToMozc()
        touchSyncAndBroadcast(ACTION_DICT_CHANGED)
        return true
    }

    suspend fun updateCustomDictEntry(entry: CustomDictEntryEntity) {
        customDictDao.update(entry.copy(updatedAt = System.currentTimeMillis()))
        pushCustomDictToMozc()
        touchSyncAndBroadcast(ACTION_DICT_CHANGED)
    }

    suspend fun deleteCustomDictEntry(entry: CustomDictEntryEntity) {
        customDictDao.delete(entry)
        pushCustomDictToMozc()
        touchSyncAndBroadcast(ACTION_DICT_CHANGED)
    }

    suspend fun exportCustomDictTsv(): String {
        return ImportExportManager.exportCustomDictTsv(customDictDao.getAll())
    }

    suspend fun importCustomDictTsv(tsv: String): Int {
        val parsed = ImportExportManager.parseCustomDictTsv(tsv)
        var added = 0
        for (entry in parsed) {
            if (customDictDao.insertIgnore(entry) != -1L) {
                added++
            }
        }
        if (added > 0) {
            pushCustomDictToMozc()
            touchSyncAndBroadcast(ACTION_DICT_CHANGED)
        }
        return added
    }
}
