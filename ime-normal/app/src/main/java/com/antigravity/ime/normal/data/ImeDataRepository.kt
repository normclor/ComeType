package com.antigravity.ime.normal.data

import android.content.Context
import android.content.Intent
import com.antigravity.ime.normal.mozc.MozcBackend
import com.antigravity.ime.normal.mozc.NativeMozcBackend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicReference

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

    val mozcBackend: MozcBackend by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        NativeMozcBackend().apply {
            init(File(appContext.filesDir, "mozc_history.tsv"))
            try {
                val jpTsv = appContext.assets.open("mozc_jp_dict.tsv").bufferedReader().use { it.readText() }
                val enTsv = appContext.assets.open("mozc_en_dict.tsv").bufferedReader().use { it.readText() }
                loadSystemDictionaries(jpTsv, enTsv)
            } catch (_: Exception) {
                // Fallback to built-in lexicon if asset files are unavailable
            }
            setLearningEnabled(pendingLearningEnabled)
            isMozcInitialized = true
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
            pushCustomDictToMozc()
        }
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
