package com.audionovel.app.data.remote

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioBlockExtractorTest {

    private fun steps(json: String) = Json.parseToJsonElement(json)

    @Test
    fun `finds an audio block sitting directly in the steps array`() {
        val block = AudioBlockExtractor.find(
            steps("""[ { "type": "audio", "data": "AQ==", "mime_type": "audio/l16" } ]"""),
        )
        assertEquals("AQ==", block?.data)
        assertEquals("audio/l16", block?.mimeType)
    }

    @Test
    fun `finds an audio block nested inside a model_output step`() {
        val block = AudioBlockExtractor.find(
            steps(
                """
                [ { "type": "thought", "text": "x" },
                  { "type": "model_output",
                    "content": [
                      { "type": "audio", "data": "Ag==", "sample_rate": 24000, "channels": 1 }
                    ] } ]
                """.trimIndent(),
            ),
        )
        assertEquals("Ag==", block?.data)
        assertEquals(24000, block?.sampleRate)
        assertEquals(1, block?.channels)
    }

    @Test
    fun `finds an audio block when steps is an object rather than an array`() {
        val block = AudioBlockExtractor.find(
            steps("""{ "output": { "type": "audio", "data": "Aw==" } }"""),
        )
        assertEquals("Aw==", block?.data)
    }

    @Test
    fun `returns null when there is no audio block`() {
        assertNull(
            AudioBlockExtractor.find(
                steps("""[ { "type": "text", "text": "only words came back" } ]"""),
            ),
        )
    }

    @Test
    fun `returns null for null steps`() {
        assertNull(AudioBlockExtractor.find(null))
    }

    @Test
    fun `skips an audio block with blank data and takes the next real one`() {
        val block = AudioBlockExtractor.find(
            steps("""[ { "type": "audio", "data": "" }, { "type": "audio", "data": "BA==" } ]"""),
        )
        assertEquals("BA==", block?.data)
    }
}
