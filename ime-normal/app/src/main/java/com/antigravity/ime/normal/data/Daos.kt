package com.antigravity.ime.normal.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TextPoolDao {
    @Query("SELECT * FROM text_categories ORDER BY sortOrder ASC, id ASC")
    fun observeCategories(): Flow<List<TextCategoryEntity>>

    @Query("SELECT * FROM text_categories ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllCategories(): List<TextCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: TextCategoryEntity): Long

    @Update
    suspend fun updateCategory(category: TextCategoryEntity)

    @Delete
    suspend fun deleteCategory(category: TextCategoryEntity)

    @Query("SELECT * FROM text_pool_items ORDER BY id ASC")
    fun observeItems(): Flow<List<TextPoolItemEntity>>

    @Query("SELECT * FROM text_pool_items ORDER BY id ASC")
    suspend fun getAllItems(): List<TextPoolItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItem(item: TextPoolItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<TextPoolItemEntity>): List<Long>

    @Update
    suspend fun updateItem(item: TextPoolItemEntity)

    @Delete
    suspend fun deleteItem(item: TextPoolItemEntity)

    @Query("DELETE FROM text_pool_items")
    suspend fun deleteAllItems()

    @Query("DELETE FROM text_categories")
    suspend fun deleteAllCategories()
}

@Dao
interface CustomDictDao {
    @Query("SELECT * FROM custom_dict_entries ORDER BY reading ASC, word ASC")
    fun observeAll(): Flow<List<CustomDictEntryEntity>>

    @Query("SELECT * FROM custom_dict_entries ORDER BY reading ASC, word ASC")
    suspend fun getAll(): List<CustomDictEntryEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entry: CustomDictEntryEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: CustomDictEntryEntity): Long

    @Update
    suspend fun update(entry: CustomDictEntryEntity)

    @Delete
    suspend fun delete(entry: CustomDictEntryEntity)

    @Query("DELETE FROM custom_dict_entries")
    suspend fun deleteAll()
}
