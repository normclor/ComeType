package com.antigravity.ime.normal.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TextCategoryEntity::class,
        TextPoolItemEntity::class,
        CustomDictEntryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun textPoolDao(): TextPoolDao
    abstract fun customDictDao(): CustomDictDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "antigravity_ime_normal.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
