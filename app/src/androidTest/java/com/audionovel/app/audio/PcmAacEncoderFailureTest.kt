package com.audionovel.app.audio

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/**
 * INSTRUMENTED — needs a device/emulator. Run with `./gradlew connectedDebugAndroidTest`.
 *
 * The delete-after-close contract seen from the encoder's side: a failed encode
 * throws, leaves no `.m4a` behind, and never touches the input PCM — so the
 * generation repository still has every chunk to retry from.
 */
@RunWith(AndroidJUnit4::class)
class PcmAacEncoderFailureTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val encoder = PcmAacEncoder(Dispatchers.IO)

    @Test
    fun a_missing_input_part_fails_fast_and_writes_no_output() = runBlocking {
        val dir = tmp.newFolder("pcm")
        val good = PcmTestTones.write(dir, "a.pcm", ms = 200)
        val missing = File(dir, "gone.pcm")
        val out = File(tmp.newFolder("out"), "chapter_00.m4a")

        val error = runCatching { encoder.encode(listOf(good, missing), out) }.exceptionOrNull()

        assertNotNull("encoder must reject a missing PCM part", error)
        assertTrue("input PCM untouched", good.exists())
        assertFalse("no .m4a on failure", out.exists())
    }

    @Test
    fun a_muxer_open_failure_throws_and_preserves_the_input_pcm() = runBlocking {
        val dir = tmp.newFolder("pcm")
        val a = PcmTestTones.write(dir, "a.pcm", ms = 200)
        val b = PcmTestTones.write(dir, "b.pcm", ms = 200)

        // Parent path is a regular file, so MediaMuxer cannot create its output.
        val notADir = tmp.newFile("not-a-dir")
        val out = File(notADir, "chapter_00.m4a")

        val error = runCatching { encoder.encode(listOf(a, b), out) }.exceptionOrNull()

        assertNotNull("encoder must throw when the muxer can't open its output", error)
        assertTrue("input PCM must survive a muxer failure", a.exists() && b.exists())
        assertFalse(out.exists())
    }
}
