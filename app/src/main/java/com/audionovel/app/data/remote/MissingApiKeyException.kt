package com.audionovel.app.data.remote

import java.io.IOException

/**
 * Thrown by [GeminiHeadersInterceptor] before a request leaves the device when no
 * Gemini API key is configured. Extends [IOException] so it travels cleanly through
 * OkHttp/Retrofit; [DefaultGeminiTtsClient] remaps it to [TtsException.MissingApiKey],
 * and the retry loop treats it as non-retryable.
 */
class MissingApiKeyException :
    IOException("No Gemini API key configured. Add one in Settings.")
