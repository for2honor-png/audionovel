package com.audionovel.app.data.remote

import com.audionovel.app.domain.cost.CostCalculator
import com.audionovel.app.domain.model.TtsConfig
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GeminiTtsClientRequestTest {

    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private val request = TtsRequest(
        text = "Hello world.",
        voice = "Kore",
        stylePrompt = "Narrate calmly:",
        model = "gemini-3.1-flash-tts-preview",
    )

    @Test
    fun `builds the Interactions-API request the docs specify`() = runBlocking {
        server.enqueue(jsonResponse(validInteractionBody()))

        testClient(server, apiKeyStore = FakeApiKeyStore("secret-abc")).synthesize(request)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/v1beta/interactions", recorded.path)
        assertEquals("secret-abc", recorded.getHeader("x-goog-api-key"))
        assertEquals("2026-05-20", recorded.getHeader("Api-Revision"))
        assertTrue(recorded.getHeader("Content-Type").orEmpty().startsWith("application/json"))

        val raw = recorded.body.readUtf8()
        val body = testJson.parseToJsonElement(raw).jsonObject

        assertEquals("gemini-3.1-flash-tts-preview", body["model"]!!.jsonPrimitive.content)
        assertEquals("Narrate calmly:\n\nHello world.", body["input"]!!.jsonPrimitive.content)
        assertEquals("audio", body["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertFalse(body["store"]!!.jsonPrimitive.boolean)

        val speech = body["generation_config"]!!.jsonObject["speech_config"]!!.jsonArray
        assertEquals(1, speech.size)
        assertEquals("Kore", speech[0].jsonObject["voice"]!!.jsonPrimitive.content)

        // No language field (Gemini auto-detects); no speaker; no background flag.
        assertFalse("language must not be sent", raw.contains("language"))
        assertFalse("speaker must not be sent", raw.contains("speaker"))
        assertFalse("background must not be sent", raw.contains("background"))
    }

    @Test
    fun `decodes pcm, token counts and cost from the response`() = runBlocking {
        server.enqueue(jsonResponse(validInteractionBody(inputTokens = 100, outputTokens = 5_000)))

        val audio = testClient(server).synthesize(request)

        assertArrayEquals(PCM_BYTES, audio.pcm)
        assertTrue(audio.mimeType.startsWith("audio/l16"))
        assertEquals(100, audio.inputTokens)
        assertEquals(5_000, audio.outputTokens)
        assertEquals(CostCalculator.cost(100, 5_000), audio.costUsd, 1e-12)
    }

    @Test
    fun `a 200 with no audio block is malformed and retried to exhaustion`() = runBlocking {
        val noAudio = """{ "status": "completed", "steps": [ { "type": "text", "text": "oops" } ], "usage": {} }"""
        repeat(5) { server.enqueue(jsonResponse(noAudio)) }

        val delays = mutableListOf<Long>()
        val error = runCatching {
            testClient(server, delays = delays).synthesize(request)
        }.exceptionOrNull()

        assertTrue("expected MalformedResponse, got $error", error is TtsException.MalformedResponse)
        assertEquals(5, server.requestCount)
        assertEquals(4, delays.size)
    }

    @Test
    fun `no api key fails fast as MissingApiKey without hitting the network`() = runBlocking {
        val error = runCatching {
            testClient(server, apiKeyStore = FakeApiKeyStore(null)).synthesize(request)
        }.exceptionOrNull()

        assertTrue("expected MissingApiKey, got $error", error is TtsException.MissingApiKey)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `sampleVoice sends the fixed sentence with the config model and style prompt`() = runBlocking {
        server.enqueue(jsonResponse(validInteractionBody()))

        testClient(server).sampleVoice("Puck")

        val body = testJson.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject
        assertEquals(
            "${TtsConfig.DEFAULT.stylePrompt}\n\n${GeminiTtsClient.SAMPLE_SENTENCE}",
            body["input"]!!.jsonPrimitive.content,
        )
        assertEquals(TtsConfig.DEFAULT.model, body["model"]!!.jsonPrimitive.content)
        assertEquals(
            "Puck",
            body["generation_config"]!!.jsonObject["speech_config"]!!.jsonArray[0]
                .jsonObject["voice"]!!.jsonPrimitive.content,
        )
    }
}
