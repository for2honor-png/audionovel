package com.audionovel.app.data.repository

import com.audionovel.app.audio.ChapterEncoder
import com.audionovel.app.audio.EncodeResult
import com.audionovel.app.audio.PcmFormat
import com.audionovel.app.audio.SilenceGenerator
import com.audionovel.app.data.local.dao.BookDao
import com.audionovel.app.data.local.dao.ChapterDao
import com.audionovel.app.data.local.dao.ChunkDao
import com.audionovel.app.data.local.dao.ProgressDao
import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.data.local.entity.ChunkEntity
import com.audionovel.app.data.local.entity.ProgressEntity
import com.audionovel.app.data.remote.GeminiTtsClient
import com.audionovel.app.data.remote.TtsAudio
import com.audionovel.app.data.remote.TtsRequest
import com.audionovel.app.domain.cost.CostCalculator
import com.audionovel.app.domain.model.GenerationStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * In-memory fakes of the Room DAOs plus a fake Gemini client and encoder. The
 * DAOs are `interface`s precisely so these can exist — the repository tests run
 * on the JVM with no device and no network. The real DAOs get an instrumented
 * test of their own (`AudioNovelDatabaseTest`).
 */

class FakeBookDao : BookDao {
    val rows = MutableStateFlow<List<BookEntity>>(emptyList())
    private var nextId = 1L

    fun seed(vararg books: BookEntity) {
        rows.value = rows.value + books
        nextId = (rows.value.maxOfOrNull { it.id } ?: 0L) + 1
    }

    override suspend fun insert(book: BookEntity): Long {
        val id = nextId++
        rows.value = rows.value + book.copy(id = id)
        return id
    }

    override suspend fun update(book: BookEntity) = mutate(book.id) { book }

    override suspend fun getById(id: Long): BookEntity? = rows.value.firstOrNull { it.id == id }

    // Mirrors the real DAO's `ORDER BY created_at DESC`.
    override fun observeAll(): Flow<List<BookEntity>> =
        rows.map { list -> list.sortedByDescending { it.createdAt } }

    override suspend fun deleteById(id: Long) {
        rows.value = rows.value.filterNot { it.id == id }
    }

    override suspend fun updateTotalDuration(id: Long, durationMs: Long) =
        mutate(id) { it.copy(totalDurationMs = durationMs) }

    override suspend fun updateStatus(id: Long, status: GenerationStatus) =
        mutate(id) { it.copy(status = status) }

    override suspend fun updateActualCost(id: Long, usd: Double) =
        mutate(id) { it.copy(actualCostUsd = usd) }

    private inline fun mutate(id: Long, f: (BookEntity) -> BookEntity) {
        rows.value = rows.value.map { if (it.id == id) f(it) else it }
    }
}

class FakeChapterDao : ChapterDao {
    val rows = MutableStateFlow<List<ChapterEntity>>(emptyList())
    private var nextId = 1L

    fun seed(vararg chapters: ChapterEntity) {
        rows.value = rows.value + chapters
        nextId = (rows.value.maxOfOrNull { it.id } ?: 0L) + 1
    }

    override suspend fun insertAll(chapters: List<ChapterEntity>): List<Long> =
        chapters.map { chapter ->
            val id = nextId++
            rows.value = rows.value + chapter.copy(id = id)
            id
        }

    override suspend fun getForBook(bookId: Long): List<ChapterEntity> =
        rows.value.filter { it.bookId == bookId }.sortedBy { it.index }

    override fun observeForBook(bookId: Long): Flow<List<ChapterEntity>> =
        rows.map { list -> list.filter { it.bookId == bookId }.sortedBy { it.index } }

    override suspend fun setFileAndDuration(
        id: Long,
        filePath: String,
        durationMs: Long,
        status: GenerationStatus,
    ) = mutate(id) { it.copy(filePath = filePath, durationMs = durationMs, status = status) }

    override suspend fun updateStatus(id: Long, status: GenerationStatus) =
        mutate(id) { it.copy(status = status) }

    private inline fun mutate(id: Long, f: (ChapterEntity) -> ChapterEntity) {
        rows.value = rows.value.map { if (it.id == id) f(it) else it }
    }
}

