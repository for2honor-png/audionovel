package com.audionovel.app.data.remote

import com.audionovel.app.domain.model.TtsConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * AT5: a forced 429 must retry with backoff and the book must still complete. Uses
 * MockWebServer; the backoff delay is captured, never really waited on; no real API call.
 */
class GeminiTtsClientRetryTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private val request = TtsRequest(
        text = "Chapter one. It was a bright cold day in April.",
        voice = "Algenib",
        stylePrompt = "Read calmly:",
        model = "gemini-3.1-flash-tts-preview",
    )

    private fun client(delays: MutableList<Long>) = DefaultGeminiTtsClient(
        service = testService(server),
        config = TtsConfig.DEFAULT,
        retryPolicy = RetryPolicy(jitter = false),
        ioDispatcher = Dispatchers.IO,
        random = { 1.0 },
        delayFn = { delays += it },
    )

    @Test
    fun `a 429 is retried after a backoff and the following 200 succeeds`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(jsonResponse(validInteractionBody(inputTokens = 5, outputTokens = 9)))

        val delays = mutableListOf<Long>()
        val audio = client(delays).synthesize(request)

        assertArrayEquals(PCM_BYTES, audio.pcm)
        assertEquals(5, audio.inputTokens)
        assertEquals(9, audio.outputTokens)
        assertEquals(2, server.requestCount)
        assertEquals(listOf(1_000L), delays) // one retry, base delay, jitter off
    }

    @Test
    fun `five 429s in a row give up as TtsException RateLimited`() = runBlocking {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(429)) }

        val delays = mutableListOf<Long>()
        val error = runCatching { client(delays).synthesize(request) }.exceptionOrNull()

        assertTrue("expected RateLimited, got $error", error is TtsException.RateLimited)
        assertEquals(5, server.requestCount)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L), delays)
    }

    @Test
    fun `a transient 500 is retried and the book still completes`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(jsonResponse(validInteractionBody()))

        val delays = mutableListOf<Long>()
        val audio = client(delays).synthesize(request)

        assertArrayEquals(PCM_BYTES, audio.pcm)
        assertEquals(2, server.requestCount)
        assertEquals(1, delays.size)
    }

    @Test
    fun `honours a Retry-After header on the 429`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "7"))
        server.enqueue(jsonResponse(validInteractionBody()))

        val delays = mutableListOf<Long>()
        client(delays).synthesize(request)

        assertEquals(listOf(7_000L), delays)
        assertEquals(2, server.requestCount)
    }
}
