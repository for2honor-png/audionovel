package com.audionovel.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 150 ms pad has to be exact, so this pins the byte maths. */
class SilenceGeneratorTest {

    @Test
    fun `150 ms at 24 kHz 16-bit mono is exactly 7200 zero bytes`() {
        val silence = SilenceGenerator.silence(150)
        assertEquals(7_200, silence.size)
        assertTrue("silence must be all zero", silence.all { it == 0.toByte() })
    }

    @Test
    fun `byteCount matches the array length`() {
        assertEquals(SilenceGenerator.silence(150).size, SilenceGenerator.byteCount(150))
    }

    @Test
    fun `zero milliseconds is empty`() {
        assertEquals(0, SilenceGenerator.silence(0).size)
    }

    @Test
    fun `one second is 48000 bytes`() {
        assertEquals(48_000, SilenceGenerator.byteCount(1_000))
    }

    @Test
    fun `the pad round-trips back to 150 ms through PcmFormat`() {
        assertEquals(150L, PcmFormat.durationMs(SilenceGenerator.byteCount(150).toLong()))
    }

    @Test
    fun `a negative duration is rejected`() {
        runCatching { SilenceGenerator.byteCount(-1) }
            .onSuccess { error("expected IllegalArgumentException") }
            .onFailure { assertTrue(it is IllegalArgumentException) }
    }
}
