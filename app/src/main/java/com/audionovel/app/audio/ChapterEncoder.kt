package com.audionovel.app.audio

import java.io.File

/**
 * Concatenates a chapter's chunk PCM (in list order) with [gapMs] of silence
 * between consecutive parts and encodes it once to an AAC-LC `.m4a` at [output].
 *
 * Contract:
 * - throws on **any** MediaCodec/MediaMuxer failure and removes its own partial
 *   [output]; it never deletes or mutates [pcmParts];
 * - the caller deletes the temp PCM only *after* this returns normally.
 *
 * An interface so [com.audionovel.app.data.repository.DefaultGenerationRepository]
 * can be unit-tested on the JVM with a fake; the real implementation is
 * [PcmAacEncoder] and needs a device.
 */
interface ChapterEncoder {

    suspend fun encode(
        pcmParts: List<File>,
        output: File,
        gapMs: Long = PcmFormat.SILENCE_GAP_MS,
    ): EncodeResult
}
