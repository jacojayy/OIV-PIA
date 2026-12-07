package com.oivpia.core

import com.oivpia.core.model.*
import com.oivpia.core.rpf.RpfFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringWriter
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import javax.xml.transform.TransformerFactory
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList

/**
 * An unpacked OIV package. `contentDir` is always a real directory on disk so
 * callers can stream large payloads instead of allocating a byte array.
 */
class OivPackage(
    val metadata: OivMetadata,
    val operations: List<OivOperation>,
    val contentDir: File,
    val icon: ByteArray?,
    val isFiveM: Boolean = false,
    private val tempDir: File? = null,
    val sourceRpf: RpfFile? = null,
) {
    /** Resolves a package-relative content path (both `\` and `/` accepted). */
    fun contentFile(relative: String): File {
        val parts = normalizeParts(relative)
        var f = contentDir
        for (p in parts) f = File(f, p)
        val canonical = f.canonicalPath
        val root = contentDir.canonicalPath
        if (canonical != root && !canonical.startsWith(root + File.separator)) {
            throw IOException("Content path escapes the package: $relative")
        }
        return f
    }

    /** Size of a content file, or -1 when unavailable. Callers use this to choose streaming. */
    fun contentFileSize(relative: String): Long {
        val f = contentFile(relative)
        return if (f.isFile) f.length() else -1L
    }

    fun readContentFile(relative: String): ByteArray {
        val f = contentFile(relative)
        if (!f.isFile) throw FileNotFoundExceptionCompat("Content file not found: $relative")
        if (f.length() > MAX_BYTE_ARRAY) {
            throw IOException(
                "$relative is ${formatSize(f.length())}, larger than a JVM byte[] can hold. " +
                    "Use copyContentFileTo() to stream it to disk instead."
            )
        }
        return f.readBytes()
    }

    /** Streams a content file to [dest], creating parent directories when needed. */
    fun copyContentFileTo(relative: String, dest: File) {
        val f = contentFile(relative)
        if (!f.isFile) throw FileNotFoundExceptionCompat("Content file not found: $relative")
        dest.parentFile?.mkdirs()
        java.nio.file.Files.copy(f.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    /** Deletes only the temporary directory this package created (never a caller's folder). */
    fun close() {
        val d = tempDir ?: return
        runCatching { deleteRecursively(d) }
    }

    companion object {
        /** Files larger than this cannot be held in a byte[] on the JVM. */
        const val MAX_BYTE_ARRAY = 2_147_483_591L

        private class FileNotFoundExceptionCompat(message: String) : IOException(message)

        /** Loads a `.oiv` zip, an `.rpf` container, or (by extension) a folder. */
        fun load(archive: File, workDir: File): OivPackage {
            if (!archive.exists()) throw IOException("Package not found: ${archive.path}")
            return if (archive.isDirectory) {
                loadFromFolder(archive)
            } else if (archive.name.endsWith(".rpf", ignoreCase = true)) {
                loadFromRpf(archive, workDir)
            } else {
                loadFromZip(archive, workDir)
            }
        }

        fun loadFromFolder(folder: File): OivPackage {
            if (!folder.isDirectory) throw IOException("Package folder not found: ${folder.path}")
            val assembly = File(folder, "assembly.xml")
            if (!assembly.isFile) throw IOException("assembly.xml not found in package folder: ${folder.path}")
            val metadata = OivMetadata()
            val operations = mutableListOf<OivOperation>()
            parseAssemblyXml(assembly, metadata, operations)
            val iconFile = File(folder, "icon.png")
            val icon = if (iconFile.isFile && iconFile.length() <= Int.MAX_VALUE) iconFile.readBytes() else null
            return OivPackage(metadata, operations, File(folder, "content"), icon)
        }

        private fun loadFromZip(archive: File, workDir: File): OivPackage {
            val base = pickTempRoot(archive, workDir)
            val dir = File(base, "OIVInstaller_${UUID.randomUUID().toString().replace("-", "")}")
            if (!dir.mkdirs() && !dir.isDirectory) throw IOException("Cannot create working directory: ${dir.path}")
            try {
                extractZip(archive, dir)
                val assembly = File(dir, "assembly.xml")
                if (!assembly.isFile) throw IOException("assembly.xml not found in OIV package: ${archive.name}")
                val metadata = OivMetadata()
                val operations = mutableListOf<OivOperation>()
                parseAssemblyXml(assembly, metadata, operations)
                val iconFile = File(dir, "icon.png")
                val icon = if (iconFile.isFile && iconFile.length() <= Int.MAX_VALUE) iconFile.readBytes() else null
                return OivPackage(metadata, operations, File(dir, "content"), icon, tempDir = dir)
            } catch (t: Throwable) {
                runCatching { deleteRecursively(dir) }
                throw t
            }
        }

        private fun loadFromRpf(archive: File, workDir: File): OivPackage {
            val base = pickTempRoot(archive, workDir)
            val dir = File(base, "OIVInstaller_${UUID.randomUUID().toString().replace("-", "")}")
            if (!dir.mkdirs() && !dir.isDirectory) throw IOException("Cannot create working directory: ${dir.path}")
            try {
                val rpf = RpfFile(archive)
                rpf.scanStructure()
                val root = rpf.root
                val assemblyEntry = root.files.firstOrNull { it.name.equals("assembly.xml", ignoreCase = true) }
                    ?: throw IOException("assembly.xml not found in RPF package: ${archive.name}")
                val assemblyBytes = rpf.extractFile(assemblyEntry)
                    ?: throw IOException("Could not extract assembly.xml from RPF package")
                val assembly = File(dir, "assembly.xml")
                assembly.writeBytes(assemblyBytes)

                val metadata = OivMetadata()
                val operations = mutableListOf<OivOperation>()
                parseAssemblyXml(assembly, metadata, operations)

                val icon = root.files.firstOrNull { it.name.equals("icon.png", ignoreCase = true) }
                    ?.let { runCatching { rpf.extractFile(it) }.getOrNull() }

                // Materialise the package content tree. RPF entries are bounded by the
                // container format, so extraction through byte arrays is safe here.
                val contentDir = File(dir, "content")
                contentDir.mkdirs()
                val contentFolder = root.directories.firstOrNull { it.name.equals("content", ignoreCase = true) }
                val entries = if (contentFolder != null) {
                    rpf.getFiles("content", true)
                } else {
                    rpf.getFiles("", true).filter {
                        !it.name.equals("assembly.xml", ignoreCase = true) &&
                            !it.name.equals("icon.png", ignoreCase = true)
                    }
                }
                for (entry in entries) {
                    val data = rpf.extractFile(entry)
                        ?: throw IOException("Could not extract content file from RPF: ${entry.path}")
                    val entryPath = entry.path.replace('/', '\\')
                    val rel = if (contentFolder != null) {
                        entryPath.substringAfter('\\', entryPath)
                    } else {
                        entryPath
                    }
                    val target = File(contentDir, normalizeParts(rel).joinToString(File.separator))
                    target.parentFile?.mkdirs()
                    target.writeBytes(data)
                }
                return OivPackage(metadata, operations, contentDir, icon, isFiveM = true, tempDir = dir, sourceRpf = rpf)
            } catch (t: Throwable) {
                runCatching { deleteRecursively(dir) }
                throw t
            }
        }

        private fun pickTempRoot(archive: File, workDir: File): File {
            val needed = archive.length() * 1.15 + 256L * 1024 * 1024
            if (workDir.usableSpace >= needed || archive.parentFile?.usableSpace ?: 0 < needed) return workDir
            val fallback = File(archive.parentFile, "_oivtemp")
            fallback.mkdirs()
            return if (fallback.usableSpace >= needed) fallback else workDir
        }

        private fun extractZip(archive: File, dest: File) {
            val buf = ByteArray(64 * 1024)
            ZipInputStream(archive.inputStream().buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (name.isEmpty() || name.startsWith("../") || name.contains("/../")) continue
                    val target = File(dest, name.replace('/', File.separatorChar))
                    val canonical = target.canonicalPath
                    if (!canonical.startsWith(dest.canonicalPath + File.separator) && canonical != dest.canonicalPath) {
                        throw IOException("Unsafe path in OIV archive: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { out ->
                            while (true) {
                                val n = zis.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
            // Hidden/odd packages sometimes ship the assembly in a subfolder; honour
            // the exact root layout the C# loader expects.
            if (!File(dest, "assembly.xml").isFile) {
                val found = dest.walkTopDown().firstOrNull { it.name.equals("assembly.xml", ignoreCase = true) }
                if (found != null) {
                    java.nio.file.Files.move(found.toPath(), File(dest, "assembly.xml").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    val content = found.parentFile
                    if (content.name.equals("content", ignoreCase = true) && content.parentFile != dest) {
                        java.nio.file.Files.move(content.toPath(), File(dest, "content").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }

        /** Parses assembly.xml. Exposed so synthetic/Super-OIV packages can reuse it. */
        fun parseAssemblyXml(file: File, metadata: OivMetadata, operations: MutableList<OivOperation>) {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                runCatching { setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "") }
                runCatching { setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "") }
                isExpandEntityReferences = false
            }
            val doc = factory.newDocumentBuilder().parse(file)
            val root = doc.documentElement
            if (root == null || !root.localName.equals("package", ignoreCase = true)) {
                throw IOException("Invalid assembly.xml: root element must be 'package'")
            }

            childElement(root, "metadata")?.let { parseMetadata(it, metadata) }
            childElement(root, "colors")?.let { parseColors(it, metadata) }
            findElementIgnoreCase(root, "gameversion")?.let { node ->
                when (node.textContent.trim().lowercase(Locale.ROOT)) {
                    "enhanced", "gen9" -> metadata.gameVersion = GameVersion.ENHANCED
                    "legacy", "gen8" -> metadata.gameVersion = GameVersion.LEGACY
                }
            }
            childElement(root, "content")?.let { parseContent(it, operations) }
        }

        /** Parses an OIV-grammar <content> node into an operation list. */
        fun parseContent(node: Element, operations: MutableList<OivOperation>) {
            forEachElement(node) { child ->
                parseOperation(child)?.let { operations.add(it) }
            }
        }

        private fun parseOperation(node: Element): OivOperation? = when (node.localName.lowercase(Locale.ROOT)) {
            "archive" -> {
                val op = OivArchiveOperation()
                op.archivePath = attr(node, "path")
                op.type = attr(node, "type").ifEmpty { "RPF7" }
                attr(node, "createIfNotExist").let { op.createIfNotExist = it.equals("true", ignoreCase = true) }
                forEachElement(node) { parseOperation(it)?.let { child -> op.children.add(child) } }
                op
            }
            "add" -> {
                val op = OivAddOperation()
                op.source = attr(node, "source")
                op.destination = node.textContent
                op
            }
            "delete" -> OivDeleteOperation().apply { target = node.textContent }
            "defragmentation" -> OivDefragmentationOperation().apply { variable = attr(node, "archive") }
            "text" -> {
                val op = OivTextOperation()
                op.filePath = attr(node, "path")
                op.createIfNotExist = attr(node, "createIfNotExist").equals("true", ignoreCase = true)
                forEachElement(node) { child ->
                    when (child.localName.lowercase(Locale.ROOT)) {
                        "insert" -> op.inserts.add(OivInsertOperation().apply {
                            where = attr(child, "where").ifEmpty { "Before" }
                            linePattern = attr(child, "line")
                            condition = attr(child, "condition").ifEmpty { "Mask" }
                            content = child.textContent
                        })
                        "replace" -> op.replacements.add(OivReplaceOperation().apply {
                            linePattern = attr(child, "line")
                            condition = attr(child, "condition").ifEmpty { "Equal" }
                            content = child.textContent
                        })
                        "add" -> op.adds.add(OivTextAddOperation().apply { content = child.textContent })
                        "delete" -> op.deletions.add(OivTextDeleteOperation().apply {
                            condition = attr(child, "condition").ifEmpty { "Equal" }
                            content = child.textContent
                        })
                    }
                }
                op
            }
            "xml", "pso" -> {
                val pso = node.localName.equals("pso", ignoreCase = true)
                val op = if (pso) OivPsoOperation() else OivXmlOperation()
                op.filePath = attr(node, "path")
                forEachElement(node) { child ->
                    when (child.localName.lowercase(Locale.ROOT)) {
                        "add" -> op.adds.add(OivXmlAddOperation().apply {
                            xpath = attr(child, "xpath")
                            append = attr(child, "append").ifEmpty { "Last" }
                            content = innerXml(child)
                        })
                        "replace" -> op.replacements.add(OivXmlReplaceOperation().apply {
                            xpath = attr(child, "xpath")
                            content = innerXml(child)
                        })
                        "remove" -> op.removals.add(OivXmlRemoveOperation().apply { xpath = attr(child, "xpath") })
                    }
                }
                op
            }
            else -> null // Unknown operation types are ignored, as in the C# loader.
        }

        private fun parseMetadata(node: Element, m: OivMetadata) {
            m.name = nodeText(node, "name")
            childElement(node, "version")?.let { v ->
                m.versionMajor = nodeText(v, "major").toIntOrNull() ?: 0
                m.versionMinor = nodeText(v, "minor").toIntOrNull() ?: 0
                m.tag = nodeText(v, "tag")
            }
            if (m.tag.isEmpty()) m.tag = nodeText(node, "tag")
            childElement(node, "description")?.let {
                m.description = it.textContent
                m.descriptionFooterLink = attr(it, "footerLink")
                m.descriptionFooterLinkTitle = attr(it, "footerLinkTitle")
            }
            childElement(node, "largeDescription")?.let {
                m.largeDescription = it.textContent
                m.largeDescriptionFooterLink = attr(it, "footerLink")
                m.largeDescriptionFooterLinkTitle = attr(it, "footerLinkTitle")
            }
            // OIV spells this "licence"; accept "license" too for loose packages.
            val licence = childElement(node, "licence") ?: childElement(node, "license")
            licence?.let {
                m.license = it.textContent
                m.licenseFooterLink = attr(it, "footerLink")
                m.licenseFooterLinkTitle = attr(it, "footerLinkTitle")
            }
            childElement(node, "author")?.let { a ->
                m.authorDisplayName = nodeText(a, "displayName")
                m.authorActionLink = nodeText(a, "actionLink").ifEmpty { nodeText(a, "actionlink") }
                m.authorWeb = nodeText(a, "web")
                m.authorYoutube = nodeText(a, "youtube")
                m.authorFacebook = nodeText(a, "facebook")
                m.authorTwitter = nodeText(a, "twitter")
            }
        }

        private fun parseColors(node: Element, m: OivMetadata) {
            childElement(node, "headerBackground")?.let {
                m.headerBackground = it.textContent
                val black = attr(it, "useBlackTextColor")
                if (black.isNotEmpty()) m.useBlackTextColor = black.equals("true", ignoreCase = true)
            }
            m.iconBackground = nodeText(node, "iconBackground")
        }

        private fun childElement(parent: Element, name: String): Element? {
            val nodes = parent.childNodes
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                if (n.nodeType == Node.ELEMENT_NODE && n.localName == name) return n as Element
            }
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                if (n.nodeType == Node.ELEMENT_NODE && n.localName.equals(name, ignoreCase = true)) return n as Element
            }
            return null
        }

        private fun findElementIgnoreCase(root: Element, name: String): Element? {
            val direct = childElement(root, name)
            if (direct != null) return direct
            val list: NodeList = root.getElementsByTagNameNS("*", name)
            if (list.length > 0) return list.item(0) as Element
            val all = root.getElementsByTagName("*")
            for (i in 0 until all.length) {
                val e = all.item(i)
                if (e.localName.equals(name, ignoreCase = true)) return e as Element
            }
            return null
        }

        private fun forEachElement(parent: Element, action: (Element) -> Unit) {
            val nodes = parent.childNodes
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                if (n.nodeType == Node.ELEMENT_NODE) action(n as Element)
            }
        }

        private fun attr(node: Element, name: String): String {
            if (node.hasAttribute(name)) return node.getAttribute(name)
            val attrs = node.attributes
            for (i in 0 until attrs.length) {
                val a = attrs.item(i)
                if (a.localName.equals(name, ignoreCase = true)) return a.nodeValue
            }
            return ""
        }

        private fun nodeText(parent: Element, name: String): String =
            childElement(parent, name)?.textContent?.trim() ?: ""

        private fun innerXml(element: Element): String {
            val transformer = TransformerFactory.newInstance().newTransformer().apply {
                setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes")
            }
            val sb = StringBuilder()
            val children = element.childNodes
            for (i in 0 until children.length) {
                val writer = StringWriter()
                runCatching { transformer.transform(DOMSource(children.item(i)), StreamResult(writer)) }
                sb.append(writer.toString())
            }
            return sb.toString()
        }

        private fun normalizeParts(relative: String): List<String> =
            relative.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." && it != ".." }

        fun deleteRecursively(dir: File) {
            if (!dir.exists()) return
            val kids = dir.listFiles() ?: return
            for (f in kids) if (f.isDirectory) deleteRecursively(f) else f.delete()
            dir.delete()
        }

        fun formatSize(bytes: Long): String = when {
            bytes < 0 -> "unknown size"
            bytes >= 1L shl 30 -> String.format(Locale.ROOT, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0)
            bytes >= 1L shl 20 -> String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0)
            bytes >= 1024 -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
            else -> "$bytes bytes"
        }
    }
}
