package com.audionovel.app.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapteriserTest {

    private val cleaner = TextCleaner()
    private val chapteriser = Chapteriser()

    @Test
    fun `arabic fixture splits on الفصل headings into three chapters`() {
        val chapters = chapteriser.chapterise(cleaner.clean(Fixtures.arabic))
        assertEquals(3, chapters.size)
        chapters.forEach { assertTrue("title='${it.title}'", it.title.trim().startsWith("الفصل")) }
        assertEquals(listOf(0, 1, 2), chapters.map { it.index })
        // no heading text leaks into the body
        assertTrue(chapters[0].body.isNotBlank())
        assertTrue(chapters.none { it.body.trimStart().startsWith("الفصل") })
    }

    /**
     * A scraped Arabic source (device book 4): a bodiless `الفصل …` header line
     * sits between the front matter and the first real chapter. It must not become
     * a zero-chunk chapter — that stranded the book at `FAILED` forever.
     */
    private val arabicJunkHeader = """
        رواياتعرب

        الفصل 1 حقوق موقع عالم الروايات افخم واسرع واكبر موقع عربي حاليا

        الفصل الأول: قرمزي

        كانت المدينةُ هادئةً في ذلك الصباحِ الباكر، ولم يكن في الشوارعِ سوى بائعِ الخبزِ وقطةٍ نائمةٍ على عتبة.

        مشى الرجلُ ببطءٍ نحوَ الميدانِ وهو يفكّرُ في الرسالةِ التي وصلَتهُ بالأمس، لا يدري أيفرحُ بها أم يخاف.
    """.trimIndent()

    @Test
    fun `an arabic heading with no body before the first real chapter is dropped`() {
        val chapters = chapteriser.chapterise(cleaner.clean(arabicJunkHeader))

        assertEquals(2, chapters.size)
        assertEquals(listOf(0, 1), chapters.map { it.index })
        chapters.forEach { assertTrue("blank body for '${it.title}'", it.body.isNotBlank()) }
        assertTrue("real chapter kept its heading", chapters.any { it.title.trim() == "الفصل الأول: قرمزي" })
        assertTrue("real chapter kept its body", chapters.last().body.contains("بائع"))
        assertTrue("junk header removed", chapters.none { it.title.contains("عالم الروايات") })
    }

    @Test
    fun `a trailing heading with no body is dropped`() {
        val text = """
            Chapter 1

            The one real chapter, with a couple of sentences of prose to narrate.

            Chapter 2
        """.trimIndent()
        val chapters = chapteriser.chapterise(text)
        assertEquals(1, chapters.size)
        assertEquals("Chapter 1", chapters[0].title.trim())
    }

    @Test
    fun `english fixture with a single Chapter heading is one chapter`() {
        val chapters = chapteriser.chapterise(cleaner.clean(Fixtures.english))
        assertEquals(1, chapters.size)
        assertEquals("Chapter One", chapters[0].title.trim())
        assertTrue(chapters[0].body.contains("Harrow Cove"))
    }

    @Test
    fun `detects numbered Chapter headings`() {
        val text = """
            Chapter 1

            The first part begins here and runs on for a while.

            Chapter 2

            The second part continues the story to its end.
        """.trimIndent()
        val chapters = chapteriser.chapterise(text)
        assertEquals(2, chapters.size)
        assertEquals(listOf("Chapter 1", "Chapter 2"), chapters.map { it.title.trim() })
    }

    @Test
    fun `detects standalone roman numeral headings`() {
        val text = """
            I.

            Alpha alpha alpha alpha.

            II.

            Beta beta beta beta.

            III.

            Gamma gamma gamma gamma.
        """.trimIndent()
        val chapters = chapteriser.chapterise(text)
        assertEquals(3, chapters.size)
        assertEquals(listOf("I.", "II.", "III."), chapters.map { it.title.trim() })
    }

    @Test
    fun `detects all-caps headings but is not fooled by arabic short lines`() {
        val english = """
            THE BEGINNING

            Something happens in the beginning of things.

            THE MIDDLE

            Something else happens later on in the middle.
        """.trimIndent()
        assertEquals(2, chapteriser.chapterise(english).size)

        // Arabic has no letter case: a short Arabic line must NOT be taken for an
        // all-caps heading.
        val arabic = """
            هذا سطر قصير.

            وهذا سطر قصير آخر يكمل الكلام.
        """.trimIndent()
        assertEquals(1, chapteriser.chapterise(arabic).size)
    }

    @Test
    fun `falls back to fixed segments when there are no headings`() {
        val paragraph = "This is a filler sentence that carries a small, fixed number of words. "
            .repeat(12).trim() // ~120 words per paragraph
        val long = (1..80).joinToString("\n\n") { paragraph } // ~9,600 words, no headings
        val chapters = chapteriser.chapterise(long)
        assertTrue("expected multiple fallback segments, got ${chapters.size}", chapters.size >= 2)
        chapters.forEach { assertTrue(it.title.trim().startsWith("Section")) }
        // nothing dropped: the segments together still hold every paragraph
        val rejoined = Fixtures.flattenWhitespace(chapters.joinToString(" ") { it.body })
        assertEquals(Fixtures.flattenWhitespace(long), rejoined)
    }

    @Test
    fun `short heading-less text stays a single section`() {
        val short = "A short note. It has only a couple of sentences and no headings at all."
        assertEquals(1, chapteriser.chapterise(short).size)
    }
}
