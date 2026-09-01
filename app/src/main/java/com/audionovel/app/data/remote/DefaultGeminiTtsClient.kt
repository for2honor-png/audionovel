package com.audionovel.app.data.remote

import com.audionovel.app.data.remote.dto.InteractionRequest
import com.audionovel.app.data.remote.dto.InteractionResponse
import com.audionovel.app.domain.cost.CostCalculator
import com.audionovel.app.domain.model.TtsConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Base64

/**
 * Default [GeminiTtsClient]: builds the Interactions-API request (style prompt prepended
 * to the text), throttles with a shared [Semaphore], retries transient failures via
 * [retryWithBackoff], decodes the base64 PCM out of the response `steps` tree, and
 * attaches token counts + cost.
 *
 * [random] and [delayFn] are injectable for tests; production uses the real RNG and
 * `delay`. The semaphore is client-scoped, so it caps calls across every caller (the M5
 * worker fans out one coroutine per pending chunk).
 */
class DefaultGeminiTtsClient(
    private val service: GeminiTtsService,
    private val config: TtsConfig,
    private val retryPolicy: RetryPolicy,
    private val ioDispatcher: CoroutineDispatcher,
    private val random: () -> Double = Math::random,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) : GeminiTtsClient {

    private val semaphore = Semaphore(permits = config.concurrency.coerceAtLeast(1))

    override suspend fun synthesize(request: TtsRequest): TtsAudio =
        call(
            model = request.model,
            input = buildInput(request.stylePrompt, request.text),
            voice = request.voice,
        )

    override suspend fun sampleVoice(voice: String): TtsAudio =
        call(
            model = config.model,
            input = buildInput(config.stylePrompt, GeminiTtsClient.SAMPLE_SENTENCE),
            voice = voice,
        )

    private suspend fun call(model: String, input: String, voice: String): TtsAudio {
        val body = InteractionRequest.singleSpeaker(model = model, input = input, voice = voice)
        return semaphore.withPermit {
            withContext(ioDispatcher) {
                try {
                    retryWithBackoff(
                        policy = retryPolicy,
                        isRetryable = TtsException::isRetryable,
                        retryAfterMs = TtsException::retryAfterMs,
                        random = random,
                        delayFn = delayFn,
                        block = { decode(service.createInteraction(body)) },
                    )
                } catch (t: Throwable) {
                    throw TtsException.from(t)
                }
            }
        }
    }

    private fun decode(response: InteractionResponse): TtsAudio {
        response.status?.let { status ->
            if (status !in InteractionResponse.COMPLETED_STATUSES) {
                throw TtsException.MalformedResponse("interaction status was '$status'")
            }
        }

        val block = AudioBlockExtractor.find(response.steps)
            ?: throw TtsException.MalformedResponse("no audio block in steps")

        val mimeType = block.mimeType ?: DEFAULT_MIME_TYPE
        if (!mimeType.startsWith(PCM_MIME_PREFIX, ignoreCase = true)) {
            throw TtsException.MalformedResponse("unexpected audio mime '$mimeType'")
        }

        val pcm = try {
            Base64.getDecoder().decode(block.data)
        } catch (e: IllegalArgumentException) {
            throw TtsException.MalformedResponse("audio data was not valid base64")
        }
        if (pcm.isEmpty()) throw TtsException.MalformedResponse("decoded audio was empty")

        val inputTokens = response.usage?.totalInputTokens ?: 0
        val outputTokens = response.usage?.totalOutputTokens ?: 0
        return TtsAudio(
            pcm = pcm,
            mimeType = mimeType,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            costUsd = CostCalculator.cost(inputTokens, outputTokens),
        )
    }

    private fun buildInput(stylePrompt: String, text: String): String {
        val style = stylePrompt.trim()
        return if (style.isEmpty()) text else "$style\n\n$text"
    }

    private companion object {
        const val PCM_MIME_PREFIX = "audio/l16"
        const val DEFAULT_MIME_TYPE = "audio/l16;rate=24000"
    }
}
