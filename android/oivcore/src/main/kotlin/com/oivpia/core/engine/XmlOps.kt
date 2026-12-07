package com.oivpia.core.engine

import com.oivpia.core.model.OivInsertOperation
import com.oivpia.core.model.OivReplaceOperation
import com.oivpia.core.model.OivTextAddOperation
import com.oivpia.core.model.OivTextDeleteOperation
import com.oivpia.core.model.OivXmlAddOperation
import com.oivpia.core.model.OivXmlRemoveOperation
import com.oivpia.core.model.OivXmlReplaceOperation
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import javax.xml.transform.TransformerFactory
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList

/** Text and XML edit routines ported from OivInstaller.cs. */
internal object OivEdits {
    fun trimBom(s: String): String = s.removePrefix("\uFEFF")

    private val newline = "\n" // Java/Environment.lineSeparator() on Android is "\n"

    // ------------------------------------------------------------------ text

    fun applyInsert(content: String, op: OivInsertOperation, log: (String) -> Unit): String {
        val insertContent = op.content.trim()
        if (content.contains(insertContent)) {
            log("  Skipping insert (already exists): ${preview(insertContent)}")
            return content
        }
        val pattern = if (op.condition.equals("Mask", ignoreCase = true)) {
            Regex.escape(op.linePattern).replace("\\*", ".*")
        } else {
            Regex.escape(op.linePattern)
        }
        val lines = content.split("\r\n", "\n").toMutableList()
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
        var matched = false
        for (i in lines.indices) {
            if (!regex.containsMatchIn(lines[i])) continue
            matched = true
            if (op.where.equals("Before", ignoreCase = true)) {
                lines.add(i, op.content)
                log("  Inserted before line ${i + 1}: ${preview(insertContent)}")
            } else {
                lines.add(i + 1, op.content)
                log("  Inserted after line ${i + 1}: ${preview(insertContent)}")
            }
            break
        }
        if (!matched) log("  WARNING: No match found for pattern: ${op.linePattern}")
        return lines.joinToString("\r\n")
    }

    fun applyReplace(content: String, op: OivReplaceOperation, log: (String) -> Unit): String {
        val lines = content.split("\r\n", "\r", "\n").toMutableList()
        var modified = false
        for (i in lines.indices) {
            if (!matches(lines[i], op.condition, op.linePattern)) continue
            lines[i] = op.content
            modified = true
        }
        if (!modified) log("    WARNING: No match found for replace: ${op.linePattern} (${op.condition})")
        return lines.joinToString(newline)
    }

    fun applyTextDelete(content: String, op: OivTextDeleteOperation, log: (String) -> Unit): String {
        val lines = content.split("\r\n", "\r", "\n").toMutableList()
        var modified = false
        for (i in lines.indices.reversed()) {
            if (!matches(lines[i], op.condition, op.content)) continue
            lines.removeAt(i)
            modified = true
        }
        if (!modified) log("    WARNING: No match found for delete: ${op.content} (${op.condition})")
        return lines.joinToString(newline)
    }

    fun applyAdd(content: String, op: OivTextAddOperation): String = content + newline + op.content

    private fun matches(line: String, condition: String, pattern: String): Boolean {
        if (condition.equals("Mask", ignoreCase = true)) {
            return runCatching {
                Regex("^" + Regex.escape(pattern).replace("\\*", ".*").replace("\\?", ".") + "$", RegexOption.IGNORE_CASE)
                    .containsMatchIn(line)
            }.getOrElse { line.equals(pattern, ignoreCase = true) }
        }
        if (condition.equals("Equal", ignoreCase = true)) return line.equals(pattern, ignoreCase = true)
        if (condition.equals("StartWith", ignoreCase = true)) return line.trim().startsWith(pattern, ignoreCase = true)
        if (condition.equals("EndWith", ignoreCase = true)) return line.trim().endsWith(pattern, ignoreCase = true)
        if (condition.equals("Contains", ignoreCase = true)) return line.indexOf(pattern, ignoreCase = true) >= 0
        return false
    }

    private fun preview(s: String) = s.take(50) + if (s.length > 50) "..." else ""

    // ------------------------------------------------------------------- xml

    fun parseXml(text: String, preserveWhitespace: Boolean = true): Document {
        val factory = newFactory()
        val doc = factory.newDocumentBuilder().parse(InputSourceCompat(trimBom(text)))
        doc.normalizeDocument()
        return doc
    }

