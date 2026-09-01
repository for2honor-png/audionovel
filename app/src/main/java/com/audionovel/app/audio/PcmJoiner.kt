package com.audionovel.app.audio

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Collections

/**
 * Streams a chapter's chunk PCM files **in the order given**, with [SilenceGenerator]
 * silence spliced **between** consecutive parts and never before the first or after
 * the last. Returns a lazy [SequenceInputStream] so a whole chapter's audio is never
 * held in memory at once; the encoder pulls bytes from it straight into MediaCodec.
 *
 * This is where the 150 ms pad is made exact, and — unlike the encoder — it runs on
 * the JVM, so `PcmJoinerTest` can assert the byte layout without a device.
 */
object PcmJoiner {

    fun joinedStream(parts: List<File>, gapMs: Long): InputStream {
        require(parts.isNotEmpty()) { "no PCM parts to join" }
        val streams = ArrayList<InputStream>(parts.size * 2 - 1)
        parts.forEachIndexed { index, file ->
            if (index > 0 && gapMs > 0) {
                streams += ByteArrayInputStream(SilenceGenerator.silence(gapMs))
            }
            streams += file.inputStream()
        }
        return SequenceInputStream(Collections.enumeration(streams))
    }
}
