package com.audionovel.app.domain.text

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Test-only helpers: load the bundled text fixtures from `src/test/resources/fixtures`
 * and synthesise a minimal EPUB in memory so the parser has something to chew on
 * without committing a binary blob to the repo.
 */
internal object Fixtures {

    fun text(name: String): String = bytes(name).toString(Charsets.UTF_8)

    fun bytes(name: String): ByteArray =
        requireNotNull(Fixtures::class.java.getResourceAsStream("/fixtures/$name")) {
            "missing test fixture: /fixtures/$name"
        }.use { it.readBytes() }

    val english: String get() = text("english_excerpt.txt")
    val arabic: String get() = text("arabic_excerpt.txt")
    val messy: String get() = text("messy_excerpt.txt")

    /** Collapse every whitespace run to a single space and trim — for order/content comparisons. */
    fun flattenWhitespace(s: String): String = s.replace(Regex("\\s+"), " ").trim()

    /**
     * A valid-enough EPUB (OCF zip): `mimetype`, `META-INF/container.xml`,
     * `OEBPS/content.opf`, and one XHTML per chapter.
     *
     * [manifestOrder] and [spineOrder] index into [chapters]; giving them different
     * orders proves the parser follows the **spine**, not the manifest.
     */
    fun minimalEpub(
        chapters: List<Pair<String, String>>,
        manifestOrder: List<Int> = chapters.indices.toList(),
        spineOrder: List<Int> = chapters.indices.toList(),
    ): ByteArray {
        val hrefs = chapters.indices.map { "ch${it + 1}.xhtml" }
        val docs = chapters.mapIndexed { i, (title, body) ->
            val paras = body.split("\n\n").joinToString("\n") { "  <p>${it.trim()}</p>" }
            hrefs[i] to """
                |<?xml version="1.0" encoding="utf-8"?>
                |<html xmlns="http://www.w3.org/1999/xhtml">
                |<head><title>$title</title></head>
                |<body>
                |  <h1>$title</h1>
                |$paras
                |</body>
                |</html>
            """.trimMargin()
        }
        val manifest = manifestOrder.joinToString("\n") { i ->
            """    <item id="c$i" href="${hrefs[i]}" media-type="application/xhtml+xml"/>"""
        }
        val spine = spineOrder.joinToString("\n") { i -> """    <itemref idref="c$i"/>""" }
        val opf = """
            |<?xml version="1.0" encoding="utf-8"?>
            |<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="bookid">
            |  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            |    <dc:title>Test Book</dc:title>
            |    <dc:language>en</dc:language>
            |  </metadata>
            |  <manifest>
            |$manifest
            |  </manifest>
            |  <spine>
            |$spine
            |  </spine>
            |</package>
        """.trimMargin()
        val container = """
            |<?xml version="1.0" encoding="utf-8"?>
            |<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
            |  <rootfiles>
            |    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
            |  </rootfiles>
            |</container>
        """.trimMargin()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun entry(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("mimetype", "application/epub+zip")
            entry("META-INF/container.xml", container)
            entry("OEBPS/content.opf", opf)
            docs.forEach { (href, xhtml) -> entry("OEBPS/$href", xhtml) }
        }
        return out.toByteArray()
    }
}
