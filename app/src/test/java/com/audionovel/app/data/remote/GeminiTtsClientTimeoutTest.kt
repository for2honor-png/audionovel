package com.audionovel.app.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Reproduces the on-device failure: a response the client cannot read within the
 * OkHttp read timeout surfaces as `TtsException.Transport("… timeout")`, after the
 * retry budget is spent (a timeout is an `IOException`, so it is retryable).
 */
class GeminiTtsClientTimeoutTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private val request = TtsRequest(
        text = "Chapter one.",
        voice = "Algenib",
        stylePrompt = "Read calmly:",
        model = "gemini-3.1-flash-tts-preview",
    )

    @Test
    fun `a slow response past the read timeout fails as Transport after retrying`() = runBlocking {
        // Body stalls 1 s; the client is given a 200 ms read timeout.
        repeat(5) {
            server.enqueue(jsonResponse(validInteractionBody()).setBodyDelay(1, TimeUnit.SECONDS))
        }
        val client = testClient(
            server,
            clientCustomizer = { readTimeout(200, TimeUnit.MILLISECONDS) },
        )

        val error = runCatching { client.synthesize(request) }.exceptionOrNull()

        assertTrue("expected Transport, got $error", error is TtsException.Transport)
        assertTrue("message should mention the timeout", error!!.message!!.contains("timeout"))
        assertEquals("every attempt was retried", 5, server.requestCount)
    }
}
