package com.audionovel.app.data.repository

/**
 * A book's saved resume point — the `progress` row as a domain value. The M4
 * player reads it on open to seek back exactly and writes it every ~5 s.
 */
data class PlaybackProgress(
    val bookId: Long,
    val chapterId: Long,
    val positionMs: Long,
    val updatedAt: Long,
)
