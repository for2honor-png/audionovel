package com.audionovel.app.domain.model

/**
 * The single source of truth for how the Gemini TTS client is configured.
 *
 * Call sites read these values from an injected [TtsConfig]; they never inline a
 * model name, voice, prompt, or timeout. Settings can override [DEFAULT] and the
 * result is persisted, but [voice] and [stylePrompt] are frozen onto a book's row
 * at creation so its narration never drifts between chunks — changing the Settings
 * default does not touch an existing book.
 *
 * The `*TimeoutSeconds` values tune the OkHttp client (`di/NetworkModule`). A
 * synchronous `interactions.create` call holds the connection open for tens of
 * seconds to minutes while Gemini synthesises the audio, so [readTimeoutSeconds]
 * and [callTimeoutSeconds] are far larger than OkHttp's 10 s defaults.
 */
data class TtsConfig(
    val model: String = DEFAULT_MODEL,
    val voice: String = DEFAULT_VOICE,
    val stylePrompt: String = DEFAULT_STYLE_PROMPT,
    val concurrency: Int = DEFAULT_CONCURRENCY,
    val connectTimeoutSeconds: Int = DEFAULT_CONNECT_TIMEOUT_SECONDS,
    val readTimeoutSeconds: Int = DEFAULT_READ_TIMEOUT_SECONDS,
    val writeTimeoutSeconds: Int = DEFAULT_WRITE_TIMEOUT_SECONDS,
    val callTimeoutSeconds: Int = DEFAULT_CALL_TIMEOUT_SECONDS,
) {
    companion object {
        const val DEFAULT_MODEL = "gemini-3.1-flash-tts-preview"
        const val DEFAULT_VOICE = "Algenib"
        const val DEFAULT_STYLE_PROMPT =
            "Read the following as a calm audiobook narrator, natural pacing, no commentary:"
        const val DEFAULT_CONCURRENCY = 2

        /** OkHttp timeouts, in seconds. Read/call are long: TTS synthesis is slow. */
        const val DEFAULT_CONNECT_TIMEOUT_SECONDS = 30
        const val DEFAULT_READ_TIMEOUT_SECONDS = 300
        const val DEFAULT_WRITE_TIMEOUT_SECONDS = 60
        const val DEFAULT_CALL_TIMEOUT_SECONDS = 360

        val DEFAULT = TtsConfig()
    }
}
