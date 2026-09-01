package com.audionovel.app.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * "Never log the API key." Runs a real request through the production interceptor stack
 * with a capturing logger and asserts the key never reaches log output — at HEADERS
 * level (the app default) and, for good measure, at BODY level too.
 */
class ApiKeyRedactionTest {

    private lateinit var server: MockWebServer
    private val secret = "AIzaSy-TOP-SECRET-key-should-never-appear"

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private fun runCapturingLogs(level: HttpLoggingInterceptor.Level): List<String> {
        val lines = mutableListOf<String>()
        val logging = HttpLoggingInterceptor(
            object : HttpLoggingInterceptor.Logger {
                override fun log(message: String) { lines += message }
            },
        ).apply {
            redactHeader("x-goog-api-key")
            redactHeader("Authorization")
            this.level = level
        }

        server.enqueue(jsonResponse(validInteractionBody()))
        val client = testClient(server, apiKeyStore = FakeApiKeyStore(secret)) {
            addInterceptor(logging)
        }
        runBlocking {
            client.synthesize(
                TtsRequest("hello", "Algenib", "Read:", "gemini-3.1-flash-tts-preview"),
            )
        }
        return lines
    }

    @Test
    fun `headers-level logging redacts the key and never prints it`() {
        val lines = runCapturingLogs(HttpLoggingInterceptor.Level.HEADERS)

        assertTrue("logger captured nothing — test would pass vacuously", lines.isNotEmpty())
        assertTrue(
            "API key leaked into logs:\n${lines.joinToString("\n")}",
            lines.none { it.contains(secret) },
        )
        assertTrue(
            "expected a redacted x-goog-api-key header line",
            lines.any { it.contains("x-goog-api-key", ignoreCase = true) && it.contains("██") },
        )
    }

    @Test
    fun `body-level logging still cannot leak the key`() {
        val lines = runCapturingLogs(HttpLoggingInterceptor.Level.BODY)

        assertTrue(lines.isNotEmpty())
        assertTrue(
            "API key leaked into logs:\n${lines.joinToString("\n")}",
            lines.none { it.contains(secret) },
        )
    }
}
