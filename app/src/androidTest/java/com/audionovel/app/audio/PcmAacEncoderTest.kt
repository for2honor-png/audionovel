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
 * chunk durations plus the 150 ms pads.
 *
 * Note on tolerance: `EncodeResult.durationMs` is PCM-exact by construction. The
 * *container* `KEY_DURATION` additionally carries AAC encoder priming + final-frame
 * padding and, with no gapless edit list in the MP4, runs a few AAC frames long
 * (~120 ms observed on a MediaTek encoder). One AAC-LC frame is 1024 samples ≈
 * 42.7 ms at 24 kHz. So the container is checked as "no shorter than one frame
 * under, no longer than four frames over", and the *exact* 150 ms pad is proven by
 * the difference test below, where that priming cancels.
 */
@RunWith(AndroidJUnit4::class)
class PcmAacEncoderTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val encoder = PcmAacEncoder(Dispatchers.IO)

    private val aacFrameMs: Double = 1024.0 * 1000.0 / PcmFormat.SAMPLE_RATE_HZ

    private fun containerDurationMs(file: File): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            extractor.getTrackFormat(0).getLong(MediaFormat.KEY_DURATION) / 1000
        } finally {
            extractor.release()
        }
    }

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
        } finally {
            extractor.release()
        }

        // PCM-derived, exact: 400 + 600 + 500 + 2 × 150.
        val expectedMs = 400L + 600L + 500L + 2 * PcmFormat.SILENCE_GAP_MS
        assertEquals(expectedMs, result.durationMs)

        // Container duration = PCM length + AAC priming/padding, only ever longer.
        val containerMs = containerDurationMs(out)
        assertTrue(
            "container duration $containerMs ms should sit just above the PCM-exact " +
                "$expectedMs ms (priming/padding, no gapless edit list)",
            containerMs >= expectedMs - aacFrameMs &&
                containerMs <= expectedMs + 4 * aacFrameMs,
        )
    }

    @Test
    fun the_inter_chunk_pad_is_real_and_exactly_150ms_each() = runBlocking {
        val dir = tmp.newFolder("pcm")
        val parts = listOf(
            PcmTestTones.write(dir, "a.pcm", ms = 400),
            PcmTestTones.write(dir, "b.pcm", ms = 400),
            PcmTestTones.write(dir, "c.pcm", ms = 400),
        )
        val paddedFile = File(tmp.newFolder("p"), "c.m4a")
        val flushFile = File(tmp.newFolder("n"), "c.m4a")

        val padded = encoder.encode(parts, paddedFile, gapMs = 150)
        val flush = encoder.encode(parts, flushFile, gapMs = 0)

        // PCM-exact arithmetic: two 150 ms gaps → 300 ms more audio.
        assertEquals(1_200L, flush.durationMs)
        assertEquals(300L, padded.durationMs - flush.durationMs)

        // And it actually reached the muxed files: identical priming cancels in the
        // difference, leaving just the two inserted 150 ms pads.
        val delta = containerDurationMs(paddedFile) - containerDurationMs(flushFile)
        assertTrue(
            "padded container should be ~300 ms longer than the flush one, was ${delta}ms",
            abs(delta - 300L) <= 25L,
        )
    }
}
