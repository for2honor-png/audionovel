package com.audionovel.app.data.repository

import com.audionovel.app.data.local.dao.ChapterDao
import com.audionovel.app.data.local.dao.ProgressDao
import com.audionovel.app.data.local.entity.ProgressEntity
import com.audionovel.app.di.IoDispatcher
import com.audionovel.app.domain.model.GenerationStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Room-backed [PlaybackRepository]. */
class DefaultPlaybackRepository @Inject constructor(
    private val progressDao: ProgressDao,
    private val chapterDao: ChapterDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PlaybackRepository {

    override fun observeProgress(bookId: Long): Flow<PlaybackProgress?> =
        progressDao.observeForBook(bookId).map { it?.toDomain() }

    override suspend fun getProgress(bookId: Long): PlaybackProgress? = withContext(ioDispatcher) {
        progressDao.getForBook(bookId)?.toDomain()
    }

    override suspend fun saveProgress(bookId: Long, chapterId: Long, positionMs: Long): Unit =
        withContext(ioDispatcher) {
            progressDao.upsert(
                ProgressEntity(
                    bookId = bookId,
                    chapterId = chapterId,
                    positionMs = positionMs,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }

    override suspend fun chapterFiles(bookId: Long): List<File> = withContext(ioDispatcher) {
        chapterDao.getForBook(bookId)
            .filter { it.status == GenerationStatus.DONE && it.filePath != null }
            .map { File(it.filePath!!) }
    }
}
