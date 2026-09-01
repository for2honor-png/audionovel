package com.audionovel.app.di

import com.audionovel.app.data.local.security.ApiKeyStore
import com.audionovel.app.data.local.security.EncryptedApiKeyStore
import com.audionovel.app.data.remote.DefaultGeminiTtsClient
import com.audionovel.app.data.remote.GeminiHeadersInterceptor
import com.audionovel.app.data.remote.GeminiTtsClient
import com.audionovel.app.data.remote.GeminiTtsService
import com.audionovel.app.data.remote.RetryPolicy
import com.audionovel.app.domain.model.TtsConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Singleton

/**
 * Wires the Gemini TTS transport: `Json`, the redacting logging interceptor, the
 * header/auth interceptor, `OkHttpClient`, `Retrofit`, the `GeminiTtsService`, and the
 * `GeminiTtsClient` that sits on top. All singletons.
 */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val BASE_URL = "https://generativelanguage.googleapis.com/"

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideApiKeyStore(impl: EncryptedApiKeyStore): ApiKeyStore = impl

    /**
     * Logs request/response lines and headers, with the API key header value replaced by
     * `██`. Level is HEADERS, never BODY — a TTS response body is a multi-MB base64 blob.
     */
    @Provides
    @Singleton
    fun provideLoggingInterceptor(): HttpLoggingInterceptor =
        HttpLoggingInterceptor().apply {
            redactHeader("x-goog-api-key")
            redactHeader("Authorization")
            level = HttpLoggingInterceptor.Level.HEADERS
        }

    @Provides
    @Singleton
    fun provideHeadersInterceptor(apiKeyStore: ApiKeyStore): GeminiHeadersInterceptor =
        GeminiHeadersInterceptor(apiKeyStore)

    @Provides
    @Singleton
    fun provideOkHttpClient(
        headers: GeminiHeadersInterceptor,
        logging: HttpLoggingInterceptor,
    ): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor(headers)
            .addInterceptor(logging)
            .build()

    @Provides
    @Singleton
    fun provideRetrofit(client: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    @Provides
    @Singleton
    fun provideGeminiTtsService(retrofit: Retrofit): GeminiTtsService =
        retrofit.create(GeminiTtsService::class.java)

    @Provides
    @Singleton
    fun provideGeminiTtsClient(
        service: GeminiTtsService,
        config: TtsConfig,
        retryPolicy: RetryPolicy,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): GeminiTtsClient =
        DefaultGeminiTtsClient(service, config, retryPolicy, ioDispatcher)
}
