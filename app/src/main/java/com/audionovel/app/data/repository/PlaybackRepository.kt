package com.audionovel.app.data.repository

import kotlinx.coroutines.flow.Flow
import java.io.File

/**
 * The data side of playback — resume position read/write and the ordered list of
 * a book's encoded chapter files. The M4 player (ExoPlayer / MediaSessionService)
 * builds on this; there is no player wiring here.
 */
interface PlaybackRepository {

    fun observeProgress(bookId: Long): Flow<PlaybackProgress?>

    suspend fun getProgress(bookId: Long): PlaybackProgress?

    suspend fun saveProgress(bookId: Long, chapterId: Long, positionMs: Long)

    /** DONE chapters' `.m4a` files for [bookId], in `chapter_index` order. */
    suspend fun chapterFiles(bookId: Long): List<File>
}
