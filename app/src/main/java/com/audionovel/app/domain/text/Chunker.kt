package com.audionovel.app.domain.text

import com.audionovel.app.domain.model.Chunk
import javax.inject.Inject

/**
 * Splits a chapter body into [Chunk]s sized for ~3–4 minutes of audio.
 *
 * Two invariants hold **by construction**, and the unit tests assert them:
 *  - a chunk never ends mid-sentence — every chunk boundary falls on a sentence
 *    terminator (`.` `?` `!` `؟` `۔` `。`) or a paragraph break;
 *  - a line of dialogue is never split — a paragraph that opens with a quote mark
 *    or an em/en dash is one atomic, unsplittable segment.
 *
 * Pure Kotlin.
 */
class Chunker @Inject constructor() {

    fun chunk(body: String): List<Chunk> = chunk(body, detectLanguage(body))

    internal fun chunk(body: String, language: TextLanguage): List<Chunk> {
        val segments = segment(paragraphsOf(body))
        if (segments.isEmpty()) return emptyList()

        val texts = pack(segments, min = language.chunkMinWords, max = language.chunkMaxWords)
        return texts.mapIndexed { i, t -> Chunk(index = i, text = t, wordCount = countWords(t)) }
    }

    // ---- segmentation ---------------------------------------------------------

    private data class Segment(val text: String, val endsParagraph: Boolean)

    private fun segment(paragraphs: List<String>): List<Segment> {
        val out = mutableListOf<Segment>()
        for (paragraph in paragraphs) {
            if (isDialogueParagraph(paragraph)) {
                out += Segment(paragraph, endsParagraph = true) // atomic
                continue
            }
            val sentences = splitSentences(paragraph)
            if (sentences.isEmpty()) {
                out += Segment(paragraph, endsParagraph = true)
            } else {
                sentences.forEachIndexed { i, s ->
                    out += Segment(s, endsParagraph = i == sentences.lastIndex)
                }
            }
        }
        return out
    }

    // ---- packing ------------------------------------------------------------

    private fun pack(segments: List<Segment>, min: Int, max: Int): List<String> {
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        var currentWords = 0
        var prevEndedParagraph = false

        segments.forEachIndexed { i, segment ->
            val words = countWords(segment.text)

            // Close before an overflow so the boundary sits after the previous
            // segment (which ends on a terminator or a paragraph break).
            if (current.isNotEmpty() && currentWords + words > max) {
                chunks += current.toString().trim()
                current.setLength(0)
                currentWords = 0
            }

            if (current.isNotEmpty()) current.append(if (prevEndedParagraph) "\n\n" else " ")
            current.append(segment.text)
            currentWords += words
            prevEndedParagraph = segment.endsParagraph

            // Once big enough, prefer to break at a paragraph edge for a natural pause.
            val isLast = i == segments.lastIndex
            if (!isLast && segment.endsParagraph && currentWords >= min) {
                chunks += current.toString().trim()
                current.setLength(0)
                currentWords = 0
            }
        }
        if (current.isNotEmpty()) chunks += current.toString().trim()
        return chunks.filter { it.isNotBlank() }
    }
}
