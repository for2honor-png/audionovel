package com.audionovel.app.audio

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.audionovel.app.data.repository.LibraryRepository
import com.audionovel.app.data.repository.PlaybackProgress
import com.audionovel.app.data.repository.PlaybackRepository
import com.audionovel.app.debug.PlayerTestEntryPoint
import com.audionovel.app.debug.SampleBookFactory
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * INSTRUMENTED — needs a device. End-to-end for AT4 (resume exact after a "reopen")
 * and the AT6 surface (metadata + the commands the lock-screen notification is built
 * from). Drives the real [PlayerService] through a `MediaController`.
 *
 * Reaches the real app's Hilt graph — the same `SingletonComponent` [PlayerService]
 * injects from — via [PlayerTestEntryPoint], so no `HiltTestApplication` / custom
 * runner is needed. Fully offline: the book is the [SampleBookFactory] tone book.
 *
 * All timing is asserted **relative** (position advanced / resumed near the saved
 * spot), never against an absolute clip length (see M3's AAC note).
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class PlayerServiceResumeTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext

    private lateinit var sampleBookFactory: SampleBookFactory
    private lateinit var libraryRepository: LibraryRepository
    private lateinit var playbackRepository: PlaybackRepository

    private var bookId: Long = 0L
    private var chapterIds: List<Long> = emptyList()
    private var chapter2DurationMs: Long = 0L

    @Before
    fun setUp() {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            PlayerTestEntryPoint::class.java,
        )
        sampleBookFactory = entryPoint.sampleBookFactory()
        libraryRepository = entryPoint.libraryRepository()
        playbackRepository = entryPoint.playbackRepository()

        runBlocking {
            bookId = sampleBookFactory.create(chapterCount = 2, chapterSeconds = 3)
            val chapters = libraryRepository.getChapters(bookId)
            chapterIds = chapters.map { it.id }
            chapter2DurationMs = chapters[1].durationMs
        }
    }

    @After
    fun tearDown() {
        if (bookId != 0L) runBlocking { libraryRepository.deleteBook(bookId) }
    }

    @Test
    fun plays_saves_position_and_resumes_after_a_fresh_controller() {
        var controller = connect()
        try {
            playBook(controller)
            awaitTrue("playlist loaded") { onMain(controller) { it.mediaItemCount } == 2 }
            awaitTrue("player ready") { onMain(controller) { it.playbackState } == Player.STATE_READY }

            // --- AT6 surface: metadata + the controls the notification is built from
            onMain(controller) {
                assertEquals("Sample chapter 1", it.mediaMetadata.title?.toString())
                assertTrue(
                    "artist is the book title",
                    it.mediaMetadata.artist?.toString().orEmpty().startsWith("Sample Book"),
                )
                assertTrue(it.isCommandAvailable(Player.COMMAND_PLAY_PAUSE))
                assertTrue(it.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
                assertTrue(it.isCommandAvailable(Player.COMMAND_SEEK_FORWARD))
            }

            // --- AT4: the 5 s save loop writes progress on its own
            onMain(controller) { it.play() }
            awaitTrue("periodic save fired", timeoutMs = 12_000) { progress() != null }

            // --- AT4: precise position after a seek into chapter 2 + explicit flush
            onMain(controller) {
                it.seekTo(1, 1_500)
                it.play()
            }
            SystemClock.sleep(1_200)
            onMain(controller) { it.pause() }
            saveNow(controller)

            awaitTrue("progress moved into chapter 2") { progress()?.chapterId == chapterIds[1] }
            val saved = progress()!!
            assertTrue("saved >= 1400 ms, was ${saved.positionMs}", saved.positionMs >= 1_400)
            assertTrue(
                "saved within chapter 2 ($chapter2DurationMs ms), was ${saved.positionMs}",
                saved.positionMs < chapter2DurationMs + 1_000,
            )

            release(controller)

            // --- AT4: a brand-new controller (== app reopened) resumes at the saved spot
            controller = connect()
            playBook(controller)
            awaitTrue("reloaded") { onMain(controller) { it.mediaItemCount } == 2 }
            awaitTrue("ready again") { onMain(controller) { it.playbackState } == Player.STATE_READY }
            awaitTrue("resumed into chapter 2 near the saved position") {
                onMain(controller) {
                    it.currentMediaItemIndex == 1 && abs(it.currentPosition - saved.positionMs) < 2_000
                }
            }
        } finally {
            release(controller)
        }
    }

    // --- helpers ---------------------------------------------------------------

    private fun progress(): PlaybackProgress? = runBlocking { playbackRepository.getProgress(bookId) }

    private fun connect(): MediaController {
        val token = SessionToken(context, ComponentName(context, PlayerService::class.java))
        var future: ListenableFuture<MediaController>? = null
        instrumentation.runOnMainSync { future = MediaController.Builder(context, token).buildAsync() }
        return future!!.get(10, TimeUnit.SECONDS)
    }

    private fun release(controller: MediaController) =
        instrumentation.runOnMainSync { controller.release() }

    private fun playBook(controller: MediaController) = instrumentation.runOnMainSync {
        controller.sendCustomCommand(
            SessionCommand(PlaybackCommands.PLAY_BOOK, Bundle.EMPTY),
            Bundle().apply { putLong(PlaybackCommands.ARG_BOOK_ID, bookId) },
        )
    }

    private fun saveNow(controller: MediaController) = instrumentation.runOnMainSync {
        controller.sendCustomCommand(
            SessionCommand(PlaybackCommands.SAVE_NOW, Bundle.EMPTY),
            Bundle.EMPTY,
        )
    }

    private fun <T> onMain(controller: MediaController, block: (MediaController) -> T): T {
        val holder = arrayOfNulls<Any>(1)
        instrumentation.runOnMainSync { holder[0] = block(controller) }
        @Suppress("UNCHECKED_CAST")
        return holder[0] as T
    }

    private fun awaitTrue(what: String, timeoutMs: Long = 10_000, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            SystemClock.sleep(50)
        }
        fail("timed out waiting for: $what")
    }
}
