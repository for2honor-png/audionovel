package com.audionovel.app.domain.text

/**
 * Coarse script bucket used only to size chunks and chapter-fallback segments, and
 * to produce a rough language tag for the UI. The text itself is never
 * transliterated and diacritics are never stripped — Gemini detects the real
 * language at call time and it is never sent explicitly.
 */
internal enum class TextLanguage(
    val tag: String,
    /** Lower bound before the chunker will happily end a chunk at a paragraph break. */
    val chunkMinWords: Int,
    /** Hard cap: adding another segment past this closes the chunk first. */
    val chunkMaxWords: Int,
    /** ~20 minutes of narration — the heading-less chapter fallback target. */
    val segmentTargetWords: Int,
) {
    // ~150 wpm narration: 450–600 words ≈ 3–4 min, 3000 ≈ 20 min.
    GENERIC(tag = "en", chunkMinWords = 450, chunkMaxWords = 600, segmentTargetWords = 3000),

    // Arabic reads slower aloud: 350–450 words ≈ 3–4 min, 2200 ≈ 20 min.
    ARABIC(tag = "ar", chunkMinWords = 350, chunkMaxWords = 450, segmentTargetWords = 2200),
}

private val ARABIC_LETTER = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF]")

/** ARABIC when Arabic-script letters dominate the letters present, else GENERIC. */
internal fun detectLanguage(text: String): TextLanguage {
    var arabic = 0
    var letters = 0
    for (ch in text) {
        if (!ch.isLetter()) continue
        letters++
        if (ARABIC_LETTER.matches(ch.toString())) arabic++
    }
    return if (letters > 0 && arabic.toDouble() / letters > 0.30) TextLanguage.ARABIC else TextLanguage.GENERIC
}

/** Whitespace-delimited token count. */
internal fun countWords(text: String): Int =
    text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

/** Split a body into paragraphs on blank-line runs, trimmed, non-empty. */
internal fun paragraphsOf(body: String): List<String> =
    body.split(Regex("\\n[ \\t]*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