    private fun newFactory(): DocumentBuilderFactory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        runCatching { setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
        runCatching { setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "") }
        isExpandEntityReferences = false
    }

    private class InputSourceCompat(text: String) : org.xml.sax.InputSource(StringReader(text))

    fun toXml(node: Node): String {
        val transformer = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes")
            setOutputProperty(OutputKeys.INDENT, "no")
        }
        val writer = java.io.StringWriter()
        transformer.transform(DOMSource(node), StreamResult(writer))
        return writer.toString()
    }

    /** Serialises an edited document, keeping the original XML declaration verbatim. */
    fun serialize(doc: Document, original: String): String {
        val body = toXml(doc)
        val decl = Regex("^﻿?<\\?xml[^>]*\\?>").find(original)?.value
        val updatedDecl = Regex("^﻿?<\\?xml[^>]*\\?>").find(body)?.value
        return if (decl != null && updatedDecl != null && decl != updatedDecl) {
            decl + body.substring(updatedDecl.length)
        } else body
    }

    private val lower = "abcdefghijklmnopqrstuvwxyz"
    private val upper = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private val dqRegex = Regex("""([^\s\[\]=!<>|,'"]+)\s*=\s*"([^"]*)"""")
    private val sqRegex = Regex("""([^\s\[\]=!<>|,'"]+)\s*=\s*'([^']*)'""")

    /** Case-insensitive XPath fallback for joaat-hashed GTA names (XmlCaseTolerant.cs). */
    fun relaxComparisons(xpath: String): String {
        fun replace(match: MatchResult): String {
            val lhs = match.groupValues[1].trim()
            val value = match.groupValues[2]
            if (value.none { it.isLetter() }) return match.value
            val quote = if ('"' in value) "'" else "\""
            return "translate($lhs,'$lower','$upper')=$quote${value.uppercase()}$quote"
        }
        return sqRegex.replace(dqRegex.replace(xpath, ::replace), ::replace)
    }

    fun selectSingleNode(context: Node, xpath: String, log: (String) -> Unit): Node? {
        val x = XPathFactory.newInstance().newXPath()
        val exact = runCatching { x.evaluate(xpath, context, XPathConstants.NODE) as? Node }.getOrNull()
        if (exact != null) return exact
        val relaxed = relaxComparisons(xpath)
        if (relaxed == xpath) return null
        val fallback = runCatching { x.evaluate(relaxed, context, XPathConstants.NODE) as? Node }.getOrNull()
        if (fallback != null) log("  Note: XPath matched case-insensitively: $xpath")
        return fallback
    }

    private fun parseFragment(doc: Document, content: String): List<Node> {
        val wrapper = parseXml("<oiv_fragment>$content</oiv_fragment>", preserveWhitespace = false)
        val result = mutableListOf<Node>()
        val children = wrapper.documentElement.childNodes
        for (i in 0 until children.length) {
            result.add(doc.importNode(children.item(i), true))
        }
        return result
    }

    private fun normalizeXmlForCompare(xml: String): String =
        Regex(">\\s+<").replace(xml, "><").trim()

    private fun isDuplicateInContainer(doc: Document, container: Node, content: String): Boolean {
        if (content.isBlank()) return false
        val fragment = runCatching { parseFragment(doc, content) }.getOrElse {
            return normalizeXmlForCompare(toXmlText(container))
                .contains(normalizeXmlForCompare(content), ignoreCase = true)
        }
        val newKeys = fragment.filter { it.nodeType == Node.ELEMENT_NODE }.map { normalizeXmlForCompare(toXml(it)) }
        if (newKeys.isEmpty()) return false
        val existing = HashSet<String>()
        val children = container.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType == Node.ELEMENT_NODE) existing.add(normalizeXmlForCompare(toXml(n)))
        }
        return newKeys.all { it in existing }
    }

    private fun toXmlText(node: Node): String = when (node) {
        is Document -> toXml(node.documentElement)
        is Element -> node.textContent
        else -> toXml(node)
    }

    fun applyXmlAdd(doc: Document, op: OivXmlAddOperation, log: (String) -> Unit) {
        val target = selectSingleNode(doc, op.xpath, log)
        if (target == null) {
            log("  WARNING: XPath not found: ${op.xpath}")
            return
        }
        val mode = op.append.ifEmpty { "Last" }
        val beforeOrAfter = mode.equals("Before", ignoreCase = true) || mode.equals("After", ignoreCase = true)
        val container: Node
        if (beforeOrAfter) {
            container = target.parentNode ?: run {
                log("  WARNING: Cannot insert ${mode.lowercase()} root node: ${op.xpath}")
                return
            }
        } else {
            container = target
        }
        if (isDuplicateInContainer(doc, container, op.content)) {
            log("  Skipping XPath add (already exists in target container): ${preview(op.content.trim())}")
            return
        }

        val nodes = runCatching { parseFragment(doc, op.content) }.getOrElse {
            log("  ERROR: Invalid XML content for add at ${op.xpath}: ${it.message}")
            return
        }
        val wrap = listOf(doc.createTextNode("\r\n\t\t")) + nodes + listOf(doc.createTextNode("\r\n\t"))
        if (mode.equals("First", ignoreCase = true)) {
            // Insert every node before the same reference so the original order is kept.
            val first = container.firstChild
            for (n in wrap) container.insertBefore(n, first)
        } else {
            for (n in wrap) {
                when {
                    mode.equals("Before", ignoreCase = true) -> container.insertBefore(n, target)
                    mode.equals("After", ignoreCase = true) -> container.insertBefore(n, target.nextSibling)
                    else -> container.appendChild(n)
                }
            }
        }
        log("  Added ${mode.lowercase()} ${op.xpath}: ${preview(op.content.trim())}")
    }

    fun applyXmlReplace(doc: Document, op: OivXmlReplaceOperation, log: (String) -> Unit) {
        val node = selectSingleNode(doc, op.xpath, log)
        if (node == null) {
            log("  WARNING: XPath not found for replace: ${op.xpath}")
            return
        }
        val parent = node.parentNode ?: return
        val nodes = runCatching { parseFragment(doc, op.content) }.getOrElse {
            log("  ERROR: Invalid XML content for replace at ${op.xpath}: ${it.message}")
            return
        }
        for (n in nodes) parent.insertBefore(n, node)
        parent.removeChild(node)
        log("  Replaced ${op.xpath}")
    }

    fun applyXmlRemove(doc: Document, op: OivXmlRemoveOperation, log: (String) -> Unit) {
        val node = selectSingleNode(doc, op.xpath, log)
        if (node == null) {
            log("  WARNING: XPath not found for remove: ${op.xpath}")
            return
        }
        node.parentNode?.removeChild(node)
        log("  Removed ${op.xpath}")
    }
}
