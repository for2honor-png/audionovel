package com.audionovel.app.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The joined stream must be exactly `sum(parts) + (n - 1) * 150 ms` and lay the
 * silence out *between* parts only — this is the JVM-checkable half of the
 * "no audible seam" requirement (AT1). Parts are filled with non-zero bytes so a
 * run of zeroes is unambiguously an inserted gap.
 */
class PcmJoinerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun part(name: String, fill: Byte, size: Int): File =
        tmp.newFile(name).apply { writeBytes(ByteArray(size) { fill }) }

    @Test
    fun `joined length is the exact sum of parts plus a 150 ms gap between each pair`() {
        val parts = listOf(
            part("a.pcm", 1, 1_000),
            part("b.pcm", 2, 2_000),
            part("c.pcm", 3, 500),
        )
        val bytes = PcmJoiner.joinedStream(parts, 150).readBytes()

        val gap = SilenceGenerator.byteCount(150) // 7200
        assertEquals(1_000 + 2_000 + 500 + 2 * gap, bytes.size)

        // layout: [1×1000][0×gap][2×2000][0×gap][3×500], nothing trailing
        var offset = 0
        fun expectRun(value: Byte, length: Int) {
            assertTrue(
                "bytes [$offset,${offset + length}) should all be $value",
                bytes.copyOfRange(offset, offset + length).all { it == value },
            )
            offset += length
        }
        expectRun(1, 1_000)
        expectRun(0, gap)
        expectRun(2, 2_000)
        expectRun(0, gap)
        expectRun(3, 500)
        assertEquals("no bytes after the last part", bytes.size, offset)
    }

    @Test
    fun `a single part is emitted verbatim with no gap`() {
        val only = part("only.pcm", 7, 42)
        val bytes = PcmJoiner.joinedStream(listOf(only), 150).readBytes()
        assertArrayEquals(ByteArray(42) { 7 }, bytes)
    }

    @Test
    fun `gap of zero concatenates with no silence`() {
        val parts = listOf(part("a.pcm", 1, 10), part("b.pcm", 2, 10))
        assertEquals(20, PcmJoiner.joinedStream(parts, 0).readBytes().size)
    }

    @Test
    fun `an empty part list is rejected`() {
        runCatching { PcmJoiner.joinedStream(emptyList(), 150) }
            .onSuccess { error("expected IllegalArgumentException") }
            .onFailure { assertTrue(it is IllegalArgumentException) }
    }
}
