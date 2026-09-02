package com.audionovel.app.data.repository

import android.util.Log
import com.audionovel.app.audio.ChapterEncoder
import com.audionovel.app.audio.PcmFormat
import com.audionovel.app.data.local.AudioFileLayout
import com.audionovel.app.data.local.dao.BookDao
import com.audionovel.app.data.local.dao.ChapterDao
import com.audionovel.app.data.local.dao.ChunkDao
import com.audionovel.app.data.local.entity.BookEntity
import com.audionovel.app.data.local.entity.ChapterEntity
import com.audionovel.app.data.remote.GeminiTtsClient
import com.audionovel.app.data.remote.TtsException
import com.audionovel.app.data.remote.TtsRequest
import com.audionovel.app.di.IoDispatcher
import com.audionovel.app.domain.cost.CostCalculator
import com.audionovel.app.domain.model.GenerationStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/**
 * The M3 generation engine. Interfaces + `java.io.File` only (the one Android
 * dependency is `android.util.Log`, stubbed to no-ops in JVM tests), so
 * `GenerationRepositoryResumeTest` drives it with fake DAOs, a fake client and a
 * fake encoder — no real API calls, no device.
 *
 * Per book, walking chapters in order:
 * 1. `chunkDao.getPending` → only `status != DONE`. `DONE` chunks are never passed
 *    to [GeminiTtsClient.synthesize], so nothing already paid for is billed again.
 * 2. Each pending chunk: synthesize → write its PCM to a temp file → mark `DONE`
 *    with its token counts. A [TtsException] marks the chunk `FAILED` and moves on.
 * 3. When every chunk of the chapter is `DONE`: encode once (150 ms silence between
 *    chunks) → on success record the `.m4a` + duration and **only then** delete the
 *    temp PCM; on failure leave every `.pcm` on disk so the next pass re-encodes
 *    without re-synthesising.
 */
