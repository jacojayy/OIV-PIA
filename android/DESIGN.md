# OIV-PIA internal API contract

All engine code lives in the `:oivcore` module (pure Kotlin/JVM, package root `com.oivpia.core`).
The Android app module only implements `GameFs` (SAF + direct path) and the Compose UI.

The C# sources this is ported from are in `../CodeWalker.OIVInstaller/` and `../CodeWalker.Core/`.

## Model (`com.oivpia.core.model`)

```kotlin
enum class GameVersion { ANY, LEGACY, ENHANCED }

data class OivMetadata(
    var name: String = "", var tag: String = "",
    var versionMajor: Int = 0, var versionMinor: Int = 0,
    var gameVersion: GameVersion = GameVersion.ANY,
    var authorDisplayName: String = "", var authorActionLink: String = "",
    var authorWeb: String = "", var authorYoutube: String = "",
    var authorFacebook: String = "", var authorTwitter: String = "",
    var description: String = "", var descriptionFooterLink: String = "",
    var descriptionFooterLinkTitle: String = "", var largeDescription: String = "",
    var largeDescriptionFooterLink: String = "", var largeDescriptionFooterLinkTitle: String = "",
    var license: String = "", var licenseFooterLink: String = "",
    var licenseFooterLinkTitle: String = "",
    var headerBackground: String = "", var iconBackground: String = "",
    var useBlackTextColor: Boolean = false,
) { val version: String get() = "$versionMajor.$versionMinor" }

sealed class OivOperation
class OivArchiveOperation : OivOperation {
    var archivePath: String = ""; var createIfNotExist: Boolean = false
    var type: String = "RPF7"; val children: MutableList<OivOperation> = mutableListOf()
}
class OivAddOperation : OivOperation { var source = ""; var destination = "" }
class OivDeleteOperation : OivOperation { var target = "" }
class OivDefragmentationOperation : OivOperation { var variable = "" }
class OivTextOperation : OivOperation {
    var filePath = ""; var createIfNotExist = false
    val inserts = mutableListOf<OivInsertOperation>()
    val replacements = mutableListOf<OivReplaceOperation>()
    val adds = mutableListOf<OivTextAddOperation>()
    val deletions = mutableListOf<OivTextDeleteOperation>()
}
class OivInsertOperation : OivOperation {
    var where = "Before"; var linePattern = ""; var condition = "Mask"; var content = ""
}
class OivReplaceOperation : OivOperation {
    var linePattern = ""; var condition = "Equal"; var content = ""
}
class OivTextDeleteOperation : OivOperation { var condition = "Equal"; var content = "" }
class OivTextAddOperation : OivOperation { var content = "" }
open class OivXmlOperation : OivOperation {
    var filePath = ""; var isPso = false
    val adds = mutableListOf<OivXmlAddOperation>()
    val replacements = mutableListOf<OivXmlReplaceOperation>()
    val removals = mutableListOf<OivXmlRemoveOperation>()
}
class OivPsoOperation : OivXmlOperation() { init { isPso = true } }
class OivXmlAddOperation : OivOperation {
    var xpath = ""; var append = "Last"; var content = ""
}
class OivXmlReplaceOperation : OivOperation { var xpath = ""; var content = "" }
class OivXmlRemoveOperation : OivOperation { var xpath = "" }
```

## Package (`com.oivpia.core.OivPackage`)

```kotlin
class OivPackage(val metadata: OivMetadata, val operations: List<OivOperation>,
                 val contentDir: File, val icon: ByteArray?, val isFiveM: Boolean = false) {
    fun contentFile(relative: String): File          // normalises / and \
    fun readContentFile(relative: String): ByteArray
    fun copyContentFileTo(relative: String, dest: File)
    fun close()                                      // deletes contentDir + extracted temp
    companion object {
        fun load(archive: File, workDir: File): OivPackage // .oiv (zip) or .rpf container
        fun loadFromFolder(folder: File): OivPackage        // folder with assembly.xml + content/
    }
}
```

## Filesystem abstraction (`com.oivpia.core.fs`)

```kotlin
interface GameFs {
    val rootLabel: String
    fun exists(relative: String): Boolean
    fun isDirectory(relative: String): Boolean
    fun list(relative: String): List<String>
    fun mkdirs(relative: String)
    fun openInput(relative: String): InputStream
    fun openOutput(relative: String, append: Boolean = false): OutputStream
    fun delete(relative: String)
    fun copyToCache(relative: String, target: File)
    fun writeFromCache(relative: String, source: File)
    fun size(relative: String): Long
}
class DirectGameFs(root: File) : GameFs
object GameDetector {
    fun detect(gameFs: GameFs): GameVersion  // GTA5.exe / GTA5_Enhanced.exe / eboot.bin
}
```

## RPF engine (`com.oivpia.core.rpf`)

