package com.audionovel.app.domain.model

/**
 * The single source of truth for how the Gemini TTS client is configured.
 *
 * Call sites read these values from an injected [TtsConfig]; they never inline a
 * model name, voice, or prompt. Settings can override [DEFAULT] and the result is
 * persisted, but [voice] and [stylePrompt] are frozen onto a book's row at creation
 * so its narration never drifts between chunks — changing the Settings default does
 * not touch an existing book.
 */
data class TtsConfig(
    val model: String = DEFAULT_MODEL,
    val voice: String = DEFAULT_VOICE,
    val stylePrompt: String = DEFAULT_STYLE_PROMPT,
    val concurrency: Int = DEFAULT_CONCURRENCY,
) {
    companion object {
        const val DEFAULT_MODEL = "gemini-3.1-flash-tts-preview"
        const val DEFAULT_VOICE = "Algenib"
        const val DEFAULT_STYLE_PROMPT =
            "Read the following as a calm audiobook narrator, natural pacing, no commentary:"
        const val DEFAULT_CONCURRENCY = 2

        val DEFAULT = TtsConfig()
    }
}
