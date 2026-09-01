package com.audionovel.app.data.repository

/**
 * What one [GenerationRepository.generateBook] pass achieved. [complete] is set by
 * the repository from database state — every chunk `DONE`, no failures, every
 * chapter muxed. When it is false the caller (the M5 worker) reschedules and the
 * next pass resumes exactly where this one stopped.
 */
data class GenerationOutcome(
    val bookId: Long,
    val totalChunks: Int,
    val doneChunks: Int,
    val failedChunks: Int,
    val chaptersEncodedThisRun: Int,
    val actualCostUsd: Double,
    val complete: Boolean,
)
