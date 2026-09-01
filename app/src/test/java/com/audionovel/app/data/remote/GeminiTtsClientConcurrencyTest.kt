package com.audionovel.app.data.remote

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class GeminiTtsClientConcurrencyTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    @Test
    fun `never runs more calls at once than the configured concurrency`() = runBlocking {
        val inFlight = AtomicInteger(0)
        val peak = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val now = inFlight.incrementAndGet()
                peak.getAndUpdate { current -> if (now > current) now else current }
                try {
                    Thread.sleep(80)
                } finally {
                    inFlight.decrementAndGet()
                }
                return MockResponse()
                    .setResponseCode(200)
                    .setHeader("Content-Type", "application/json")
                    .setBody(validInteractionBody())
            }
        }

        val client = testClient(server, concurrency = 2)
        val request = TtsRequest("some text", "Algenib", "Read:", "gemini-3.1-flash-tts-preview")

        val results = (1..8).map { async { client.synthesize(request) } }.awaitAll()

        assertEquals(8, results.size)
        results.forEach { assertArrayEquals(PCM_BYTES, it.pcm) }
        assertTrue("peak concurrency was ${peak.get()}, expected <= 2", peak.get() <= 2)
        assertTrue("no request was observed in flight", peak.get() >= 1)
        assertEquals(8, server.requestCount)
    }
}