```kotlin
enum class RpfEncryption(val value: UInt) { NONE(0u), OPEN(0x4E45504Fu), AES(0x0FFFFFF9u), NG(0x0FEFFFFFu) }

abstract class RpfEntry {
    var name: String = ""; var path: String = ""; var parent: RpfDirectoryEntry? = null
    var file: RpfFile? = null
}
class RpfDirectoryEntry : RpfEntry {
    val directories: MutableList<RpfDirectoryEntry> = mutableListOf()
    val files: MutableList<RpfFileEntry> = mutableListOf()
}
abstract class RpfFileEntry : RpfEntry() { abstract val fileSize: Long }
class RpfBinaryFileEntry : RpfFileEntry() { override var fileSize: Long = 0; var dataOffset: UInt = 0u }
class RpfResourceFileEntry : RpfFileEntry() { override var fileSize: Long = 0; /* plus flags */ }

class RpfFile(filePath: File) {
    val root: RpfDirectoryEntry
    var encryption: RpfEncryption = RpfEncryption.OPEN
    fun scanStructure()
    fun extractFile(entry: RpfFileEntry): ByteArray
    fun findEntry(path: String): RpfFileEntry?     // case-insensitive, \ or / separators
    fun findDirectory(path: String): RpfDirectoryEntry?
    fun getFiles(folder: String, recurse: Boolean): List<RpfFileEntry>
    fun decompressBytes(data: ByteArray): ByteArray
    companion object {
        fun createNew(path: File, encryption: RpfEncryption = RpfEncryption.OPEN): RpfFile
        fun createDirectory(parent: RpfDirectoryEntry, name: String): RpfDirectoryEntry
        fun createFile(dir: RpfDirectoryEntry, name: String, data: ByteArray, overwrite: Boolean = true): RpfFileEntry
        fun deleteEntry(entry: RpfEntry)
        fun findChildArchive(file: RpfFile, entry: RpfFileEntry): RpfFile?
        fun ensureValidEncryption(file: RpfFile)
        fun setEncryptionType(file: RpfFile, encryption: RpfEncryption)
        fun compressBytes(data: ByteArray): ByteArray
    }
}

object GtaKeys {
    var pcAesKey: ByteArray? = null
    fun loadFromPath(gameFs: GameFs, gen9: Boolean, log: (String) -> Unit)
}
```

Port `DataReader`/`DataWriter` from `CodeWalker.Core/GameFiles/Utils/Data.cs` into
`com.oivpia.core.rpf.io` as needed. Keep all encryption/key material out of the repo:
keys are derived from the user's own game executable at runtime.

## Installer + backups (`com.oivpia.core.engine`)

```kotlin
enum class UninstallMode { BACKUP, VANILLA }
enum class BackupKind { RPF_FILE, LOOSE_FILE, RPF_ADDED, RPF_DELETED }
data class BackupEntry(val kind: BackupKind, val archive: String?, val path: String,
                       val original: ByteArray?, val editOps: List<OivOperation> = emptyList())
data class BackupSession(val id: String, val modName: String, val modVersion: String,
                         val description: String, val installDate: Long,
                         val gameVersion: GameVersion,
                         val entries: MutableList<BackupEntry> = mutableListOf())

class BackupManager(private val gameFs: GameFs, private val sessionsDir: File) {
    fun createSession(name: String, version: String, description: String, isGen9: Boolean): BackupSession
    fun save(session: BackupSession)
    fun list(): List<BackupSession>
    fun uninstall(sessionId: String, mode: UninstallMode, progress: (String) -> Unit)
}

class OivInstaller(val gameFs: GameFs, val package: OivPackage,
                   val tempDir: File, val log: (String) -> Unit = {}) {
    fun countOperations(): Int
    fun install(progress: (Int, String) -> Unit, skipBackup: Boolean = false)
}
```

`OivInstaller` mirrors `Engine/OivInstaller.cs`: copy touched archives into `mods/`,
load keys, apply operations to a local copy, write back, and log backups.
Support every operation type in the model. For PSO edits, port the minimal
`Pso`/`XmlPso`/`PsoBuilder` path needed to decompile → apply XPath → recompile.

## Super OIV / `.oivs` (`com.oivpia.core.oivs`)

Ported from `CodeWalker.OIVInstaller/Oivs/OivsPackage.cs`:

```kotlin
data class OivsMedia(val title: String = "", val before: String = "", val after: String = "",
                     val image: String = "", val caption: String = "")
abstract class OivsInstallable {
    val id: String = ""; val name: String = ""; val description: String = ""
    val media: MutableList<OivsMedia> = mutableListOf()
    val contentNodes: MutableList<org.w3c.dom.Node> = mutableListOf()
    val folderSources: MutableList<String> = mutableListOf()
}
class OivsModule : OivsInstallable() { var required: Boolean = false; var default: Boolean = false }
class OivsOption : OivsInstallable()
class OivsGroup { val id = ""; var type = "single"; var title = ""; var allowNone = true
                  var default = "none"; var description = ""; val options = mutableListOf<OivsOption>() }
class OivsSelection {
    val enabledModules: MutableSet<String> = mutableSetOf()
    val groupChoices: MutableMap<String, String> = mutableMapOf()
}
class OivsPackage(val modules: List<OivsModule>, val groups: List<OivsGroup>,
                  val contentPath: File, val rootPath: File) {
    fun findModule(id: String): OivsModule?
    fun findGroup(id: String): OivsGroup?
    fun buildOperations(selection: OivsSelection): List<OivOperation>
    fun buildPackage(selection: OivsSelection, name: String, version: String,
                     workDir: File): OivPackage
    fun close()
    companion object { fun load(archive: File, workDir: File): OivsPackage }
}
```

The UI must let the user toggle optional modules, choose one option per group
(radio, with "none" when `allowNone`), see media previews, then call
`buildPackage` and feed the result to `OivInstaller`.
