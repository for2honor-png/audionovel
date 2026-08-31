package com.audionovel.app.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubParserTest {

    private val parser = EpubParser()

    @Test
    fun `reads spine documents in order and strips xhtml to plain text`() {
        val epub = Fixtures.minimalEpub(
            chapters = listOf(
                "Chapter One" to "Alpha one. Alpha two.",
                "Chapter Two" to "Beta one. Beta two.",
            ),
        )
        val chapters = parser.parse(epub)

        assertEquals(2, chapters.size)
        assertEquals(listOf("Chapter One", "Chapter Two"), chapters.map { it.title.trim() })
        assertEquals(listOf(0, 1), chapters.map { it.index })

        val body = chapters[0].body
        assertTrue(body.contains("Alpha one."))
        assertFalse("tags must be gone", body.contains("<"))
        assertFalse(body.contains("&lt;"))
    }

    @Test
    fun `follows the spine, not the manifest order`() {
        val epub = Fixtures.minimalEpub(
            chapters = listOf(
                "A" to "Content of A.",
                "B" to "Content of B.",
                "C" to "Content of C.",
            ),
            manifestOrder = listOf(2, 0, 1),
            spineOrder = listOf(1, 2, 0),
        )
        val chapters = parser.parse(epub)
        assertEquals(listOf("B", "C", "A"), chapters.map { it.title.trim() })
    }

    @Test
    fun `paragraph structure is preserved as blank-line breaks`() {
        val epub = Fixtures.minimalEpub(
            chapters = listOf("Solo" to "First paragraph here.\n\nSecond paragraph here."),
        )
        val body = parser.parse(epub).single().body
        assertTrue(body.contains("First paragraph here."))
        assertTrue(body.contains("Second paragraph here."))
        assertTrue("paragraphs should stay separated", body.contains("\n\n"))
    }
}
