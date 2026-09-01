package com.audionovel.app.data.repository

import com.audionovel.app.data.local.AudioFileLayout
import com.audionovel.app.data.local.dao.BookDao
import com.audionovel.app.data.local.dao.ChapterDao
import com.audionovel.app.data.local.dao.ChunkDao
import com.audionovel.app.di.IoDispatcher
import com.audionovel.app.domain.model.Book
import com.audionovel.app.domain.model.Chapter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Room-backed [LibraryRepository]. No Android-framework imports — the DAOs are
 * interfaces and [AudioFileLayout] is plain `java.io.File`, so this unit-tests on
 * the JVM (`LibraryRepositoryTest`).
 */
class DefaultLibraryRepository @Inject constructor(
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val chunkDao: ChunkDao,
    private val fileLayout: AudioFileLayout,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : LibraryRepository {

    override fun observeBooks(): Flow<List<Book>> =
        bookDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun getBook(id: Long): Book? = withContext(ioDispatcher) {
        bookDao.getById(id)?.toDomain()
    }

    override fun observeChapters(bookId: Long): Flow<List<Chapter>> =
        chapterDao.observeForBook(bookId).map { chapters ->
            chapters.map { chapter ->
                chapter.toDomain(chunkDao.getForChapter(chapter.id).map { it.toDomain() })
            }
        }

    override suspend fun getChapters(bookId: Long): List<Chapter> = withContext(ioDispatcher) {
        chapterDao.getForBook(bookId).map { chapter ->
            chapter.toDomain(chunkDao.getForChapter(chapter.id).map { it.toDomain() })
        }
    }

    override suspend fun createBook(book: Book, chapters: List<Chapter>): Long =
        withContext(ioDispatcher) {
            val stamped = if (book.createdAt == 0L) {
                book.copy(createdAt = System.currentTimeMillis())
            } else {
                book
            }
            val bookId = bookDao.insert(stamped.toEntity())
            chapters.forEach { chapter ->
                val chapterId = chapterDao.insertAll(listOf(chapter.toEntity(bookId))).first()
                chunkDao.insertAll(chapter.chunks.map { it.toEntity(chapterId) })
            }
            bookId
        }

    override suspend fun deleteBook(id: Long): Unit = withContext(ioDispatcher) {
        bookDao.deleteById(id)
        fileLayout.deleteBook(id)
    }

    override suspend fun storageBytes(): Long = withContext(ioDispatcher) {
        fileLayout.totalBytes()
    }
}