class FakeChunkDao : ChunkDao {
    val rows = MutableStateFlow<List<ChunkEntity>>(emptyList())
    private var nextId = 1L

    fun seed(vararg chunks: ChunkEntity) {
        rows.value = rows.value + chunks
        nextId = (rows.value.maxOfOrNull { it.id } ?: 0L) + 1
    }

    override suspend fun insertAll(chunks: List<ChunkEntity>): List<Long> =
        chunks.map { chunk ->
            val id = nextId++
            rows.value = rows.value + chunk.copy(id = id)
            id
        }

    override suspend fun getForChapter(chapterId: Long): List<ChunkEntity> =
        rows.value.filter { it.chapterId == chapterId }.sortedBy { it.index }

    override suspend fun getPending(chapterId: Long): List<ChunkEntity> =
        rows.value
            .filter { it.chapterId == chapterId && it.status != GenerationStatus.DONE }
            .sortedBy { it.index }

    override suspend fun setResult(
        id: Long,
        pcmPath: String?,
        durationMs: Long,
        inputTokens: Int,
        outputTokens: Int,
        status: GenerationStatus,
        error: String?,
    ) = mutate(id) {
        it.copy(
            pcmPath = pcmPath,
            durationMs = durationMs,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            status = status,
            error = error,
        )
    }

    override suspend fun updateStatus(id: Long, status: GenerationStatus) =
        mutate(id) { it.copy(status = status) }

    override suspend fun countAll(chapterId: Long): Int =
        rows.value.count { it.chapterId == chapterId }

    override suspend fun countDone(chapterId: Long): Int =
        rows.value.count { it.chapterId == chapterId && it.status == GenerationStatus.DONE }

    private inline fun mutate(id: Long, f: (ChunkEntity) -> ChunkEntity) {
        rows.value = rows.value.map { if (it.id == id) f(it) else it }
    }
}

class FakeProgressDao : ProgressDao {
    val rows = MutableStateFlow<List<ProgressEntity>>(emptyList())

    override suspend fun upsert(progress: ProgressEntity) {
        rows.value = rows.value.filterNot { it.bookId == progress.bookId } + progress
    }

    override suspend fun getForBook(bookId: Long): ProgressEntity? =
        rows.value.firstOrNull { it.bookId == bookId }

    override fun observeForBook(bookId: Long): Flow<ProgressEntity?> =
        rows.map { list -> list.firstOrNull { it.bookId == bookId } }
}

/** Records every text it was asked to synthesize; returns fixed PCM + token counts. */
class FakeGeminiTtsClient(
    private val pcmBytes: Int = 4_800, // 100 ms at 24 kHz / 16-bit / mono
    private val inputTokens: Int = 10,
    private val outputTokens: Int = 100,
) : GeminiTtsClient {

    val synthesizedTexts = mutableListOf<String>()
    val requests = mutableListOf<TtsRequest>()

    override suspend fun synthesize(request: TtsRequest): TtsAudio {
        synthesizedTexts += request.text
        requests += request
        return TtsAudio(
            pcm = ByteArray(pcmBytes) { 1 },
            mimeType = "audio/l16;rate=24000",
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            costUsd = CostCalculator.cost(inputTokens, outputTokens),
        )
    }

    override suspend fun sampleVoice(voice: String): TtsAudio =
        error("sampleVoice is not used by the generation repository")
}

/** Writes a stand-in `.m4a`; can be told to throw to simulate a muxer failure. */
class FakeChapterEncoder(var failOnce: Boolean = false, var fail: Boolean = false) : ChapterEncoder {

    val calls = mutableListOf<List<File>>()

    override suspend fun encode(pcmParts: List<File>, output: File, gapMs: Long): EncodeResult {
        calls += pcmParts.toList()
        if (fail || failOnce) {
            failOnce = false
            throw IllegalStateException("simulated muxer failure")
        }
        val gap = SilenceGenerator.byteCount(gapMs).toLong()
        val totalBytes = pcmParts.sumOf { it.length() } + gap * (pcmParts.size - 1)
        output.parentFile?.mkdirs()
        output.writeBytes(ByteArray(16))
        return EncodeResult(durationMs = PcmFormat.durationMs(totalBytes), sizeBytes = output.length())
    }
}
