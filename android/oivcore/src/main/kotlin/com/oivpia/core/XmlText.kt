package com.oivpia.core

import org.w3c.dom.Document
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import java.io.File
import java.io.IOException
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Tolerant XML entry point for package manifests.
 *
 * Real-world .oiv/.oivs files are frequently saved with a UTF-8 BOM, a UTF-16
 * BOM, stray leading whitespace before the XML declaration, or even a few junk
 * bytes. A stock [DocumentBuilderFactory] rejects all of those with
 * "Content is not allowed in prolog", which is the error users see when they
 * import such a package. This helper normalises the text first and then reports
 * a concise, file-aware message if the XML is genuinely broken.
 */
object XmlText {

    fun parse(file: File): Document = parse(file, file.name)

    fun parse(file: File, label: String): Document {
        val raw = try {
            file.readBytes()
        } catch (t: Throwable) {
            throw IOException("Cannot read $label: ${t.message}", t)
        }
        val text = clean(decode(raw))
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isIgnoringComments = true
            isExpandEntityReferences = false
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
            runCatching { setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "") }
            runCatching {
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            }
        }
        try {
            return parseText(factory, text)
        } catch (first: Throwable) {
            // Second chance for the two most common authoring mistakes in real
            // packages: raw '&' characters and stray control bytes.
            val repaired = repair(text)
            if (repaired != text) {
                runCatching { return parseText(factory, repaired) }
            }
            val t = first
            val sax = generateSequence(t as Throwable?) { it.cause }
                .filterIsInstance<SAXParseException>()
                .firstOrNull()
            val where = if (sax != null) " at line ${sax.lineNumber}, column ${sax.columnNumber}" else ""
            throw IOException(
                "Malformed XML in $label$where: ${sax?.message ?: t.message ?: t::class.simpleName}",
                t,
            )
        }
    }

    private fun parseText(factory: DocumentBuilderFactory, text: String): Document =
        factory.newDocumentBuilder().parse(InputSource(StringReader(text)))

    private val invalidXmlChars = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")
    private val bareAmpersand = Regex("&(?!(?:#[0-9]+|#x[0-9A-Fa-f]+|[A-Za-z][A-Za-z0-9_.:-]*);)")

    private fun repair(text: String): String =
        invalidXmlChars.replace(text, "").replace(bareAmpersand, "&amp;")

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) 3 else 0
        // UTF-16 without a BOM: XML starts with '<' (0x3C 0x00 or 0x00 0x3C).
        val head = minOf(bytes.size, 64)
        val evenNuls = (offset until head).count { bytes[it] == 0.toByte() }
        if (evenNuls > 2) {
            val le = (offset until head - 1).count { bytes[it + 1] == 0.toByte() }
            val be = (offset until head - 1).count { bytes[it] == 0.toByte() }
            return if (le >= be) String(bytes, offset, bytes.size - offset, Charsets.UTF_16LE)
            else String(bytes, offset, bytes.size - offset, Charsets.UTF_16BE)
        }
        return String(bytes, offset, bytes.size - offset, Charsets.UTF_8)
    }

    private fun clean(source: String): String {
        var s = source.removePrefix("\uFEFF").removePrefix("\u00EF\u00BB\u00BF")
        // The declaration is only legal at the very start of the document.
        val declaration = s.indexOf("<?xml")
        if (declaration > 0 && s.substring(0, declaration).isBlank()) {
            s = s.substring(declaration)
        }
        val trimmed = s.trimStart()
        if (!trimmed.startsWith("<")) {
            val firstTag = trimmed.indexOf('<')
            if (firstTag > 0) s = trimmed.substring(firstTag)
        }
        return s.trimStart()
    }
}
