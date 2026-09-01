package com.audionovel.app.domain.text

import javax.inject.Inject

/**
 * Normalises raw imported text into clean prose: consistent line endings, one blank
 * line between paragraphs, no hard-wrapped lines, no scanning artefacts (page
 * numbers, running headers/footers, hyphen-broken words).
 *
 * Pure Kotlin — no Android imports — so it runs under `./gradlew test`.
 */
class TextCleaner @Inject constructor() {

    private val pageNumberLine = Regex("""^\s*[-–—]?\s*\d{1,4}\s*[-–—]?\s*$""")

    fun clean(raw: String): String {
        if (raw.isBlank()) return ""

        // 1. Line endings, BOM, trailing whitespace per line.
        var lines = raw
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.trimEnd() }

        // 2. Drop lines that are only a page number.
        val pageNumberCount = lines.count { pageNumberLine.matches(it) }
        lines = lines.filterNot { pageNumberLine.matches(it) }

        // 3. Drop running headers/footers: short lines that repeat far more often
        //    than any real paragraph would, and aren't chapter headings.
        val trimmedCounts = lines.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
        val blankBlocks = "\n${lines.joinToString("\n")}".split(Regex("\\n{2,}")).size
        val repeatThreshold = maxOf(3, if (pageNumberCount > 0) pageNumberCount / 2 else blankBlocks / 3)
        lines = lines.filterNot { line ->
            val t = line.trim()
            t.isNotEmpty() &&
                t.length <= 60 &&
                (trimmedCounts[t] ?: 0) >= repeatThreshold &&
                !isHeadingLine(t)
        }

        // 4. Re-flow: split into paragraphs on blank-line runs, then within each
        //    paragraph rejoin hyphen-broken words and unwrap hard line breaks.
        return lines.joinToString("\n")
            .split(Regex("\\n[ \\t]*\\n"))
            .map { unwrapParagraph(it) }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }

    private fun unwrapParagraph(block: String): String {
        val sb = StringBuilder()
        for (line in block.split('\n').map { it.trim() }.filter { it.isNotEmpty() }) {
            if (sb.isEmpty()) {
                sb.append(line)
                continue
            }
            val hyphenBroken = sb.last() == '-' &&
                sb.length >= 2 && sb[sb.length - 2].isLetter() &&
                line.first().isLetter() && !line.first().isUpperCase()
            if (hyphenBroken) {
                sb.setLength(sb.length - 1) // drop the hyphen, join with no space
                sb.append(line)
            } else {
                sb.append(' ').append(line)
            }
        }
        return sb.toString().replace(Regex("[ \\t]+"), " ")
    }
}
