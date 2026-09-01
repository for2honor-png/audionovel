package com.audionovel.app.audio

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * INSTRUMENTED — needs a device. Exercises the real [PlayerFactory] player against
 * our own encoded `.m4a` files, fully offline: it seeks into the second chapter and
 * confirms playback advances. Timing is asserted **relative** (position increased,
 * still inside the clip) — never against an absolute clip length, because this
 * device's AAC framing is not exact (see M3).
 *
 * `handleAudioFocus = false`: a headless test can't win focus, which would suppress
 * playback. The READY wait is long — this project's test device stalls the app
 * process for ~2 min on a cold start.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class PlayerResumeSeekTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val dir by lazy { File(context.filesDir, "test_resume_seek").apply { mkdirs() } }

    private lateinit var player: ExoPlayer

    @Before
    fun setUp() {
        val encoder = PcmAacEncoder(Dispatchers.IO)
        val chapterA = File(dir, "chapter_00.m4a")
        val chapterB = File(dir, "chapter_01.m4a")
        runBlocking {
            encoder.encode(listOf(tonePcm("a.pcm", 220.0)), chapterA)
            encoder.encode(listOf(tonePcm("b.pcm", 330.0)), chapterB)
        }

        instrumentation.runOnMainSync {
            // No audio focus — a headless test can't win it, and that would suppress playback.
            player = PlayerFactory.build(context, handleAudioFocus = false)
            player.setMediaItems(
                listOf(
                    MediaItem.fromUri(Uri.fromFile(chapterA)),
                    MediaItem.fromUri(Uri.fromFile(chapterB)),
                ),
                /* startIndex = */ 1,
                /* startPositionMs = */ 1_500,
            )
            player.prepare()
        }
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { player.release() }
        dir.deleteRecursively()
    }

    @Test
    fun seeks_into_the_second_chapter_and_plays_offline() {
        awaitState(Player.STATE_READY)

        assertEquals(1, onMain { player.currentMediaItemIndex })
        val resumed = onMain { player.currentPosition }
        assertTrue("resumed near 1500 ms, was $resumed", abs(resumed - 1_500) < 400)

        onMain { player.play() }
        SystemClock.sleep(1_200)
        onMain { player.pause() }

        val advanced = onMain { player.currentPosition }
        assertTrue("position advanced past the seek point, was $advanced", advanced > 1_500)
        assertTrue("still inside chapter 2, was $advanced", advanced < onMain { player.duration })
        assertEquals(1, onMain { player.currentMediaItemIndex })
    }

    private fun tonePcm(name: String, freqHz: Double): File =
        PcmTestTones.write(dir, name, ms = 4_000, freqHz = freqHz)

    private fun <T> onMain(block: () -> T): T {
        val holder = arrayOfNulls<Any>(1)
        instrumentation.runOnMainSync { holder[0] = block() }
        @Suppress("UNCHECKED_CAST")
        return holder[0] as T
    }

    private fun awaitState(target: Int, timeoutMs: Long = 180_000) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            val (state, error) = onMain { player.playbackState to player.playerError }
            if (error != null) fail("player error before state $target: $error")
            if (state == target) return
            SystemClock.sleep(100)
        }
        fail("player did not reach playback state $target within $timeoutMs ms")
    }
}
