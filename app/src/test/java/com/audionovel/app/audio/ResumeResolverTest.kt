package com.audionovel.app.audio

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The resume-target logic behind AT4 — kept framework-free so it verifies on the JVM.
 */
class ResumeResolverTest {

    private val chapterIds = listOf(10L, 11L, 12L, 13L)

    @Test
    fun `no saved progress starts at the beginning`() {
        assertEquals(
            ResumeTarget(0, 0),
            ResumeResolver.resolve(chapterIds, savedChapterId = null, savedPositionMs = 5_000),
        )
    }

    @Test
    fun `a saved chapter resumes at its index and position`() {
        assertEquals(
            ResumeTarget(2, 42_000),
            ResumeResolver.resolve(chapterIds, savedChapterId = 12L, savedPositionMs = 42_000),
        )
    }

    @Test
    fun `first chapter resumes at index 0`() {
        assertEquals(
            ResumeTarget(0, 1_500),
            ResumeResolver.resolve(chapterIds, savedChapterId = 10L, savedPositionMs = 1_500),
        )
    }

    @Test
    fun `a saved chapter no longer in the playlist falls back to the start`() {
        assertEquals(
            ResumeTarget(0, 0),
            ResumeResolver.resolve(chapterIds, savedChapterId = 999L, savedPositionMs = 30_000),
        )
    }

    @Test
    fun `a negative saved position is clamped to zero`() {
        assertEquals(
            ResumeTarget(1, 0),
            ResumeResolver.resolve(chapterIds, savedChapterId = 11L, savedPositionMs = -1),
        )
    }

    @Test
    fun `an empty playlist falls back to the start`() {
        assertEquals(
            ResumeTarget(0, 0),
            ResumeResolver.resolve(emptyList(), savedChapterId = 11L, savedPositionMs = 10_000),
        )
    }
}
