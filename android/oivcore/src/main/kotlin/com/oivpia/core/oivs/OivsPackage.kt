package com.oivpia.core.oivs

import com.oivpia.core.OivPackage
import com.oivpia.core.XmlText
import com.oivpia.core.model.OivAddOperation
import com.oivpia.core.model.OivMetadata
import com.oivpia.core.model.OivOperation
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile

/** A media preview declared by a module or option in super.xml. */
data class OivsMedia(
    var title: String = "",
    var before: String = "",
    var after: String = "",
    var image: String = "",
    var caption: String = "",
)

/** Common fields of a module or an option. */
abstract class OivsInstallable {
    var id: String = ""
    var name: String = ""
    var description: String = ""
    val media: MutableList<OivsMedia> = mutableListOf()
    val contentNodes: MutableList<Element> = mutableListOf()
    val folderSources: MutableList<String> = mutableListOf()
}

class OivsModule : OivsInstallable() {
    var required: Boolean = false
    var default: Boolean = false
}

class OivsOption : OivsInstallable()

class OivsGroup {
    var id: String = ""
    var type: String = "single"
    var title: String = ""
    var allowNone: Boolean = true
    var default: String = "none"
    var description: String = ""
    val options: MutableList<OivsOption> = mutableListOf()

    fun findOption(id: String): OivsOption? =
        options.firstOrNull { it.id.equals(id, ignoreCase = true) }
}

/** The user's choices in the Super OIV selection wizard. */
class OivsSelection {
    val enabledModules: MutableSet<String> = mutableSetOf()
    val groupChoices: MutableMap<String, String> = mutableMapOf()
}

/**
 * A `.oivs` (Super OIV) package: a zip with `super.xml`, `content/`, `icon.png`
 * and optional bundled previews. Ported from CodeWalker.OIVInstaller/Oivs/OivsPackage.cs.
 */
