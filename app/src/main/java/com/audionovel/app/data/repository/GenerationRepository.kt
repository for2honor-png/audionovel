package com.audionovel.app.data.repository

/**
 * Drives a book from persisted chunks to encoded chapter `.m4a` files.
 *
 * Resumable and never wasteful: only chunks whose status is not `DONE` are sent to
 * Gemini, a failed chunk never blocks its siblings, and a chapter's temp PCM is
 * deleted only after its muxer closes. Safe to call again after a crash, a kill,
 * or a partial failure. No WorkManager here — the M5 worker just calls this.
 */
interface GenerationRepository {

    suspend fun generateBook(bookId: Long): GenerationOutcome
}
