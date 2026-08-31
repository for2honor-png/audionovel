package com.audionovel.app.domain.text

/**
 * Chapter-heading recognition, shared by [TextCleaner] (so a repeated heading is
 * never mistaken for a running header) and [Chapteriser].
 */

private val CHAPTER_HEADING = Regex(
    """^(chapter|chap\.?|part|book|section)\s+""" +
        """([0-9]{1,4}|[ivxlcdm]{1,7}|one|two|three|four|five|six|seven|eight|nine|ten|""" +
        """eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty)""" +
        """\b.*$""",
    RegexOption.IGNORE_CASE,
)

/** Standalone uppercase Roman numeral, optionally followed by a period: `I`, `II.`, `XIV.` */
private val ROMAN_HEADING = Regex("""^[IVXLCDM]{1,7}\.?$""")

/** Arabic chapter/part heading: الفصل / الباب, optionally followed by more words. */
private val ARABIC_HEADING = Regex("""^\s*(الفصل|الباب)(\s.*)?$""")

internal fun isHeadingLine(line: String): Boolean {
    val t = line.trim()
    if (t.isEmpty()) return false
    return CHAPTER_HEADING.matches(t) ||
        ROMAN_HEADING.matches(t) ||
        ARABIC_HEADING.matches(t) ||
        isAllCapsHeading(t)
}

/** An ALL-CAPS title line: only ASCII uppercase letters (so Arabic, which is
 *  caseless, never qualifies), at most a few words, and no sentence-final period. */
private fun isAllCapsHeading(t: String): Boolean {
    if (t.endsWith('.') || t.endsWith('!') || t.endsWith('?')) return false
    val letters = t.filter(Char::isLetter)
    if (letters.isEmpty() || letters.any { it !in 'A'..'Z' }) return false
    val words = t.split(Regex("\\s+")).filter { it.isNotEmpty() }
    return words.size in 1..7
}
