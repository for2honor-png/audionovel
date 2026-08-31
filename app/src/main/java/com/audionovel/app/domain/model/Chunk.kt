package com.audionovel.app.domain.model

/**
 * The unit of TTS generation: a span of text that is never split mid-sentence and
 * never splits a line of dialogue, sized for roughly 3–4 minutes of audio.
 *
 * The text pipeline (M1) fills [index], [text], and [wordCount]. Everything after
 * that is populated during generation/encoding (M2–M3); [id] is `0` until the row
 * is persisted.
 */
data class Chunk(
    val index: Int,
    val text: String,
    val wordCount: Int,
    val id: Long = 0,
    val pcmPath: String? = null,
    val durationMs: Long = 0,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val status: GenerationStatus = GenerationStatus.PENDING,
    val error: String? = null,
)