class OivsPackage(
    val metadata: OivMetadata,
    val modules: List<OivsModule>,
    val groups: List<OivsGroup>,
    val contentPath: File,
    val rootPath: File,
    val icon: ByteArray? = null,
) {
    private var closed = false

    fun findModule(id: String): OivsModule? =
        modules.firstOrNull { it.id.equals(id, ignoreCase = true) }

    fun findGroup(id: String): OivsGroup? =
        groups.firstOrNull { it.id.equals(id, ignoreCase = true) }

    /** Required modules are always included; optional modules follow the selection. */
    fun buildOperations(selection: OivsSelection): List<OivOperation> {
        val ops = mutableListOf<OivOperation>()
        for (module in modules) {
            if (module.required || selection.enabledModules.any { it.equals(module.id, ignoreCase = true) }) {
                appendInstall(module, ops)
            }
        }
        for (group in groups) {
            val choice = selection.groupChoices.entries
                .firstOrNull { it.key.equals(group.id, ignoreCase = true) }?.value
                ?: group.default
            if (choice.isNullOrBlank() || choice.equals("none", ignoreCase = true)) continue
            val option = group.findOption(choice) ?: continue
            appendInstall(option, ops)
        }
        return ops
    }

    private fun appendInstall(item: OivsInstallable, ops: MutableList<OivOperation>) {
        for (contentNode in item.contentNodes) {
            OivPackage.parseContent(contentNode, ops)
        }
        for (folderSrc in item.folderSources) {
            if (folderSrc.isBlank()) continue
            val rel = folderSrc.replace('/', '\\').trimStart('\\')
            val base = File(contentPath, rel.replace('\\', File.separatorChar))
            if (!base.isDirectory) continue
            val basePath = base.canonicalPath
            base.walkTopDown().filter { it.isFile }.forEach { file ->
                val inside = file.canonicalPath.removePrefix(basePath).trimStart(File.separatorChar, '\\', '/')
                if (inside.isEmpty()) return@forEach
                val op = OivAddOperation()
                op.source = (rel + "\\" + inside.replace(File.separatorChar, '\\'))
                op.destination = inside.replace(File.separatorChar, '\\')
                ops.add(op)
            }
        }
    }

    /** Produces a synthetic OivPackage ready for OivInstaller. */
    fun buildPackage(
        selection: OivsSelection,
        name: String,
        version: String,
        workDir: File,
    ): OivPackage {
        if (workDir.isDirectory) workDir.mkdirs()
        val parts = version.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: 1
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val builtMetadata = metadata.copy(
            name = name.ifBlank { metadata.name },
            versionMajor = major,
            versionMinor = minor,
        )
        return OivPackage(
            metadata = builtMetadata,
            operations = buildOperations(selection),
            contentDir = contentPath,
            icon = icon,
        )
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching {
            if (rootPath.isDirectory) rootPath.deleteRecursively()
        }
    }

    companion object {
        fun load(archive: File, workDir: File): OivsPackage {
            if (!archive.isFile) throw IOException("Package not found: ${archive.path}")
            if (workDir.isDirectory) workDir.deleteRecursively()
            if (!workDir.mkdirs() && !workDir.isDirectory) {
                throw IOException("Cannot create working directory: ${workDir.path}")
            }
            try {
                extractZip(archive, workDir)
                val manifest = File(workDir, "super.xml").takeIf { it.isFile }
                    ?: workDir.walkTopDown()
                        .firstOrNull { it.isFile && it.name.equals("super.xml", ignoreCase = true) }
                    ?: throw IOException("super.xml not found in .oivs package")
                val doc = XmlText.parse(manifest, "super.xml")
                val root = doc.documentElement
                    ?: throw IOException("Invalid super.xml: empty document")
                if (!root.localName.equals("superpackage", ignoreCase = true)) {
                    throw IOException("Invalid super.xml: root element must be 'superpackage'")
                }
                val metadata = OivMetadata()
                parseMetadata(root, metadata)
                val modules = mutableListOf<OivModuleHolder>()
                val groups = mutableListOf<GroupHolder>()

                childElement(root, "modules")?.let { modulesNode ->
                    forEachElement(modulesNode) { node ->
                        if (!node.localName.equals("module", ignoreCase = true)) return@forEachElement
                        val mod = OivsModule()
                        mod.id = attr(node, "id")
                        mod.name = attr(node, "name")
                        mod.required = parseBool(attr(node, "required"), false)
                        mod.default = parseBool(attr(node, "default"), false)
                        fillInstallable(mod, node)
                        modules.add(OivModuleHolder(mod))
                    }
                }
                childElement(root, "groups")?.let { groupsNode ->
                    forEachElement(groupsNode) { node ->
                        if (!node.localName.equals("group", ignoreCase = true)) return@forEachElement
                        val group = OivsGroup()
                        group.id = attr(node, "id")
                        group.type = attr(node, "type").ifBlank { "single" }
                        group.title = attr(node, "title")
                        group.allowNone = parseBool(attr(node, "allowNone"), true)
                        group.default = attr(node, "default").ifBlank { "none" }
                        group.description = childText(node, "description")
                        forEachElement(node) { optNode ->
                            if (!optNode.localName.equals("option", ignoreCase = true)) return@forEachElement
                            val option = OivsOption()
                            option.id = attr(optNode, "id")
                            option.name = attr(optNode, "name")
                            fillInstallable(option, optNode)
                            group.options.add(option)
                        }
                        groups.add(GroupHolder(group))
                    }
                }

                val iconFile = File(manifest.parentFile, "icon.png").takeIf { it.isFile }
                    ?: File(workDir, "icon.png")
                val icon = if (iconFile.isFile) iconFile.readBytes() else null
                return OivsPackage(
                    metadata = metadata,
                    modules = modules.map { it.module },
                    groups = groups.map { it.group },
                    contentPath = File(manifest.parentFile, "content").takeIf { it.isDirectory }
                        ?: File(workDir, "content"),
                    rootPath = workDir,
                    icon = icon,
                )
            } catch (t: Throwable) {
                runCatching { workDir.deleteRecursively() }
                throw t
            }
        }

        private class OivModuleHolder(val module: OivsModule)
        private class GroupHolder(val group: OivsGroup)

        private fun extractZip(archive: File, target: File) {
            ZipFile(archive).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val parts = entry.name.split('/', '\\').filter {
                        it.isNotBlank() && it != "." && it != ".."
                    }
                    if (parts.isEmpty() || entry.name.startsWith("/") || entry.name.startsWith("\\")) continue
                    val out = File(target, parts.joinToString(File.separator))
                    if (entry.isDirectory) {
                        out.mkdirs()
                        continue
                    }
                    out.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input: InputStream -> out.outputStream().use { output -> input.copyTo(output) } }
                }
            }
        }

        private fun fillInstallable(item: OivsInstallable, node: Element) {
            item.description = childText(node, "description")
            childElement(node, "media")?.let { mediaNode ->
                forEachElement(mediaNode) { m ->
                    when {
                        m.localName.equals("compare", ignoreCase = true) -> item.media.add(
                            OivsMedia(
                                title = attr(m, "title"),
                                before = attr(m, "before"),
                                after = attr(m, "after"),
                            )
                        )
                        m.localName.equals("image", ignoreCase = true) -> item.media.add(
                            OivsMedia(image = attr(m, "src"), caption = attr(m, "caption"))
                        )
                    }
                }
            }
            childElement(node, "install")?.let { installNode ->
                forEachElement(installNode) { child ->
                    when {
                        child.localName.equals("content", ignoreCase = true) -> item.contentNodes.add(child)
                        child.localName.equals("folder", ignoreCase = true) -> {
                            val source = attr(child, "source")
                            if (source.isNotBlank()) item.folderSources.add(source)
                        }
                    }
                }
            }
        }

        private fun parseMetadata(root: Element, metadata: OivMetadata) {
            val metaNode = childElement(root, "metadata") ?: return
            metadata.name = childText(metaNode, "name")
            childElement(metaNode, "version")?.let { versionNode ->
                metadata.versionMajor = childText(versionNode, "major").toIntOrNull() ?: 0
                metadata.versionMinor = childText(versionNode, "minor").toIntOrNull() ?: 0
                metadata.tag = childText(versionNode, "tag")
            }
            metadata.description = childText(metaNode, "description")
            metadata.license = childText(metaNode, "licence")
            childElement(metaNode, "author")?.let { author ->
                metadata.authorDisplayName = childText(author, "displayName")
                metadata.authorActionLink = childText(author, "actionlink").ifBlank { childText(author, "actionLink") }
                metadata.authorWeb = childText(author, "web")
                metadata.authorYoutube = childText(author, "youtube")
                metadata.authorFacebook = childText(author, "facebook")
                metadata.authorTwitter = childText(author, "twitter")
            }
            childElement(root, "colors")?.let { colors ->
                val header = childElement(colors, "headerBackground")
                if (header != null) {
                    metadata.headerBackground = header.textContent.trim()
                    val black = header.getAttribute("useBlackTextColor")
                    if (black.isNotBlank()) metadata.useBlackTextColor = black.equals("true", ignoreCase = true)
                }
                metadata.iconBackground = childText(colors, "iconBackground")
            }
            findElementIgnoreCase(root, "gameversion")?.let { node ->
                when (node.textContent.trim().lowercase(Locale.ROOT)) {
                    "enhanced", "gen9" -> metadata.gameVersion = com.oivpia.core.model.GameVersion.ENHANCED
                    "legacy", "gen8" -> metadata.gameVersion = com.oivpia.core.model.GameVersion.LEGACY
                }
            }
        }

        private fun childElement(parent: Element, name: String): Element? {
            val list = parent.getElementsByTagNameNS("*", name)
            for (i in 0 until list.length) {
                val node = list.item(i)
                if (node is Element && node.parentNode === parent) return node
            }
            return null
        }

        private fun findElementIgnoreCase(parent: Element, name: String): Element? {
            val nodes = parent.getElementsByTagName("*")
            for (i in 0 until nodes.length) {
                val node = nodes.item(i)
                if (node is Element && node.localName.equals(name, ignoreCase = true)) return node
            }
            return null
        }

        private fun forEachElement(node: Element, action: (Element) -> Unit) {
            val children = node.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child is Element) action(child)
            }
        }

        private fun attr(node: Element, name: String): String = node.getAttribute(name) ?: ""

        private fun childText(parent: Element, name: String): String =
            childElement(parent, name)?.textContent?.trim() ?: ""

        private fun parseBool(value: String, default: Boolean): Boolean =
            if (value.isBlank()) default else value.equals("true", ignoreCase = true)
    }
}
