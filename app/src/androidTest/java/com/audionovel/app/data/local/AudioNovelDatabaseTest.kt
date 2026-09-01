package com.audionovel.app.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.data.local.entity.ChunkEntity
import com.audionovel.app.data.local.entity.ProgressEntity
import com.audionovel.app.domain.model.GenerationStatus
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * INSTRUMENTED — needs a device/emulator. Run with:
 * `./gradlew connectedDebugAndroidTest`.
 *
 * Covers the resume query, the enum type converter, and the `ForeignKey.CASCADE`
 * delete that lets `LibraryRepository.deleteBook` drop a book's rows in one call.
 */
@RunWith(AndroidJUnit4::class)
class AudioNovelDatabaseTest {

    private lateinit var db: AudioNovelDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AudioNovelDatabase::class.java,
        ).build()
    }

    @After
    fun tearDown() = db.close()

    private fun book(status: GenerationStatus = GenerationStatus.PENDING) = BookEntity(
        title = "T", voice = "Algenib", stylePrompt = "Read calmly:",
        model = "gemini-3.1-flash-tts-preview", sourceType = "PASTE",
        createdAt = 1L, status = status,
    )

    private fun chapter(bookId: Long) =
        ChapterEntity(bookId = bookId, index = 0, title = "One")

    private fun chunk(chapterId: Long, index: Int, status: GenerationStatus) =
        ChunkEntity(chapterId = chapterId, index = index, text = "chunk-$index", status = status)

    @Test
    fun getPending_returns_only_non_DONE_in_index_order() = runTest {
        val bookId = db.bookDao().insert(book())
        val chapterId = db.chapterDao().insertAll(listOf(chapter(bookId))).first()
        db.chunkDao().insertAll(
            listOf(
                chunk(chapterId, 0, GenerationStatus.DONE),
                chunk(chapterId, 1, GenerationStatus.PENDING),
                chunk(chapterId, 2, GenerationStatus.FAILED),
                chunk(chapterId, 3, GenerationStatus.GENERATING),
                chunk(chapterId, 4, GenerationStatus.DONE),
            ),
        )

        assertEquals(listOf(1, 2, 3), db.chunkDao().getPending(chapterId).map { it.index })
        assertEquals(5, db.chunkDao().countAll(chapterId))
        assertEquals(2, db.chunkDao().countDone(chapterId))
    }

    @Test
    fun deleting_a_book_cascades_to_chapters_chunks_and_progress() = runTest {
        val bookId = db.bookDao().insert(book())
        val chapterId = db.chapterDao().insertAll(listOf(chapter(bookId))).first()
        db.chunkDao().insertAll(listOf(chunk(chapterId, 0, GenerationStatus.PENDING)))
        db.progressDao().upsert(ProgressEntity(bookId, chapterId, positionMs = 1_234, updatedAt = 1L))

        db.bookDao().deleteById(bookId)

        assertTrue(db.chapterDao().getForBook(bookId).isEmpty())
        assertEquals(0, db.chunkDao().countAll(chapterId))
        assertNull(db.progressDao().getForBook(bookId))
    }

    @Test
    fun status_enum_persists_through_the_type_converter() = runTest {
        val bookId = db.bookDao().insert(book(status = GenerationStatus.GENERATING))
        assertEquals(GenerationStatus.GENERATING, db.bookDao().getById(bookId)!!.status)

        db.bookDao().updateStatus(bookId, GenerationStatus.DONE)
        assertEquals(GenerationStatus.DONE, db.bookDao().getById(bookId)!!.status)
    }

    @Test
    fun setResult_and_setFileAndDuration_write_the_generation_output() = runTest {
        val bookId = db.bookDao().insert(book())
        val chapterId = db.chapterDao().insertAll(listOf(chapter(bookId))).first()
        val chunkId = run {
            db.chunkDao().insertAll(listOf(chunk(chapterId, 0, GenerationStatus.PENDING)))
            db.chunkDao().getForChapter(chapterId).first().id
        }

        db.chunkDao().setResult(
            id = chunkId, pcmPath = "/data/x.pcm", durationMs = 200,
            inputTokens = 11, outputTokens = 22, status = GenerationStatus.DONE, error = null,
        )
        db.chapterDao().setFileAndDuration(chapterId, "/data/ch.m4a", 200, GenerationStatus.DONE)

        val storedChunk = db.chunkDao().getForChapter(chapterId).first()
        assertEquals("/data/x.pcm", storedChunk.pcmPath)
        assertEquals(22, storedChunk.outputTokens)
        assertEquals(GenerationStatus.DONE, storedChunk.status)
        assertEquals("/data/ch.m4a", db.chapterDao().getForBook(bookId).first().filePath)
    }
}
