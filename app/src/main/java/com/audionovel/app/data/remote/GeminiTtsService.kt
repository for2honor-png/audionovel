package com.audionovel.app.data.remote

import com.audionovel.app.data.remote.dto.InteractionRequest
import com.audionovel.app.data.remote.dto.InteractionResponse
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Retrofit binding for the one Gemini endpoint AudioNovel uses: the Interactions API's
 * synchronous create call. The model goes in the body (not the URL), so this is a plain
 * `POST` with no path params. Auth (`x-goog-api-key`) and `Api-Revision` are added by
 * [com.audionovel.app.di.GeminiHeadersInterceptor]; retry, concurrency, and response
 * decoding live in [DefaultGeminiTtsClient].
 *
 * Base URL: `https://generativelanguage.googleapis.com/`
 */
interface GeminiTtsService {

    @POST("v1beta/interactions")
    suspend fun createInteraction(@Body body: InteractionRequest): InteractionResponse
}
