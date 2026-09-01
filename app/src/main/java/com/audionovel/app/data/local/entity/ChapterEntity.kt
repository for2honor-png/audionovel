package com.audionovel.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.audionovel.app.domain.model.GenerationStatus

/**
 * The `chapters` table. Deleting a [BookEntity] cascades here. The brief's `index`
 * column is stored as `chapter_index` — `index` is a reserved word in SQLite;
 * the domain [com.audionovel.app.domain.model.Chapter.index] maps to it.
 * [filePath] (the muxed `.m4a`) and [durationMs] are set once the chapter encodes.
 */
@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["book_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("book_id")],
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "book_id")
    val bookId: Long,
    @ColumnInfo(name = "chapter_index")
    val index: Int,
    val title: String,
    @ColumnInfo(name = "file_path")
    val filePath: String? = null,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0,
    val status: GenerationStatus = GenerationStatus.PENDING,
)
