package com.audionovel.app.data.remote

/**
 * One successful synthesis: raw PCM (24 kHz / 16-bit / signed / little-endian / mono,
 * **no WAV header**), the tokens Gemini billed, and the USD cost they work out to.
 *
 * A plain class rather than a `data class` because it holds a [ByteArray]; identity
 * semantics are fine — nothing compares two [TtsAudio] instances.
 */
class TtsAudio(
    val pcm: ByteArray,
    val mimeType: String,
    val inputTokens: Int,
    val outputTokens: Int,
    val costUsd: Double,
)
