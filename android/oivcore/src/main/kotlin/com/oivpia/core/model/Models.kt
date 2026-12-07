package com.oivpia.core.model

/** Target game version declared by an OIV package (mirrors OivMetadata.cs). */
enum class GameVersion { ANY, LEGACY, ENHANCED }

data class OivMetadata(
    var name: String = "",
    var tag: String = "",
    var versionMajor: Int = 0,
    var versionMinor: Int = 0,
    var gameVersion: GameVersion = GameVersion.ANY,
    var authorDisplayName: String = "",
    var authorActionLink: String = "",
    var authorWeb: String = "",
    var authorYoutube: String = "",
    var authorFacebook: String = "",
    var authorTwitter: String = "",
    var description: String = "",
    var descriptionFooterLink: String = "",
    var descriptionFooterLinkTitle: String = "",
    var largeDescription: String = "",
    var largeDescriptionFooterLink: String = "",
    var largeDescriptionFooterLinkTitle: String = "",
    var license: String = "",
    var licenseFooterLink: String = "",
    var licenseFooterLinkTitle: String = "",
    var headerBackground: String = "",
    var iconBackground: String = "",
    var useBlackTextColor: Boolean = false,
) {
    val version: String get() = "$versionMajor.$versionMinor"
}

/** Base type for every operation in an assembly.xml <content> tree. */
sealed class OivOperation

class OivArchiveOperation : OivOperation() {
    var archivePath: String = ""
    var createIfNotExist: Boolean = false
    var type: String = "RPF7"
    val children: MutableList<OivOperation> = mutableListOf()
    override fun toString() = "Archive: $archivePath (${children.size} operations)"
}

class OivAddOperation : OivOperation() {
    var source: String = ""
    var destination: String = ""
    override fun toString() = "Add: $destination"
}

class OivDeleteOperation : OivOperation() {
    var target: String = ""
    override fun toString() = "Delete: $target"
}

class OivDefragmentationOperation : OivOperation() {
    var variable: String = ""
    override fun toString() = "Defragment: $variable"
}

class OivTextOperation : OivOperation() {
    var filePath: String = ""
    var createIfNotExist: Boolean = false
    val inserts: MutableList<OivInsertOperation> = mutableListOf()
    val replacements: MutableList<OivReplaceOperation> = mutableListOf()
    val adds: MutableList<OivTextAddOperation> = mutableListOf()
    val deletions: MutableList<OivTextDeleteOperation> = mutableListOf()
    override fun toString() = "Text: $filePath (${inserts.size + replacements.size + adds.size + deletions.size} edits)"
}

class OivInsertOperation : OivOperation() {
    var where: String = "Before"
    var linePattern: String = ""
    var condition: String = "Mask"
    var content: String = ""
}

class OivReplaceOperation : OivOperation() {
    var linePattern: String = ""
    var condition: String = "Equal"
    var content: String = ""
}

class OivTextDeleteOperation : OivOperation() {
    var condition: String = "Equal"
    var content: String = ""
}

class OivTextAddOperation : OivOperation() {
    var content: String = ""
}

open class OivXmlOperation : OivOperation() {
    var filePath: String = ""
    var isPso: Boolean = false
    val adds: MutableList<OivXmlAddOperation> = mutableListOf()
    val replacements: MutableList<OivXmlReplaceOperation> = mutableListOf()
    val removals: MutableList<OivXmlRemoveOperation> = mutableListOf()
    override fun toString() = "Xml: $filePath (${adds.size + replacements.size + removals.size} edits)"
}

class OivPsoOperation : OivXmlOperation() {
    init { isPso = true }
    override fun toString() = "Pso: $filePath (${adds.size + replacements.size + removals.size} edits)"
}

class OivXmlAddOperation : OivOperation() {
    var xpath: String = ""
    var append: String = "Last"
    var content: String = ""
}

class OivXmlReplaceOperation : OivOperation() {
    var xpath: String = ""
    var content: String = ""
}

class OivXmlRemoveOperation : OivOperation() {
    var xpath: String = ""
}

/** Human readable operation type, used in progress/status messages. */
val OivOperation.operationType: String
    get() = when (this) {
        is OivArchiveOperation -> "Archive"
        is OivAddOperation -> "Add"
        is OivDeleteOperation -> "Delete"
        is OivDefragmentationOperation -> "Defragmentation"
        is OivTextOperation -> "Text"
        is OivInsertOperation -> "Insert"
        is OivReplaceOperation -> "Replace"
        is OivTextDeleteOperation -> "Delete"
        is OivTextAddOperation -> "Add"
        is OivXmlOperation -> "Xml"
        is OivPsoOperation -> "Pso"
        is OivXmlAddOperation -> "XmlAdd"
        is OivXmlReplaceOperation -> "XmlReplace"
        is OivXmlRemoveOperation -> "XmlRemove"
    }
