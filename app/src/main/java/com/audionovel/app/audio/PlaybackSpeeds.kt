package com.audionovel.app.audio

/**
 * Playback-speed range from the brief: **0.75×–2.0×**. [PRESETS] are the steps the
 * debug screen (and later the real Player screen) offers; [clamp] guards any value
 * handed to the player.
 */
object PlaybackSpeeds {

    const val MIN: Float = 0.75f
    const val MAX: Float = 2.0f
    const val DEFAULT: Float = 1.0f

    val PRESETS: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    fun clamp(speed: Float): Float = speed.coerceIn(MIN, MAX)
}
