package com.audionovel.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.audionovel.app.domain.model.GenerationStatus

/**
 * The `chunks` table — the unit of TTS generation and billing. Deleting a
 * [ChapterEntity] cascades here. `index` is stored as `chunk_index` (reserved
 * word). [pcmPath] points at the temp PCM written the moment the chunk's audio
 * arrives; it is cleared/deleted only after the chapter muxes successfully.
 * [inputTokens]/[outputTokens] are what Gemini billed — resume must never make
 * a `DONE` chunk pay twice.
 */
@Entity(
    tableName = "chunks",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapter_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("chapter_id")],
)
data class ChunkEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "chapter_id")
    val chapterId: Long,
    @ColumnInfo(name = "chunk_index")
    val index: Int,
    val text: String,
    @ColumnInfo(name = "pcm_path")
    val pcmPath: String? = null,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0,
    @ColumnInfo(name = "input_tokens")
    val inputTokens: Int = 0,
    @ColumnInfo(name = "output_tokens")
    val outputTokens: Int = 0,
    val status: GenerationStatus = GenerationStatus.PENDING,
    val error: String? = null,
)
