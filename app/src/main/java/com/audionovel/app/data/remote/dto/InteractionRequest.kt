package com.audionovel.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Body of `POST /v1beta/interactions` for single-speaker TTS. Shape and field names
 * confirmed from the Interactions API docs on 2026-09-01 — see `docs/architecture.md` §2.3.
 *
 * The API key and the `Api-Revision` header are added by an OkHttp interceptor, not here.
 * [input] already has the book's frozen style prompt prepended by the client. No language
 * field is sent (Gemini auto-detects); `background` is never set (keeps the call
 * synchronous); [store] is `false` so Google does not retain the interaction.
 */
@Serializable
data class InteractionRequest(
    val model: String,
    val input: String,
    @SerialName("response_format") val responseFormat: ResponseFormat = ResponseFormat(),
    @SerialName("generation_config") val generationConfig: GenerationConfig,
    val store: Boolean = false,
) {
    @Serializable
    data class ResponseFormat(val type: String = TYPE_AUDIO)

    @Serializable
    data class GenerationConfig(
        /** An array even for a single speaker. */
        @SerialName("speech_config") val speechConfig: List<SpeechConfig>,
    )

    @Serializable
    data class SpeechConfig(
        val voice: String,
        val speaker: String? = null,
        val language: String? = null,
    )

    companion object {
        const val TYPE_AUDIO = "audio"

        /** Convenience builder for the common single-voice case. */
        fun singleSpeaker(model: String, input: String, voice: String): InteractionRequest =
            InteractionRequest(
                model = model,
                input = input,
                generationConfig = GenerationConfig(
                    speechConfig = listOf(SpeechConfig(voice = voice)),
                ),
            )
    }
}
