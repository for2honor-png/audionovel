package com.audionovel.app.debug

import com.audionovel.app.audio.ChapterEncoder
import com.audionovel.app.audio.PcmFormat
import com.audionovel.app.data.local.AudioFileLayout
import com.audionovel.app.data.local.dao.BookDao
import com.audionovel.app.data.local.dao.ChapterDao
import com.audionovel.app.data.repository.LibraryRepository
import com.audionovel.app.di.IoDispatcher
import com.audionovel.app.domain.model.Book
import com.audionovel.app.domain.model.Chapter
import com.audionovel.app.domain.model.Chunk
import com.audionovel.app.domain.model.GenerationStatus
import com.audionovel.app.domain.model.SourceType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.sin

/**
 * **Debug / test scaffolding — removed in M5.**
 *
 * Builds a fully-playable book with zero network: a few chapters of a distinct sine
 * tone, encoded to real `.m4a` through the M3 [ChapterEncoder] and written under
 * `filesDir/books/<id>/`, with `books` / `chapters` / `chunks` rows marked `DONE`.
 * Lets M4's player + resume flow (and the offline instrumented tests) run before the
 * M5 import/generation UI exists.
 */
@Singleton
class SampleBookFactory @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val bookDao: BookDao,
    private val chapterDao: ChapterDao,
    private val encoder: ChapterEncoder,
    private val fileLayout: AudioFileLayout,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    /** @return the new book id. */
    suspend fun create(chapterCount: Int = 3, chapterSeconds: Int = 4): Long =
        withContext(ioDispatcher) {
            val stamp = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            val book = Book(
                title = "Sample Book $stamp",
                voice = "Sample",
                stylePrompt = "(offline tone sample)",
                model = "none",
                sourceType = SourceType.PASTE,
                language = "und",
            )
            val chapters = (0 until chapterCount).map { i ->
                Chapter(
                    index = i,
                    title = "Sample chapter ${i + 1}",
                    chunks = listOf(
                        Chunk(
                            index = 0,
                            text = "(offline tone)",
                            wordCount = 0,
                            status = GenerationStatus.DONE,
                        ),
                    ),
                )
            }
            val bookId = libraryRepository.createBook(book, chapters)

            var totalMs = 0L
            libraryRepository.getChapters(bookId).forEach { chapter ->
                val pcm = File(fileLayout.bookDir(bookId), "sample_${chapter.index}.pcm")
                pcm.writeBytes(tonePcm(chapterSeconds, TONE_FREQS[chapter.index % TONE_FREQS.size]))
                val output = fileLayout.chapterM4a(bookId, chapter.index)
                val result = encoder.encode(listOf(pcm), output)
                pcm.delete()
                chapterDao.setFileAndDuration(
                    id = chapter.id,
                    filePath = output.absolutePath,
                    durationMs = result.durationMs,
                    status = GenerationStatus.DONE,
                )
                totalMs += result.durationMs
            }
            bookDao.updateTotalDuration(bookId, totalMs)
            bookDao.updateStatus(bookId, GenerationStatus.DONE)
            bookId
        }

    private fun tonePcm(seconds: Int, freqHz: Double): ByteArray {
        val sampleCount = PcmFormat.SAMPLE_RATE_HZ * seconds
        val buffer = ByteBuffer.allocate(sampleCount * PcmFormat.BYTES_PER_SAMPLE)
            .order(ByteOrder.LITTLE_ENDIAN)
        val fade = PcmFormat.SAMPLE_RATE_HZ / 50 // 20 ms fade in/out, no clicks
        for (i in 0 until sampleCount) {
            val envelope = when {
                i < fade -> i.toDouble() / fade
                i > sampleCount - fade -> (sampleCount - i).toDouble() / fade
                else -> 1.0
            }
            val amplitude = sin(2.0 * PI * freqHz * i / PcmFormat.SAMPLE_RATE_HZ) * 7_000 * envelope
            buffer.putShort(amplitude.toInt().toShort())
        }
        return buffer.array()
    }

    private companion object {
        /** A3 · C4 · E4 · G4 · A4 — chapters are audibly distinct. */
        val TONE_FREQS = listOf(220.0, 261.63, 329.63, 392.0, 440.0)
    }
}
