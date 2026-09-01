package com.audionovel.app.audio

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

/**
 * INSTRUMENTED — needs a device/emulator (real MediaCodec + MediaMuxer). Run with:
 * `./gradlew connectedDebugAndroidTest`.
 *
 * AT1 support: known PCM in → one valid `.m4a` out whose length is the sum of the
 * chunk durations plus the 150 ms pads, and where the pad is provably real.
 */
@RunWith(AndroidJUnit4::class)
class PcmAacEncoderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val encoder = PcmAacEncoder(Dispatchers.IO)

    @Test
    fun known_pcm_encodes_to_a_valid_m4a_of_the_expected_duration() = runBlocking {
        val dir = tmp.newFolder("pcm")
        val parts = listOf(
            PcmTestTones.write(dir, "a.pcm", ms = 400, freqHz = 220.0),
            PcmTestTones.write(dir, "b.pcm", ms = 600, freqHz = 330.0),
            PcmTestTones.write(dir, "c.pcm", ms = 500, freqHz = 440.0),
        )
        val out = File(tmp.newFolder("out"), "chapter_00.m4a")

        val result = encoder.encode(parts, out)

        assertTrue("output written", out.exists() && out.length() > 0)

        val extractor = MediaExtractor().apply { setDataSource(out.absolutePath) }
        try {
            assertEquals(1, extractor.trackCount)
            val format = extractor.getTrackFormat(0)
            assertEquals("audio/mp4a-latm", format.getString(MediaFormat.KEY_MIME))
            assertEquals(PcmFormat.SAMPLE_RATE_HZ, format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
            assertEquals(PcmFormat.CHANNELS, format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))

            // PCM-derived, exact: 400 + 600 + 500 + 2 × 150.
            val expectedMs = 400L + 600L + 500L + 2 * PcmFormat.SILENCE_GAP_MS
            assertEquals(expectedMs, result.durationMs)

            // Container duration should track it to within one AAC frame of priming.
            val containerMs = format.getLong(MediaFormat.KEY_DURATION) / 1000
            assertTrue(
                "container duration $containerMs ms vs expected $expectedMs ms",
                abs(containerMs - expectedMs) <= 75,
            )
        } finally {
            extractor.release()
        }
    }

    @Test
    fun the_inter_chunk_pad_is_real_and_exactly_150ms_each() = runBlocking {
        val dir = tmp.newFolder("pcm")
        val parts = listOf(
            PcmTestTones.write(dir, "a.pcm", ms = 400),
            PcmTestTones.write(dir, "b.pcm", ms = 400),
            PcmTestTones.write(dir, "c.pcm", ms = 400),
        )

        val padded = encoder.encode(parts, File(tmp.newFolder("p"), "c.m4a"), gapMs = 150)
        val flush = encoder.encode(parts, File(tmp.newFolder("n"), "c.m4a"), gapMs = 0)

        // Two 150 ms gaps between three parts → exactly 300 ms more audio.
        assertEquals(300L, padded.durationMs - flush.durationMs)
        assertEquals(1_200L, flush.durationMs)
    }
}