class DefaultGenerationRepository @Inject constructor(
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val chunkDao: ChunkDao,
    private val client: GeminiTtsClient,
    private val encoder: ChapterEncoder,
    private val fileLayout: AudioFileLayout,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : GenerationRepository {

    override suspend fun generateBook(bookId: Long): GenerationOutcome = withContext(ioDispatcher) {
        val book = bookDao.getById(bookId)
            ?: error("generateBook: no book with id $bookId")

        Log.d(TAG, "book $bookId: generateBook start (voice=${book.voice}, model=${book.model})")
        bookDao.updateStatus(bookId, GenerationStatus.GENERATING)

        var chaptersEncoded = 0
        for (chapter in chapterDao.getForBook(bookId)) {
            synthesiseChapter(book, chapter)
            if (encodeChapterIfReady(bookId, chapter)) chaptersEncoded++
        }

        val chapters = chapterDao.getForBook(bookId)
        bookDao.updateTotalDuration(bookId, chapters.sumOf { it.durationMs })

        val chunks = chapters.flatMap { chunkDao.getForChapter(it.id) }
        val done = chunks.count { it.status == GenerationStatus.DONE }
        val failed = chunks.count { it.status == GenerationStatus.FAILED }
        val actualCost = chunks.sumOf { CostCalculator.cost(it.inputTokens, it.outputTokens) }
        bookDao.updateActualCost(bookId, actualCost)

        val complete = chunks.isNotEmpty() &&
            done == chunks.size &&
            failed == 0 &&
            chapters.isNotEmpty() &&
            chapters.all { it.status == GenerationStatus.DONE }
        bookDao.updateStatus(
            bookId,
            if (complete) GenerationStatus.DONE else GenerationStatus.FAILED,
        )

        Log.d(
            TAG,
            "book $bookId: generateBook done — $done/${chunks.size} chunks done, " +
                "$failed failed, $chaptersEncoded chapter(s) encoded, complete=$complete, " +
                "cost=\$${"%.4f".format(actualCost)}",
        )
        GenerationOutcome(
            bookId = bookId,
            totalChunks = chunks.size,
            doneChunks = done,
            failedChunks = failed,
            chaptersEncodedThisRun = chaptersEncoded,
            actualCostUsd = actualCost,
            complete = complete,
        )
    }

    private suspend fun synthesiseChapter(book: BookEntity, chapter: ChapterEntity) {
        val pending = chunkDao.getPending(chapter.id)
        if (pending.isEmpty()) return

        for (chunk in pending) {
            chunkDao.updateStatus(chunk.id, GenerationStatus.GENERATING)
            Log.d(
                TAG,
                "book ${book.id} ch ${chapter.index} chunk ${chunk.index}: " +
                    "synthesising (${chunk.text.length} chars)",
            )
            val startMs = System.currentTimeMillis()
            try {
                val audio = client.synthesize(
                    TtsRequest(
                        text = chunk.text,
                        voice = book.voice,
                        stylePrompt = book.stylePrompt,
                        model = book.model,
                    ),
                )
                val pcm = fileLayout.chunkPcm(book.id, chapter.index, chunk.index)
                pcm.writeBytes(audio.pcm)
                chunkDao.setResult(
                    id = chunk.id,
                    pcmPath = pcm.absolutePath,
                    durationMs = PcmFormat.durationMs(audio.pcm.size.toLong()),
                    inputTokens = audio.inputTokens,
                    outputTokens = audio.outputTokens,
                    status = GenerationStatus.DONE,
                    error = null,
                )
                Log.d(
                    TAG,
                    "book ${book.id} ch ${chapter.index} chunk ${chunk.index}: DONE in " +
                        "${System.currentTimeMillis() - startMs}ms — ${audio.pcm.size} B, " +
                        "tokens in=${audio.inputTokens} out=${audio.outputTokens}",
                )
            } catch (e: TtsException) {
                // A genuinely failed chunk — record it and keep going; the next
                // pass picks it up (getPending still returns it).
                chunkDao.setResult(
                    id = chunk.id,
                    pcmPath = null,
                    durationMs = 0,
                    inputTokens = 0,
                    outputTokens = 0,
                    status = GenerationStatus.FAILED,
                    error = e.message,
                )
                Log.w(
                    TAG,
                    "book ${book.id} ch ${chapter.index} chunk ${chunk.index}: FAILED in " +
                        "${System.currentTimeMillis() - startMs}ms — ${e.message}",
                )
            }
        }
    }

    /** @return true iff this call encoded the chapter to an `.m4a`. */
    private suspend fun encodeChapterIfReady(bookId: Long, chapter: ChapterEntity): Boolean {
        if (chapter.status == GenerationStatus.DONE && chapter.filePath != null) return false

        val chunks = chunkDao.getForChapter(chapter.id)
        if (chunks.isEmpty()) {
            // A data anomaly — a chapter that chunked to nothing (e.g. a stray
            // heading line). There is no audio to make, so treat it as done rather
            // than let it strand the book at not-`DONE` forever. It has no
            // `filePath`, so the player skips it.
            if (chapter.status != GenerationStatus.DONE) {
                Log.w(TAG, "book $bookId ch ${chapter.index}: no chunks — marking DONE (no audio)")
                chapterDao.updateStatus(chapter.id, GenerationStatus.DONE)
            }
            return false
        }
        if (chunks.any { it.status != GenerationStatus.DONE }) return false

        val parts = chunks.sortedBy { it.index }.map { File(it.pcmPath!!) }
        val output = fileLayout.chapterM4a(bookId, chapter.index)
        return try {
            val result = encoder.encode(parts, output)
            chapterDao.setFileAndDuration(
                id = chapter.id,
                filePath = output.absolutePath,
                durationMs = result.durationMs,
                status = GenerationStatus.DONE,
            )
            // Muxer closed cleanly — now, and only now, drop the temp PCM.
            parts.forEach { it.delete() }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Encode failed: chapter stays not-DONE and every .pcm is left on disk
            // so the next generateBook re-encodes without re-billing a single chunk.
            Log.w(TAG, "book $bookId ch ${chapter.index}: encode failed — ${e.message}")
            false
        }
    }

    private companion object {
        const val TAG = "GenerationRepository"
    }
}
