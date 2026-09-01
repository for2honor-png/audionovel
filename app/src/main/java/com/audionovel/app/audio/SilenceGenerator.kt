package com.audionovel.app.audio

/**
 * Produces the inter-chunk silence pad. At 24 kHz / 16-bit / mono a whole number
 * of milliseconds is always a whole number of bytes, so
 * [SilenceGenerator.byteCount] is exact — 150 ms is exactly 7 200 bytes, no
 * rounding — and the encoder/joiner duration maths line up to the byte.
 */
object SilenceGenerator {

    /** Byte length of [ms] of PCM silence in [PcmFormat]. */
    fun byteCount(ms: Long): Int {
        require(ms >= 0) { "ms must be >= 0, was $ms" }
        return (PcmFormat.BYTES_PER_SECOND.toLong() * ms / 1_000L).toInt()
    }

    /** [ms] of PCM silence — a zero-filled [ByteArray] of length [byteCount]. */
    fun silence(ms: Long): ByteArray = ByteArray(byteCount(ms))
}
