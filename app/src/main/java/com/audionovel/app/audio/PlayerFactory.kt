package com.audionovel.app.audio

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Builds the one configured [ExoPlayer] the app uses. Shared by [PlayerService] and
 * the instrumented `PlayerResumeSeekTest` so the tested player is the real one.
 *
 * - **±15 s** seek increments (brief transport spec) — also what the media
 *   notification's rewind/forward buttons use.
 * - Speech audio attributes + audio-focus handling; pause when headphones unplug.
 * - `WAKE_MODE_LOCAL` — keep the CPU alive with the screen off. Local, not network:
 *   playback is always from local `.m4a` files, nothing streams.
 *
 * [handleAudioFocus] is a param only so `PlayerResumeSeekTest` can disable it —
 * a headless instrumented test can't reliably win audio focus, which would
 * otherwise suppress playback. Production always uses the default.
 */
object PlayerFactory {

    const val SEEK_INCREMENT_MS: Long = 15_000

    @UnstableApi
    fun build(context: Context, handleAudioFocus: Boolean = true): ExoPlayer =
        ExoPlayer.Builder(context)
            .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(true)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                handleAudioFocus,
            )
            .build()
}
