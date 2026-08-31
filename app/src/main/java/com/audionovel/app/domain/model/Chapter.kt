package com.audionovel.app.domain.model

/**
 * One chapter of a book and the ordered [chunks] it was split into.
 *
 * The relationship to [Chunk] is expressed by nesting here; the Room entity in M3
 * adds the `chapterId` foreign key and flattens it. [filePath] (the muxed `.m4a`)
 * and [durationMs] are set during encoding; [id] is `0` until persisted.
 */
data class Chapter(
    val index: Int,
    val title: String,
    val chunks: List<Chunk>,
    val id: Long = 0,
    val filePath: String? = null,
    val durationMs: Long = 0,
    val status: GenerationStatus = GenerationStatus.PENDING,
) {
    val wordCount: Int get() = chunks.sumOf { it.wordCount }
}
