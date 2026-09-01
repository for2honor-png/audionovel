package com.audionovel.app.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.audionovel.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * Real [ChapterEncoder]: pulls the joined PCM stream ([PcmJoiner]) through a
 * `MediaCodec` AAC-LC encoder and writes the packets into a `MediaMuxer`
 * (`audio/mp4a-latm`, one track, MPEG-4 container → `.m4a`). Uses only platform
 * APIs — no third-party audio libraries.
 *
 * On any failure it releases the codec, drops the half-written output and rethrows,
 * so the caller still has every chunk `.pcm` on disk to retry the encode from.
 * Needs a device — exercised by `PcmAacEncoderTest` / `PcmAacEncoderFailureTest`.
 */
class PcmAacEncoder @Inject constructor(
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ChapterEncoder {

    override suspend fun encode(
        pcmParts: List<File>,
        output: File,
        gapMs: Long,
    ): EncodeResult = withContext(ioDispatcher) {
        require(pcmParts.isNotEmpty()) { "no PCM parts to encode" }
        pcmParts.forEach { part ->
            require(part.isFile && part.length() > 0L) { "missing or empty PCM part: $part" }
        }

        val gapBytes = SilenceGenerator.byteCount(gapMs).toLong()
        val totalPcmBytes = pcmParts.sumOf { it.length() } + gapBytes * (pcmParts.size - 1)

        if (output.exists() && !output.delete()) {
            throw java.io.IOException("could not overwrite existing output: $output")
        }

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                PcmFormat.SAMPLE_RATE_HZ,
                PcmFormat.CHANNELS,
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, PcmFormat.AAC_BIT_RATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_SIZE)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            // MediaMuxer needs a path it can create now; a failure here throws IOException.
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val info = MediaCodec.BufferInfo()
            val scratch = ByteArray(READ_CHUNK)
            var trackIndex = -1
            var inputDone = false
            var outputDone = false
            var presentationUs = 0L

            PcmJoiner.joinedStream(pcmParts, gapMs).use { pcm ->
                while (!outputDone) {
                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (inIndex >= 0) {
                            val buffer = codec.getInputBuffer(inIndex)!!
                            buffer.clear()
                            var filled = 0
                            while (filled < buffer.capacity()) {
                                val want = minOf(scratch.size, buffer.capacity() - filled)
                                val read = pcm.read(scratch, 0, want)
                                if (read < 0) break
                                buffer.put(scratch, 0, read)
                                filled += read
                            }
                            if (filled == 0) {
                                codec.queueInputBuffer(
                                    inIndex, 0, 0, presentationUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, filled, presentationUs, 0)
                                presentationUs += pcmBytesToUs(filled.toLong())
                            }
                        }
                    }

                    when (val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(trackIndex < 0) { "encoder output format changed twice" }
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (outIndex >= 0) {
                            val encoded = codec.getOutputBuffer(outIndex)!!
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                info.size = 0
                            }
                            if (info.size > 0) {
                                check(muxerStarted) { "muxer got a packet before start()" }
                                encoded.position(info.offset)
                                encoded.limit(info.offset + info.size)
                                muxer.writeSampleData(trackIndex, encoded, info)
                            }
                            codec.releaseOutputBuffer(outIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }

            muxer.stop()
            muxerStarted = false

            EncodeResult(
                durationMs = PcmFormat.durationMs(totalPcmBytes),
                sizeBytes = output.length(),
            )
        } catch (t: Throwable) {
            runCatching { if (muxerStarted) muxer?.stop() }
            output.delete()
            throw t
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { muxer?.release() }
        }
    }

    private fun pcmBytesToUs(bytes: Long): Long =
        bytes * 1_000_000L / PcmFormat.BYTES_PER_SECOND

    private companion object {
        const val TIMEOUT_US = 10_000L
        const val READ_CHUNK = 8 * 1024
        const val MAX_INPUT_SIZE = 64 * 1024
    }
}
