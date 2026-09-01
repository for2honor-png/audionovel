package com.audionovel.app.audio

/**
 * Outcome of encoding one chapter.
 *
 * [durationMs] is derived from the PCM byte count fed to the encoder
 * (`sum(parts) + (parts − 1) × silence`), so it is exact and deterministic —
 * chapter and book duration roll-ups never depend on reading the muxed file back.
 * [sizeBytes] is the size of the written `.m4a`.
 */
data class EncodeResult(
    val durationMs: Long,
    val sizeBytes: Long,
)
