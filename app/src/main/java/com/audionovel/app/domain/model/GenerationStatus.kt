package com.audionovel.app.domain.model

/**
 * Lifecycle state shared by books, chapters, and chunks.
 *
 * A book is [DONE] only when every chapter is [DONE]; a chapter is [DONE] only when
 * every chunk is [DONE] and the `.m4a` has been muxed. [FAILED] is never terminal on
 * its own — generation is resumable, so a failed chunk is retried on the next run.
 */
enum class GenerationStatus {
    PENDING,
    GENERATING,
    DONE,
    FAILED,
}
