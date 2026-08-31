package com.audionovel.app.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCleanerTest {

    private val cleaner = TextCleaner()

    @Test
    fun `drops lines that are only page numbers`() {
        val cleaned = cleaner.clean(Fixtures.messy)
        val pageNumberLine = Regex("""^\s*[-–—]?\s*\d{1,4}\s*[-–—]?\s*$""")
        val offenders = cleaned.lines().filter { pageNumberLine.matches(it) }
        assertEquals("page-number-only lines should be gone: $offenders", emptyList<String>(), offenders)
    }

    @Test
    fun `rejoins hyphen-broken line ends`() {
        val cleaned = cleaner.clean(Fixtures.messy)
        assertFalse("no word should still be split across a line end", cleaned.contains("-\n"))
        // The fixture breaks these words across lines: har-bour, light-house,
        // in-creased, morn-ing, settle-ment.
        listOf("harbour", "lighthouse", "increased", "morning", "settlement").forEach {
            assertTrue("expected rejoined word '$it'", cleaned.contains(it))
        }
        assertFalse(cleaned.contains("har- "))
        assertFalse(cleaned.contains("morn- "))
    }

    @Test
    fun `removes the running header and footer that repeat on every page`() {
        val raw = Fixtures.messy
        val header = "The Northern Coast — A Survey"
        val footer = "Printed for the Harrow Antiquarian Society"
        assertTrue(raw.split(header).size - 1 >= 3)
        assertTrue(raw.split(footer).size - 1 >= 3)

        val cleaned = cleaner.clean(raw)
        assertEquals("running header should be stripped", 0, cleaned.split(header).size - 1)
        assertEquals("running footer should be stripped", 0, cleaned.split(footer).size - 1)
    }

    @Test
    fun `keeps the body prose intact`() {
        val cleaned = cleaner.clean(Fixtures.messy)
        assertTrue(cleaned.contains("The village of Harrow Cove occupies a shallow inlet"))
        assertTrue(cleaned.contains("managed retreat, house by house"))
    }

    @Test
    fun `normalises line endings and collapses blank runs to a single blank line`() {
        val cleaned = cleaner.clean("A\r\n\r\n\r\n\r\nB\n\n\n\nC")
        assertFalse(cleaned.contains("\r"))
        assertFalse(cleaned.contains("\n\n\n"))
        assertEquals("A\n\nB\n\nC", cleaned)
    }

    @Test
    fun `unwraps hard-wrapped lines inside a paragraph`() {
        val cleaned = cleaner.clean("one two\nthree four\nfive six\n\nnext para")
        assertEquals("one two three four five six\n\nnext para", cleaned)
    }

    @Test
    fun `leaves arabic text and its diacritics untouched`() {
        val arabic = "قَالَ الرَّجُلُ: «لَنْ أَذْهَبَ.»\n\nثُمَّ صَمَتَ طَوِيلاً."
        val cleaned = cleaner.clean(arabic)
        assertTrue(cleaned.contains("قَالَ"))
        assertTrue(cleaned.contains("الرَّجُلُ"))
        assertTrue(cleaned.contains("«لَنْ أَذْهَبَ.»"))
    }
}
