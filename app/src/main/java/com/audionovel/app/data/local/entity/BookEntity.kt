package com.audionovel.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.audionovel.app.domain.model.GenerationStatus

/**
 * The `books` table (brief §"Data model"). [voice], [stylePrompt] and [model] are
 * frozen here at creation and reused for every chunk so narration never drifts.
 * [sourceType] is the name of a `com.audionovel.app.domain.model.SourceType`.
 */
@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val author: String? = null,
    val language: String = "und",
    val voice: String,
    @ColumnInfo(name = "style_prompt")
    val stylePrompt: String,
    val model: String,
    @ColumnInfo(name = "source_type")
    val sourceType: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    val status: GenerationStatus = GenerationStatus.PENDING,
    @ColumnInfo(name = "total_duration_ms")
    val totalDurationMs: Long = 0,
    @ColumnInfo(name = "estimated_cost_usd")
    val estimatedCostUsd: Double = 0.0,
    @ColumnInfo(name = "actual_cost_usd")
    val actualCostUsd: Double = 0.0,
)
