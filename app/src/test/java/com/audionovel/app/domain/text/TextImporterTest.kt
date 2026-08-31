package com.audionovel.app.domain.text

import com.audionovel.app.domain.model.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextImporterTest {

    private val importer = TextImporter.create()

    @Test
    fun `pasting the english excerpt yields one chapter of a few chunks`() {
        val result = importer.importText(Fixtures.english)

        assertEquals(SourceType.PASTE, result.sourceType)
        assertEquals(1, result.chapterCount)
        assertTrue("chunks=${result.chapters[0].chunks.size}", result.chapters[0].chunks.size in 3..7)
        // fixture is ~2,880 words; allow the pipeline's own tokeniser some slack
        assertTrue("wordCount=${result.wordCount}", result.wordCount in 2400..3300)
    }

    @Test
    fun `importing the english excerpt as a txt file detects a latin script`() {
        val result = importer.importTxt(Fixtures.bytes("english_excerpt.txt"))

        assertEquals(SourceType.TXT, result.sourceType)
        assertEquals("en", result.detectedLanguage)
        assertEquals(1, result.chapterCount)
    }

    @Test
    fun `importing the arabic excerpt as a txt file keeps three chapters and arabic script`() {
        val result = importer.importTxt(Fixtures.bytes("arabic_excerpt.txt"))

        assertEquals(SourceType.TXT, result.sourceType)
        assertEquals("ar", result.detectedLanguage)
        assertEquals(3, result.chapterCount)
        assertTrue("wordCount=${result.wordCount}", result.wordCount in 1500..2200)
        assertTrue(result.chapters.all { it.chunks.isNotEmpty() })
        // diacritics survive the whole pipeline
        assertTrue(result.chapters.any { ch -> ch.chunks.any { it.text.contains("الصَّحْرَاء") || it.text.contains("بِئْر") } })
    }

    @Test
    fun `a utf-8 BOM on a txt file is stripped, not treated as content`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val body = "Chapter 1\n\nA single quiet paragraph, and then the end.\n"
        val result = importer.importTxt(bom + body.toByteArray(Charsets.UTF_8))

        assertEquals(1, result.chapterCount)
        assertEquals("Chapter 1", result.chapters[0].title.trim())
        assertTrue(result.chapters[0].chunks.first().text.startsWith("A single quiet paragraph"))
    }

    @Test
    fun `importing an epub keeps spine order and reports EPUB as the source`() {
        val epub = Fixtures.minimalEpub(
            chapters = listOf(
                "Chapter One" to "The first chapter says alpha. It says alpha again.",
                "Chapter Two" to "The second chapter says beta. Beta once more.",
            ),
        )
        val result = importer.importEpub(epub)

        assertEquals(SourceType.EPUB, result.sourceType)
        assertEquals(2, result.chapterCount)
        assertEquals(listOf("Chapter One", "Chapter Two"), result.chapters.map { it.title.trim() })
        assertTrue(result.chapters[0].chunks.joinToString(" ") { it.text }.contains("alpha"))
    }
}
