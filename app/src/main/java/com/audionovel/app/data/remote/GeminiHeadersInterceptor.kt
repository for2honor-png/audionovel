package com.audionovel.app.data.remote

import com.audionovel.app.data.local.security.ApiKeyStore
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Adds the two headers every Gemini call needs:
 * - `x-goog-api-key`, read fresh from [ApiKeyStore] on each call so a key entered in
 *   Settings takes effect immediately, and
 * - `Api-Revision`, pinned so a future Interactions-API revision can't change the wire
 *   format under us.
 *
 * The key goes in a header, never the URL, so request-line logging can't leak it (the
 * logging interceptor also redacts the header value). Throws [MissingApiKeyException]
 * before touching the network when no key is set.
 */
class GeminiHeadersInterceptor(
    private val apiKeyStore: ApiKeyStore,
    private val apiRevision: String = API_REVISION,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val key = apiKeyStore.get()?.trim().orEmpty()
        if (key.isEmpty()) throw MissingApiKeyException()

        val request = chain.request().newBuilder()
            .header("x-goog-api-key", key)
            .header("Api-Revision", apiRevision)
            .build()
        return chain.proceed(request)
    }

    companion object {
        const val API_REVISION = "2026-05-20"
    }
}
