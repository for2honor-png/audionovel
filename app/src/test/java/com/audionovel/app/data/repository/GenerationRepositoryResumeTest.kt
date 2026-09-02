package com.audionovel.app.data.repository

import com.audionovel.app.data.local.AudioFileLayout
import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.data.local.entity.ChunkEntity
import com.audionovel.app.domain.cost.CostCalculator
import com.audionovel.app.domain.model.GenerationStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * AT3 — resume without re-billing, at the repository level. Fake DAOs, a fake
 * Gemini client, and a fake encoder; no real API call anywhere.
 *
 * Fixture: one book, one chapter, four chunks — two `DONE` (already billed, PCM on
 * disk), one `PENDING`, one `FAILED`.
 */
class GenerationRepositoryResumeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val bookId = 1L
    private val chapterId = 10L
    private val gapBytes = 7_200L // 150 ms

    private lateinit var bookDao: FakeBookDao
    private lateinit var chapterDao: FakeChapterDao
    private lateinit var chunkDao: FakeChunkDao
    private lateinit var client: FakeGeminiTtsClient
    private lateinit var encoder: FakeChapterEncoder
    private lateinit var fileLayout: AudioFileLayout
    private lateinit var repo: DefaultGenerationRepository

    private lateinit var donePcm0: File
    private lateinit var donePcm1: File

    @Before
    fun setUp() {
        bookDao = FakeBookDao()
        chapterDao = FakeChapterDao()
        chunkDao = FakeChunkDao()
        client = FakeGeminiTtsClient()
        encoder = FakeChapterEncoder()
        fileLayout = AudioFileLayout(tmp.newFolder("books"))
        repo = DefaultGenerationRepository(
            bookDao = bookDao,
            chapterDao = chapterDao,
            chunkDao = chunkDao,
            client = client,
            encoder = encoder,
            fileLayout = fileLayout,
            ioDispatcher = Dispatchers.Unconfined,
        )

        bookDao.seed(
            BookEntity(
                id = bookId,
                title = "Test",
                voice = "Algenib",
                stylePrompt = "Read calmly:",
                model = "gemini-3.1-flash-tts-preview",
                sourceType = "PASTE",
                createdAt = 1L,
            ),
        )
        chapterDao.seed(ChapterEntity(id = chapterId, bookId = bookId, index = 0, title = "One"))

        donePcm0 = fileLayout.chunkPcm(bookId, 0, 0).apply { writeBytes(ByteArray(4_800) { 2 }) }
        donePcm1 = fileLayout.chunkPcm(bookId, 0, 1).apply { writeBytes(ByteArray(4_800) { 2 }) }
        chunkDao.seed(
            ChunkEntity(
                id = 100, chapterId = chapterId, index = 0, text = "chunk-0",
                pcmPath = donePcm0.absolutePath, durationMs = 100,
                inputTokens = 3, outputTokens = 7, status = GenerationStatus.DONE,
            ),
            ChunkEntity(
                id = 101, chapterId = chapterId, index = 1, text = "chunk-1",
                pcmPath = donePcm1.absolutePath, durationMs = 100,
                inputTokens = 3, outputTokens = 7, status = GenerationStatus.DONE,
            ),
            ChunkEntity(
                id = 102, chapterId = chapterId, index = 2, text = "chunk-2",
                status = GenerationStatus.PENDING,
            ),
            ChunkEntity(
                id = 103, chapterId = chapterId, index = 3, text = "chunk-3",
                status = GenerationStatus.FAILED, error = "429",
            ),
        )
    }

    @Test
    fun `only non-DONE chunks are regenerated and nothing already billed pays twice`() = runBlocking {
        val outcome = repo.generateBook(bookId)

        // The client saw ONLY the pending + failed chunks, in order.
        assertEquals(listOf("chunk-2", "chunk-3"), client.synthesizedTexts)

        val chunks = chunkDao.getForChapter(chapterId)
        // The two pre-existing DONE chunks kept their billed token counts untouched.
        val done0 = chunks.first { it.id == 100L }
        assertEquals(3, done0.inputTokens)
        assertEquals(7, done0.outputTokens)
        assertEquals("chunk-2/3 got the client's token counts",
            10, chunks.first { it.id == 102L }.inputTokens)
        assertTrue(chunks.all { it.status == GenerationStatus.DONE })

        // The chapter was encoded exactly once, over all four parts in order.
        assertEquals(1, encoder.calls.size)
        assertEquals(
            listOf(0, 1, 2, 3),
            encoder.calls.single().map { it.name.substringAfter("chunk").substringBefore(".").toInt() },
        )

        // Chapter row: file recorded, PCM-exact duration (4×4800 + 3×7200 = 40800 bytes → 850 ms).
        val chapter = chapterDao.getForBook(bookId).single()
        assertEquals(GenerationStatus.DONE, chapter.status)
        assertNotNull(chapter.filePath)
        assertEquals(850L, chapter.durationMs)
        assertEquals(850L, bookDao.getById(bookId)!!.totalDurationMs)

        // Temp PCM removed only AFTER the successful mux.
        chunks.forEach { assertFalse("pcm should be gone: ${it.pcmPath}", File(it.pcmPath!!).exists()) }

        // Actual cost = every chunk's stored tokens, summed once — no double billing.
        val expectedCost = 2 * CostCalculator.cost(3, 7) + 2 * CostCalculator.cost(10, 100)
        assertEquals(expectedCost, bookDao.getById(bookId)!!.actualCostUsd, 1e-12)
        assertEquals(expectedCost, outcome.actualCostUsd, 1e-12)

        assertTrue(outcome.complete)
        assertEquals(4, outcome.doneChunks)
        assertEquals(0, outcome.failedChunks)
        assertEquals(1, outcome.chaptersEncodedThisRun)
    }

    @Test
    fun `a chapter with zero chunks does not strand the book`() = runBlocking {
        // A chapterisation anomaly: an extra chapter that chunked to nothing.
        chapterDao.seed(
            ChapterEntity(id = 20L, bookId = bookId, index = 1, title = "الفصل (stray heading)"),
        )

        val outcome = repo.generateBook(bookId)

        val chapters = chapterDao.getForBook(bookId)
        assertEquals(2, chapters.size)

        val empty = chapters.first { it.id == 20L }
        assertEquals("empty chapter is marked done", GenerationStatus.DONE, empty.status)
        assertNull("an empty chapter has no audio file", empty.filePath)
        assertEquals(0L, empty.durationMs)

        // The real chapter still generated + encoded.
        val real = chapters.first { it.id == chapterId }
        assertEquals(GenerationStatus.DONE, real.status)
        assertNotNull(real.filePath)

        // The book is not stranded at FAILED.
        assertTrue("book completes despite the empty chapter", outcome.complete)
        assertEquals(GenerationStatus.DONE, bookDao.getById(bookId)!!.status)
        assertEquals(1, outcome.chaptersEncodedThisRun) // only the real one
    }

    @Test
    fun `a muxer failure keeps every PCM file so the next run resumes without new API calls`() =
        runBlocking {
            encoder.fail = true
            val first = repo.generateBook(bookId)

            // The two pending chunks were synthesized and their PCM written.
            assertEquals(listOf("chunk-2", "chunk-3"), client.synthesizedTexts)
            val afterFailure = chunkDao.getForChapter(chapterId)
            assertTrue("chunk rows are DONE and paid for", afterFailure.all { it.status == GenerationStatus.DONE })
            afterFailure.forEach {
                assertNotNull(it.pcmPath)
                assertTrue("PCM must survive a muxer failure: ${it.pcmPath}", File(it.pcmPath!!).exists())
            }

            // Chapter did NOT complete.
            val chapterAfterFailure = chapterDao.getForBook(bookId).single()
            assertFalse(chapterAfterFailure.status == GenerationStatus.DONE)
            assertNull(chapterAfterFailure.filePath)
            assertFalse(first.complete)
            assertEquals(0, first.chaptersEncodedThisRun)

            // Muxer recovers; the second pass must not call the client at all.
            client.synthesizedTexts.clear()
            encoder.fail = false
            val second = repo.generateBook(bookId)

            assertEquals(emptyList<String>(), client.synthesizedTexts)
            assertEquals("encoder retried on the second pass", 2, encoder.calls.size)

            val chapterDone = chapterDao.getForBook(bookId).single()
            assertEquals(GenerationStatus.DONE, chapterDone.status)
            assertNotNull(chapterDone.filePath)
            assertEquals(850L, chapterDone.durationMs)
            assertTrue(second.complete)
            assertEquals(1, second.chaptersEncodedThisRun)

            // Now that the mux closed cleanly, the temp PCM is gone.
            chunkDao.getForChapter(chapterId).forEach {
                assertFalse(File(it.pcmPath!!).exists())
            }
        }
}
