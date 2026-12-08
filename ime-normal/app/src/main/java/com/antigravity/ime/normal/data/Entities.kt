package com.antigravity.ime.normal.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "text_categories")
data class TextCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0
)

@Entity(
    tableName = "text_pool_items",
    foreignKeys = [
        ForeignKey(
            entity = TextCategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("categoryId")]
)
data class TextPoolItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: Long? = null,
    val text: String,
    val isSelectedForKey1Random: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

enum class WordPos(val jaLabel: String, val mozcTag: String) {
    NOUN("名詞", "名詞"),
    PROPER_NOUN("固有名詞", "固有名詞"),
    PERSON_NAME("人名", "人名"),
    PLACE_NAME("地名", "地名"),
    EMOTICON("顔文字", "顔文字"),
    ABBREVIATION("短縮よみ", "短縮よみ");

    companion object {
        fun fromAny(value: String?): WordPos {
            if (value.isNullOrBlank()) return NOUN
            val v = value.trim()
            return entries.firstOrNull {
                it.name.equals(v, ignoreCase = true) ||
                    it.jaLabel == v ||
                    it.mozcTag == v
            } ?: NOUN
        }
    }
}

@Entity(
    tableName = "custom_dict_entries",
    indices = [Index(value = ["reading", "word"], unique = true)]
)
data class CustomDictEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reading: String,
    val word: String,
    val pos: String = WordPos.NOUN.mozcTag,
    val updatedAt: Long = System.currentTimeMillis()
)
