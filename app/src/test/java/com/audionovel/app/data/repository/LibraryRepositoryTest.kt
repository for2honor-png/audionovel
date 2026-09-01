package com.audionovel.app.data.repository

import com.audionovel.app.data.local.AudioFileLayout
import com.audionovel.app.domain.model.Book
import com.audionovel.app.domain.model.Chapter
import com.audionovel.app.domain.model.Chunk
import com.audionovel.app.domain.model.GenerationStatus
import com.audionovel.app.domain.model.SourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var bookDao: FakeBookDao
    private lateinit var chapterDao: FakeChapterDao
    private lateinit var chunkDao: FakeChunkDao
    private lateinit var fileLayout: AudioFileLayout
    private lateinit var repo: DefaultLibraryRepository

    private val book = Book(
        title = "A Book",
        voice = "Algenib",
        stylePrompt = "Read calmly:",
        model = "gemini-3.1-flash-tts-preview",
        sourceType = SourceType.PASTE,
    )
    private val chapters = listOf(
        Chapter(
            index = 0, title = "One",
            chunks = listOf(
                Chunk(index = 0, text = "one two three", wordCount = 3),
                Chunk(index = 1, text = "four five", wordCount = 2),
                Chunk(index = 2, text = "six", wordCount = 1),
            ),
        ),
        Chapter(
            index = 1, title = "Two",
            chunks = listOf(Chunk(index = 0, text = "seven eight", wordCount = 2)),
        ),
    )

    @Before
    fun setUp() {
        bookDao = FakeBookDao()
        chapterDao = FakeChapterDao()
        chunkDao = FakeChunkDao()
        fileLayout = AudioFileLayout(tmp.newFolder("books"))
        repo = DefaultLibraryRepository(bookDao, chapterDao, chunkDao, fileLayout, Dispatchers.Unconfined)
    }

    @Test
    fun `createBook persists the book, chapters and chunks with correct foreign keys`() = runBlocking {
        val id = repo.createBook(book, chapters)

        assertEquals("A Book", bookDao.getById(id)!!.title)
        assertTrue("createdAt stamped", bookDao.getById(id)!!.createdAt > 0)

        val storedChapters = chapterDao.getForBook(id)
        assertEquals(2, storedChapters.size)
        assertEquals(listOf(0, 1), storedChapters.map { it.index })
        storedChapters.forEach { assertEquals(id, it.bookId) }

        val firstChapterChunks = chunkDao.getForChapter(storedChapters[0].id)
        assertEquals(3, firstChapterChunks.size)
        firstChapterChunks.forEach { assertEquals(storedChapters[0].id, it.chapterId) }
        assertEquals(1, chunkDao.getForChapter(storedChapters[1].id).size)
    }

    @Test
    fun `getChapters returns chapters with their chunks in order`() = runBlocking {
        val id = repo.createBook(book, chapters)
        val loaded = repo.getChapters(id)

        assertEquals(listOf("One", "Two"), loaded.map { it.title })
        assertEquals(listOf(0, 1, 2), loaded[0].chunks.map { it.index })
        assertEquals("one two three", loaded[0].chunks[0].text)
    }

    @Test
    fun `deleteBook removes the row and the book's files`() = runBlocking {
        val id = repo.createBook(book, chapters)
        val pcm = fileLayout.chunkPcm(id, 0, 0).apply { writeBytes(ByteArray(10)) }
        val m4a = fileLayout.chapterM4a(id, 0).apply { writeBytes(ByteArray(20)) }
        assertTrue(pcm.exists() && m4a.exists())

        repo.deleteBook(id)

        assertNull(bookDao.getById(id))
        assertFalse("pcm deleted", pcm.exists())
        assertFalse("m4a deleted", m4a.exists())
    }

    @Test
    fun `storageBytes sums every file under the books tree`() = runBlocking {
        val id = repo.createBook(book, chapters)
        fileLayout.chunkPcm(id, 0, 0).writeBytes(ByteArray(1_000))
        fileLayout.chunkPcm(id, 0, 1).writeBytes(ByteArray(2_000))
        fileLayout.chapterM4a(id, 0).writeBytes(ByteArray(500))

        assertEquals(3_500L, repo.storageBytes())
    }

    @Test
    fun `observeBooks emits newest first`() = runBlocking {
        repo.createBook(book.copy(title = "First", createdAt = 100), chapters)
        repo.createBook(book.copy(title = "Second", createdAt = 200), chapters)

        assertEquals(listOf("Second", "First"), repo.observeBooks().first().map { it.title })
    }

    @Test
    fun `a chunk round-trips through create and read with status preserved`() = runBlocking {
        val withStatus = chapters.map { chapter ->
            chapter.copy(chunks = chapter.chunks.map { it.copy(status = GenerationStatus.PENDING) })
        }
        val id = repo.createBook(book, withStatus)
        assertTrue(repo.getChapters(id).flatMap { it.chunks }.all { it.status == GenerationStatus.PENDING })
    }
}
