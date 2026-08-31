package com.audionovel.app.domain.text

import com.audionovel.app.domain.model.Chapter
import com.audionovel.app.domain.model.SourceType
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import javax.inject.Inject

/**
 * Runs the whole text pipeline: import → clean → chapterise → chunk → [ImportResult].
 *
 * Pure Kotlin. File *bytes* come in from a caller (an Android SAF `Uri` shim lands
 * with the Import screen in M5); nothing here touches the Android framework.
 */
class TextImporter @Inject constructor(
    private val cleaner: TextCleaner,
    private val chapteriser: Chapteriser,
    private val chunker: Chunker,
    private val epubParser: EpubParser,
) {

    fun importText(raw: String, source: SourceType = SourceType.PASTE): ImportResult {
        val cleaned = cleaner.clean(raw)
        val language = detectLanguage(cleaned)
        val chapters = chapteriser.chapterise(cleaned).map { it.toChapter(language) }
        return ImportResult(source, language.tag, chapters, chapters.sumOf { it.wordCount })
    }

    fun importTxt(bytes: ByteArray): ImportResult = importText(decodeText(bytes), SourceType.TXT)

    fun importEpub(bytes: ByteArray): ImportResult {
        val raw = epubParser.parse(bytes)
        val language = detectLanguage(raw.joinToString("\n") { it.body })
        val chapters = raw.map { chapter ->
            RawChapter(chapter.index, chapter.title, cleaner.clean(chapter.body)).toChapter(language)
        }
        return ImportResult(SourceType.EPUB, language.tag, chapters, chapters.sumOf { it.wordCount })
    }

    private fun RawChapter.toChapter(language: TextLanguage): Chapter =
        Chapter(index = index, title = title, chunks = chunker.chunk(body, language))

    /** BOM-aware charset sniff: UTF-8/16 BOM, else strict UTF-8, else Latin-1. */
    private fun decodeText(bytes: ByteArray): String {
        fun startsWith(vararg prefix: Int): Boolean =
            bytes.size >= prefix.size && prefix.withIndex().all { (i, b) -> bytes[i].toInt() and 0xFF == b }

        return when {
            startsWith(0xEF, 0xBB, 0xBF) ->
                String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
            startsWith(0xFF, 0xFE) ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            startsWith(0xFE, 0xFF) ->
                String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            else -> runCatching {
                StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrElse { e ->
                if (e is CharacterCodingException) String(bytes, StandardCharsets.ISO_8859_1)
                else throw e
            }
        }
    }

    companion object {
        /** For tests and non-DI callers. */
        fun create(): TextImporter =
            TextImporter(TextCleaner(), Chapteriser(), Chunker(), EpubParser())
    }
}
