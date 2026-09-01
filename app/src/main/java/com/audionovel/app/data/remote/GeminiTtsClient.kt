package com.audionovel.app.data.remote

/**
 * Turns text into narrated PCM via Gemini. Retries transient failures (429, 5xx,
 * transport, "returned text not audio") with exponential backoff; caps concurrent calls;
 * captures token counts and cost. Throws a [TtsException] once a call has genuinely
 * failed. No persistence, no encoding — the caller (M5 worker) owns those.
 */
interface GeminiTtsClient {

    /** Synthesize one chunk. */
    suspend fun synthesize(request: TtsRequest): TtsAudio

    /**
     * One short fixed sentence in [voice], for the Import screen's "hear this voice"
     * button. Uses the current config's model and style prompt.
     */
    suspend fun sampleVoice(voice: String): TtsAudio

    companion object {
        const val SAMPLE_SENTENCE = "This is how your audiobook will sound with this voice."
    }
}
