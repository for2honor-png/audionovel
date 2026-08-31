package com.audionovel.app.domain.model

/**
 * A book in the library. Mirrors the `books` table from the brief.
 *
 * [voice] and [stylePrompt] are captured here at creation and reused for every
 * chunk so narration stays consistent. [language] is a coarse detected hint
 * (`"ar"`, `"en"`, `"und"`) — Gemini itself detects the language at call time and
 * it is never sent explicitly. Cost/duration fields are filled as generation
 * progresses; [id] is `0` until persisted.
 */
data class Book(
    val title: String,
    val voice: String,
    val stylePrompt: String,
    val model: String,
    val sourceType: SourceType,
    val id: Long = 0,
    val author: String? = null,
    val language: String = "und",
    val createdAt: Long = 0,
    val status: GenerationStatus = GenerationStatus.PENDING,
    val totalDurationMs: Long = 0,
    val estimatedCostUsd: Double = 0.0,
    val actualCostUsd: Double = 0.0,
)
