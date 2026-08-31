package com.audionovel.app.domain.text

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Reads an EPUB (a zip) into ordered [RawChapter]s:
 * `META-INF/container.xml` → OPF path → spine order → resolve each spine item to an
 * XHTML document → strip tags to plain text, keeping paragraph breaks.
 *
 * Pure JVM (`java.util.zip`, `javax.xml.parsers`) — no Android dependency, so it
 * runs under `./gradlew test`.
 */
class EpubParser @Inject constructor() {

    fun parse(bytes: ByteArray): List<RawChapter> {
        val entries = readZip(bytes)

        val containerXml = entries["META-INF/container.xml"]
            ?: error("EPUB: missing META-INF/container.xml")
        val opfPath = firstElement(parseXml(containerXml), "rootfile")
            ?.getAttribute("full-path")
            ?.takeIf { it.isNotBlank() }
            ?: error("EPUB: no rootfile in container.xml")

        val opf = parseXml(entries[opfPath] ?: error("EPUB: missing OPF at $opfPath"))
        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
            .let { if (it.isEmpty()) "" else "$it/" }

        val hrefById = elements(opf, "item").associate {
            it.getAttribute("id") to it.getAttribute("href")
        }
        val spine = elements(opf, "itemref").map { it.getAttribute("idref") }

        return spine.mapIndexedNotNull { index, id ->
            val href = hrefById[id]?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val docBytes = entries[normalisePath(opfDir + href)] ?: return@mapIndexedNotNull null
            val (title, body) = xhtmlToText(docBytes.toString(Charsets.UTF_8))
            RawChapter(index, title.ifBlank { "Section ${index + 1}" }, body)
        }
    }

    // ---- zip ----------------------------------------------------------------

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) entries[normalisePath(entry.name)] = zip.readBytes()
                zip.closeEntry()
            }
        }
        return entries
    }

    private fun normalisePath(path: String): String {
        val parts = ArrayDeque<String>()
        for (part in path.replace('\\', '/').split('/')) {
            when (part) {
                "", "." -> {}
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(part)
            }
        }
        return parts.joinToString("/")
    }

    // ---- xml --------------------------------------------------------------

    private fun parseXml(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            setFeatureQuietly("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            setFeatureQuietly("http://xml.org/sax/features/external-general-entities", false)
            setFeatureQuietly("http://xml.org/sax/features/external-parameter-entities", false)
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }

    private fun DocumentBuilderFactory.setFeatureQuietly(name: String, value: Boolean) {
        runCatching { setFeature(name, value) }
    }

    private fun elements(doc: Document, tag: String): List<Element> {
        val list = doc.getElementsByTagName(tag)
        return (0 until list.length).mapNotNull { list.item(it) as? Element }
    }

    private fun firstElement(doc: Document, tag: String): Element? = elements(doc, tag).firstOrNull()

    /** Returns (title, body). Title = first heading in the document, else <title>. */
    private fun xhtmlToText(xhtml: String): Pair<String, String> {
        val doc = runCatching { parseXml(xhtml.toByteArray(Charsets.UTF_8)) }.getOrNull()
            ?: return "" to stripTagsWithRegex(xhtml)

        val title = (1..6).firstNotNullOfOrNull { level ->
            elements(doc, "h$level").firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
        } ?: elements(doc, "title").firstOrNull()?.textContent?.trim().orEmpty()

        val sb = StringBuilder()
        appendText(doc.documentElement, sb)
        var body = sb.toString()
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        // The heading is carried as the title; don't repeat it at the top of the body.
        if (title.isNotEmpty() && body.startsWith(title)) {
            body = body.removePrefix(title).trim()
        }
        return title to body
    }

    private val blockTags = setOf(
        "p", "div", "br", "li", "tr", "blockquote", "section", "article",
        "h1", "h2", "h3", "h4", "h5", "h6", "figcaption", "pre",
    )

    private fun appendText(node: Node, sb: StringBuilder) {
        when (node.nodeType) {
            Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> sb.append(node.nodeValue)
            Node.ELEMENT_NODE -> {
                val tag = node.nodeName.lowercase()
                if (tag == "head" || tag == "script" || tag == "style") return
                val block = tag in blockTags
                if (block) sb.append('\n')
                var child = node.firstChild
                while (child != null) {
                    appendText(child, sb)
                    child = child.nextSibling
                }
                if (block) sb.append(if (tag == "br") "\n" else "\n\n")
            }
        }
    }

    private fun stripTagsWithRegex(html: String): String =
        html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)</(p|div|br|li|h[1-6])\\s*>"), "\n\n")
            .replace(Regex("<[^>]+>"), "")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
}
