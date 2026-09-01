package com.audionovel.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSpeedsTest {

    @Test
    fun `clamp holds the brief's 0_75 to 2_0 range`() {
        assertEquals(0.75f, PlaybackSpeeds.clamp(0.1f))
        assertEquals(2.0f, PlaybackSpeeds.clamp(3.0f))
        assertEquals(1.25f, PlaybackSpeeds.clamp(1.25f))
    }

    @Test
    fun `every preset is inside the clamp range`() {
        PlaybackSpeeds.PRESETS.forEach { preset ->
            assertTrue("$preset out of range", preset in PlaybackSpeeds.MIN..PlaybackSpeeds.MAX)
            assertEquals(preset, PlaybackSpeeds.clamp(preset))
        }
    }

    @Test
    fun `the presets span the full range`() {
        assertEquals(PlaybackSpeeds.MIN, PlaybackSpeeds.PRESETS.first())
        assertEquals(PlaybackSpeeds.MAX, PlaybackSpeeds.PRESETS.last())
        assertTrue(PlaybackSpeeds.DEFAULT in PlaybackSpeeds.PRESETS)
    }
}
