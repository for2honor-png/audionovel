package com.audionovel.app.data.remote

import com.audionovel.app.data.local.security.ApiKeyStore
import com.audionovel.app.domain.model.TtsConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** Swappable API key for tests — never a real key, and deliberately distinctive so the
 *  redaction test can grep for it. */
class FakeApiKeyStore(@Volatile var key: String? = "test-key-DO-NOT-LOG") : ApiKeyStore {
    override fun get(): String? = key?.takeIf { it.isNotBlank() }
    override fun set(value: String) { key = value }
    override fun clear() { key = null }
}

val testJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/** `byteArrayOf(1, 2, 3, 4)` and its base64, used as the fixture PCM payload. */
val PCM_BYTES: ByteArray = byteArrayOf(1, 2, 3, 4)
const val PCM_BASE64: String = "AQIDBA=="

fun jsonResponse(body: String, code: Int = 200): MockResponse =
    MockResponse()
        .setResponseCode(code)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

/** A well-formed Interactions-API success body with the audio block nested one level
 *  down inside a `model_output` step (so tests exercise the tree walk). */
fun validInteractionBody(
    inputTokens: Int = 11,
    outputTokens: Int = 22,
    audioBase64: String = PCM_BASE64,
    mimeType: String = "audio/l16;rate=24000",
    status: String = "completed",
): String = """
    {
      "id": "int_test",
      "status": "$status",
      "model": "gemini-3.1-flash-tts-preview",
      "steps": [
        { "type": "thought", "text": "planning the read" },
        { "type": "model_output",
          "content": [
            { "type": "audio", "data": "$audioBase64", "mime_type": "$mimeType",
              "sample_rate": 24000, "channels": 1 }
          ] }
      ],
      "usage": {
        "total_input_tokens": $inputTokens,
        "total_output_tokens": $outputTokens,
        "total_tokens": ${inputTokens + outputTokens}
      }
    }
""".trimIndent()

fun testService(
    server: MockWebServer,
    apiKeyStore: ApiKeyStore = FakeApiKeyStore(),
    clientCustomizer: (OkHttpClient.Builder.() -> Unit)? = null,
): GeminiTtsService {
    val builder = OkHttpClient.Builder().addInterceptor(GeminiHeadersInterceptor(apiKeyStore))
    clientCustomizer?.invoke(builder)
    return Retrofit.Builder()
        .baseUrl(server.url("/"))
        .client(builder.build())
        .addConverterFactory(testJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(GeminiTtsService::class.java)
}

fun testClient(
    server: MockWebServer,
    concurrency: Int = 8,
    retryPolicy: RetryPolicy = RetryPolicy(jitter = false),
    apiKeyStore: ApiKeyStore = FakeApiKeyStore(),
    random: () -> Double = { 1.0 },
    delays: MutableList<Long>? = null,
    clientCustomizer: (OkHttpClient.Builder.() -> Unit)? = null,
): DefaultGeminiTtsClient = DefaultGeminiTtsClient(
    service = testService(server, apiKeyStore, clientCustomizer),
    config = TtsConfig.DEFAULT.copy(concurrency = concurrency),
    retryPolicy = retryPolicy,
    ioDispatcher = Dispatchers.IO,
    random = random,
    delayFn = { ms -> delays?.add(ms) },
)
