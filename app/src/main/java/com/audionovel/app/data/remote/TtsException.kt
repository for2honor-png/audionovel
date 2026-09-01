package com.audionovel.app.data.remote

import retrofit2.HttpException
import java.io.IOException

/**
 * Every failure `GeminiTtsClient` surfaces to callers. [isRetryable] and [from] classify
 * the raw throwables that come out of Retrofit/OkHttp; the client retries while
 * [isRetryable] is true, then wraps whatever finally escaped with [from].
 */
sealed class TtsException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** HTTP 429 — preview rate limit. Retryable. [retryAfterMs] from a `Retry-After` header, if any. */
    class RateLimited(val retryAfterMs: Long? = null, cause: Throwable? = null) :
        TtsException("Gemini rate-limited the request (HTTP 429)", cause)

    /** HTTP 5xx — includes the documented "returned text instead of audio" 500. Retryable. */
    class ServerError(val code: Int, cause: Throwable? = null) :
        TtsException("Gemini server error (HTTP $code)", cause)

    /** Non-429 4xx — a request the server rejects deterministically. Not retryable. */
    class BadRequest(val code: Int, cause: Throwable? = null) :
        TtsException("Gemini rejected the request (HTTP $code)", cause)

    /** Network/transport failure before a usable response. Retryable. */
    class Transport(cause: Throwable) :
        TtsException("Network error talking to Gemini: ${cause.message}", cause)

    /** A 2xx we could not turn into PCM (no audio block, bad status, unexpected mime). Retryable. */
    class MalformedResponse(val reason: String) :
        TtsException("Gemini response could not be decoded: $reason")

    /** No API key configured. Not retryable — the user must set one in Settings. */
    class MissingApiKey(cause: Throwable? = null) :
        TtsException("No Gemini API key configured. Add one in Settings.", cause)

    companion object {

        /** Whether a failure thrown by the network call is worth another attempt. */
        fun isRetryable(t: Throwable): Boolean = when (t) {
            is MissingApiKeyException -> false
            is MalformedResponse -> true
            is HttpException -> t.code() == 429 || t.code() in 500..599
            is IOException -> true
            else -> false
        }

        /** Wrap the throwable that escaped the retry loop in a typed [TtsException]. */
        fun from(t: Throwable): TtsException = when (t) {
            is TtsException -> t
            is MissingApiKeyException -> MissingApiKey(t)
            is HttpException -> when {
                t.code() == 429 -> RateLimited(retryAfterMs(t), t)
                t.code() in 500..599 -> ServerError(t.code(), t)
                else -> BadRequest(t.code(), t)
            }
            is IOException -> Transport(t)
            else -> MalformedResponse(t.message ?: t::class.java.simpleName)
        }

        /** `Retry-After` (seconds) from a 429 response, in millis, or null. */
        fun retryAfterMs(t: Throwable): Long? =
            (t as? HttpException)?.response()?.headers()?.get("Retry-After")
                ?.trim()?.toLongOrNull()?.let { it * 1000 }
    }
}
