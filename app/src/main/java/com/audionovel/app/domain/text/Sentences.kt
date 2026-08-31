package com.audionovel.app.domain.text

/** Sentence splitting and dialogue detection, shared by the chunker and its tests. */

/** Sentence-final marks: `.` `?` `!` `؟` (Arabic) `۔` (Urdu) `。` (CJK). */
private val SENTENCE_END = charArrayOf('.', '?', '!', '؟', '۔', '。')

/** Marks that may trail a terminator and still belong to the same sentence. */
private val CLOSERS = charArrayOf('"', '\'', '”', '’', '»', ')', ']', '›')

/** A paragraph is dialogue if it opens with a quote mark or an em/en/horizontal-bar
 *  dash. A plain hyphen-minus does **not** count. */
private val DIALOGUE_OPENERS = charArrayOf(
    '"', '\'',
    '“', '”', '‘', '’', // “ ” ‘ ’
    '«', '»', '„', '‟', // « » „ ‟
    '—', '–', '―',           // — – ―
)

/** Abbreviations (and single-letter initials) whose period is not a sentence end. */
private val ABBREVIATIONS = setOf(
    "mr", "mrs", "ms", "dr", "prof", "st", "sr", "jr", "vs", "etc", "no", "vol",
    "fig", "al", "rev", "hon", "gen", "col", "sgt", "capt", "lt", "cmdr", "esq",
)

internal fun isDialogueParagraph(paragraph: String): Boolean {
    val first = paragraph.trimStart().firstOrNull() ?: return false
    return first in DIALOGUE_OPENERS
}

/**
 * Split a paragraph into sentences, each keeping its trailing terminator and any
 * closing quote. Every piece except possibly the last ends on a terminator, so a
 * chunk boundary placed between pieces never lands mid-sentence.
 */
internal fun splitSentences(paragraph: String): List<String> {
    val text = paragraph
    val n = text.length
    val out = mutableListOf<String>()
    var start = 0
    var i = 0
    while (i < n) {
        if (text[i] !in SENTENCE_END) {
            i++
            continue
        }
        var j = i + 1
        while (j < n && text[j] in SENTENCE_END) j++
        while (j < n && text[j] in CLOSERS) j++
        val atBoundary = j >= n || text[j].isWhitespace()
        val abbreviation = text[i] == '.' && precededByAbbreviation(text, i)
        if (atBoundary && !abbreviation) {
            out += text.substring(start, j).trim()
            while (j < n && text[j].isWhitespace()) j++
            start = j
            i = j
        } else {
            i = j
        }
    }
    if (start < n) {
        val tail = text.substring(start).trim()
        if (tail.isNotEmpty()) out += tail
    }
    return out.filter { it.isNotEmpty() }
}

private fun precededByAbbreviation(text: String, dot: Int): Boolean {
    var k = dot - 1
    while (k >= 0 && text[k].isLetter()) k--
    val token = text.substring(k + 1, dot)
    return when {
        token.isEmpty() -> false
        token.length == 1 -> true // initials such as "M. V."
        else -> token.lowercase() in ABBREVIATIONS
    }
}
