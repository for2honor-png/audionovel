package com.audionovel.app.data.local

import com.audionovel.app.domain.model.GenerationStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {

    private val converters = Converters()

    @Test
    fun `every status round-trips`() {
        GenerationStatus.entries.forEach { status ->
            assertEquals(status, converters.toStatus(converters.fromStatus(status)))
        }
    }

    @Test
    fun `the stored form is the enum name`() {
        assertEquals("GENERATING", converters.fromStatus(GenerationStatus.GENERATING))
        assertEquals(GenerationStatus.FAILED, converters.toStatus("FAILED"))
    }
}
