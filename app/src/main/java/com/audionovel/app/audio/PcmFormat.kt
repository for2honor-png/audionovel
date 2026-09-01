package com.audionovel.app.audio

/**
 * The one place the raw-audio numbers live. Gemini returns PCM as
 * **24 kHz, 16-bit signed, little-endian, mono, no WAV header** (see
 * `docs/architecture.md` §2.4); the encoder muxes AAC-LC at [AAC_BIT_RATE].
 *
 * Every other file in `audio/` and the generation repository reads these
 * constants — no call site inlines `24000`, `48000`, or `150`.
 */
object PcmFormat {

    const val SAMPLE_RATE_HZ: Int = 24_000
    const val CHANNELS: Int = 1
    const val BITS_PER_SAMPLE: Int = 16
    const val BYTES_PER_SAMPLE: Int = 2

    /** 24 000 samples/s × 2 bytes × 1 channel = 48 000. */
    const val BYTES_PER_SECOND: Int = SAMPLE_RATE_HZ * BYTES_PER_SAMPLE * CHANNELS

    /** Silence inserted between two chunks of a chapter so the join doesn't click. */
    const val SILENCE_GAP_MS: Long = 150

    /** AAC-LC target for the muxed `.m4a` (~28 MB/hour). */
    const val AAC_BIT_RATE: Int = 64_000

    /**
     * Exact playback length of [pcmBytes] bytes of this format, in milliseconds.
     * At 48 000 bytes/s the division is exact for any whole millisecond count.
     */
    fun durationMs(pcmBytes: Long): Long = pcmBytes * 1_000L / BYTES_PER_SECOND
}
