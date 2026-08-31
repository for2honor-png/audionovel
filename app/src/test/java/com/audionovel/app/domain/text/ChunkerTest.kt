package com.audionovel.app.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkerTest {

    private val cleaner = TextCleaner()
    private val chapteriser = Chapteriser()
    private val chunker = Chunker()

    /** Sentence-final marks the brief requires a chunk to end on. */
    private val terminators = setOf('.', '?', '!', '؟', '۔', '。')

    /** Trailing marks allowed after a terminator (closing quotes / brackets). */
    private val closers = charArrayOf('"', '\'', '”', '’', '»', ')', ']', '”', '«')

    private val dialogueOpeners = charArrayOf(
        '"', '\'', '“', '”', '‘', '’', '«', '»', '„', '—', '–', '―',
    )

    private fun isDialogue(paragraph: String): Boolean {
        val c = paragraph.trimStart().firstOrNull() ?: return false
        return c in dialogueOpeners
    }

    private fun paragraphsOf(body: String): List<String> =
        body.split(Regex("\\n[ \\t]*\\n")).map { it.trim() }.filter { it.isNotEmpty() }

    // ---- English ----------------------------------------------------------------

    @Test
    fun `english chapter splits into a handful of well-sized chunks`() {
        val body = chapteriser.chapterise(cleaner.clean(Fixtures.english)).single().body
        val chunks = chunker.chunk(body)

        println("english chunks=${chunks.size} words=${chunks.map { it.wordCount }}")
        assertTrue("expected 3..7 chunks, got ${chunks.size}", chunks.size in 3..7)
        assertTrue(chunks.none { it.text.isBlank() })
        assertEquals(chunks.indices.toList(), chunks.map { it.index })
        chunks.forEach { assertTrue(it.wordCount > 0) }
        // no runaway chunk (allow generous headroom for one long atomic segment)
        assertTrue(chunks.all { it.wordCount <= 1000 })
    }

    @Test
    fun `english chunks lose no text and duplicate none`() {
        val body = chapteriser.chapterise(cleaner.clean(Fixtures.english)).single().body
        val chunks = chunker.chunk(body)
        val rejoined = Fixtures.flattenWhitespace(chunks.joinToString(" ") { it.text })
        assertEquals(Fixtures.flattenWhitespace(body), rejoined)
    }

    // ---- Arabic: the invariant the brief calls out explicitly ------------------

    @Test
    fun `every arabic chunk ends on a sentence terminator or a paragraph break`() {
        val chapters = chapteriser.chapterise(cleaner.clean(Fixtures.arabic))
        assertEquals(3, chapters.size)

        // Every prose paragraph in the fixture ends on a terminator, so a chunk that
        // ends at a paragraph break also ends on a terminator: one strict check covers
        // "ends at . ? ! ؟ … OR a paragraph break".
        chapters.forEach { chapter ->
            chunker.chunk(chapter.body).forEach { chunk ->
                val end = chunk.text.trimEnd().trimEnd(*closers)
                assertTrue(
                    "chunk ${chunk.index} of '${chapter.title}' ends mid-sentence: …'${end.takeLast(40)}'",
                    end.lastOrNull() in terminators,
                )
            }
        }
    }

    @Test
    fun `no arabic dialogue paragraph is split across chunks`() {
        val chapters = chapteriser.chapterise(cleaner.clean(Fixtures.arabic))
        chapters.forEach { chapter ->
            val chunks = chunker.chunk(chapter.body).map { Fixtures.flattenWhitespace(it.text) }
            val dialogue = paragraphsOf(chapter.body).filter { isDialogue(it) }.map { Fixtures.flattenWhitespace(it) }
            assertTrue("fixture chapter '${chapter.title}' should contain dialogue", dialogue.isNotEmpty())

            dialogue.forEach { line ->
                val holders = chunks.count { it.contains(line) }
                assertEquals("dialogue line must sit whole inside exactly one chunk: '$line'", 1, holders)
            }
        }
    }

    @Test
    fun `arabic chunks are contiguous and complete`() {
        val chapter = chapteriser.chapterise(cleaner.clean(Fixtures.arabic)).first()
        val chunks = chunker.chunk(chapter.body)
        assertTrue(chunks.none { it.text.isBlank() })
        assertEquals(
            Fixtures.flattenWhitespace(chapter.body),
            Fixtures.flattenWhitespace(chunks.joinToString(" ") { it.text }),
        )
    }

    // ---- Dialogue that would otherwise straddle a chunk boundary ---------------

    @Test
    fun `a long dialogue paragraph is never divided`() {
        val filler = ("The narration continues quietly for a time, unremarkable and even. ".repeat(9)).trim()
        val longSpeech = "\"" + ("You must understand what it cost us to stay here, " +
            "and what it will cost you to decide, ").repeat(30).trim().removeSuffix(",") + ".\""
        val body = listOf(filler, longSpeech, filler, filler).joinToString("\n\n")

        val chunks = chunker.chunk(body)
        val flatSpeech = Fixtures.flattenWhitespace(longSpeech)
        assertEquals(
            "the whole speech must land in one chunk",
            1,
            chunks.count { Fixtures.flattenWhitespace(it.text).contains(flatSpeech) },
        )
    }
}
