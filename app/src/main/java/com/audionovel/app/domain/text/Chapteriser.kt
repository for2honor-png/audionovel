package com.audionovel.app.domain.text

import javax.inject.Inject

/**
 * Splits cleaned text into [RawChapter]s.
 *
 * Priority: explicit headings (`Chapter N`, standalone Roman numerals, ALL-CAPS
 * titles, `الفصل` / `الباب`). If there are none, fall back to fixed segments of
 * roughly 20 minutes of narration each so a long unstructured book is still
 * navigable. Pure Kotlin.
 *
 * A heading with **no body** after it — two heading lines in a row, or a heading
 * at the very end — produces no [RawChapter]: there is nothing to narrate, and a
 * bodiless chapter chunks to zero and would otherwise strand a book at `FAILED`
 * forever (seen on a scraped Arabic source).
 */
class Chapteriser @Inject constructor() {

    fun chapterise(cleanText: String): List<RawChapter> {
        val text = cleanText.trim()
        if (text.isEmpty()) return emptyList()

        val lines = text.split('\n')
        val headingLines = lines.indices.filter { isHeadingLine(lines[it]) }
        if (headingLines.isEmpty()) return fallbackSegments(text)

        val chapters = mutableListOf<RawChapter>()

        // Text before the first heading, if any, is its own front-matter chapter.
        val preamble = lines.subList(0, headingLines.first()).joinToString("\n").trim()
        if (preamble.isNotEmpty()) {
            chapters += RawChapter(chapters.size, titleFrom(preamble), preamble)
        }

        headingLines.forEachIndexed { i, start ->
            val end = headingLines.getOrElse(i + 1) { lines.size }
            val body = lines.subList(start + 1, end).joinToString("\n").trim()
            // Drop a heading with nothing after it — indices stay contiguous because
            // this only advances when a chapter is actually added.
            if (body.isNotEmpty()) {
                chapters += RawChapter(chapters.size, lines[start].trim(), body)
            }
        }

        // Every heading was bodiless (headings-only document): keep it navigable.
        if (chapters.isEmpty()) return fallbackSegments(text)
        return chapters
    }

    /** No headings: split on paragraph boundaries into ~20-minute sections. */
    private fun fallbackSegments(text: String): List<RawChapter> {
        val target = detectLanguage(text).segmentTargetWords
        val paragraphs = paragraphsOf(text)
        if (countWords(text) <= target || paragraphs.size <= 1) {
            return listOf(RawChapter(0, "Section 1", text))
        }

        val out = mutableListOf<RawChapter>()
        val current = StringBuilder()
        var currentWords = 0
        for (paragraph in paragraphs) {
            val words = countWords(paragraph)
            if (current.isNotEmpty() && currentWords + words > target) {
                out += RawChapter(out.size, "Section ${out.size + 1}", current.toString().trim())
                current.setLength(0)
                currentWords = 0
            }
            if (current.isNotEmpty()) current.append("\n\n")
            current.append(paragraph)
            currentWords += words
        }
        if (current.isNotEmpty()) {
            out += RawChapter(out.size, "Section ${out.size + 1}", current.toString().trim())
        }
        return out
    }

    private fun titleFrom(body: String): String =
        body.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(60) ?: "Section 1"
}
