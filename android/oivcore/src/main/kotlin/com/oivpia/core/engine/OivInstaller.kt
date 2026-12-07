package com.oivpia.core.engine

import com.oivpia.core.OivPackage
import com.oivpia.core.engine.pso.PsoSupport
import com.oivpia.core.fs.DirectGameFs
import com.oivpia.core.fs.GameDetector
import com.oivpia.core.fs.GameFs
import com.oivpia.core.model.OivAddOperation
import com.oivpia.core.model.OivArchiveOperation
import com.oivpia.core.model.OivDefragmentationOperation
import com.oivpia.core.model.OivDeleteOperation
import com.oivpia.core.model.OivOperation
import com.oivpia.core.model.OivPsoOperation
import com.oivpia.core.model.OivTextOperation
import com.oivpia.core.model.OivXmlOperation
import com.oivpia.core.rpf.GtaKeys
import com.oivpia.core.rpf.RpfEncryption
import com.oivpia.core.rpf.RpfFile
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID

/**
 * Installs an [OivPackage] into a [GameFs], mirroring CodeWalker's OivInstaller:
 * copy touched archives into `mods/`, apply operations to a local working copy,
 * write results back, and record everything needed to uninstall later.
 */
class OivInstaller(
    val gameFs: GameFs,
    val pkg: OivPackage,
    val tempDir: File,
    sessionsDir: File = File(tempDir, "backups"),
    val log: (String) -> Unit = {},
) {
    private val backupManager = BackupManager(gameFs, sessionsDir)
    private var session: BackupSession? = null
    private var skipBackup = false
    private var currentOp = 0
    private var totalOps = 0
    private var keysInitialized = false

    fun countOperations(): Int = countOperations(pkg.operations)

    private fun countOperations(operations: List<OivOperation>): Int =
        operations.sumOf { if (it is OivArchiveOperation) countOperations(it.children) else 1 }

    fun install(progress: (Int, String) -> Unit, skipBackup: Boolean = false) {
        this.skipBackup = skipBackup
        if (!tempDir.isDirectory && !tempDir.mkdirs()) {
            throw IOException("Could not create working directory: ${tempDir.path}")
        }
        val metadata = pkg.metadata
        log("Starting installation of ${metadata.name} v${metadata.version}")
        log("Game folder: ${gameFs.rootLabel}")
        log("Mods folder: ${join("mods")}")

        val gen9 = GameDetector.isGen9(gameFs)
        val validation = GameDetector.validate(gameFs, metadata)
        validation.warnings.forEach({ log(it) })
        GameDetector.checkEnvironment(gameFs).forEach({ log(it) })
        initializeKeys(gen9, progress)

        session = if (skipBackup) null else
            backupManager.createSession(metadata.name, metadata.version, metadata.description, gen9)
        if (!gameFs.exists("mods")) {
            log("Creating mods folder...")
            gameFs.mkdirs("mods")
        }

        totalOps = countOperations().coerceAtLeast(1)
        currentOp = 0
        try {
            for (op in pkg.operations) processOperation(op, null, progress)
            if (!skipBackup) session?.let { backupManager.save(it) }
            log(if (skipBackup) "Installation completed successfully (backup skipped)."
            else "Backup created and installation completed successfully!")
            progress(100, "Installation complete")
        } finally {
            // Working copies are disposed when their archive operation returns;
            // nothing is kept open across operations because every write is
            // flushed to GameFs immediately.
        }
    }

    private fun initializeKeys(gen9: Boolean, progress: (Int, String) -> Unit) {
        if (keysInitialized) return
        if (GtaKeys.pcAesKey != null && GtaKeys.loadedRoot == gameFs.rootLabel) {
            keysInitialized = true
            return
        }
        log("Initializing encryption keys (scanning game exe)...")
        progress(0, "Scanning game exe for keys...")
        try {
            GtaKeys.loadFromPath(gameFs, gen9, log)
            if (GtaKeys.pcAesKey != null) {
                log("Encryption keys loaded successfully.")
                keysInitialized = true
            } else {
                log("WARNING: Could not load encryption keys. RPF operations may fail.")
            }
        } catch (t: Throwable) {
            log("WARNING: Error loading encryption keys: ${t.message ?: t::class.simpleName}")
        }
    }

    private fun bump(progress: (Int, String) -> Unit, status: String) {
        currentOp++
        progress(((currentOp * 100.0) / totalOps).toInt().coerceIn(0, 100), status)
    }

    private fun processOperation(
        op: OivOperation,
        parent: ArchiveSupport.ArchiveHandle?,
        progress: (Int, String) -> Unit,
    ) {
        when (op) {
            is OivArchiveOperation -> processArchive(op, parent, progress)
            is OivAddOperation -> {
                bump(progress, "Adding: ${op.destination}")
                log("Adding: ${op.source} -> ${op.destination}")
                if (parent == null) processTopLevelAdd(op) else processArchiveAdd(op, parent)
            }
            is OivDeleteOperation -> {
                bump(progress, "Deleting: ${op.target}")
                log("Deleting: ${op.target}")
                processDelete(op, parent)
            }
            is OivTextOperation -> {
                bump(progress, "Editing: ${op.filePath}")
                processText(op, parent)
            }
            is OivPsoOperation -> {
                bump(progress, "Processing PSO: ${op.filePath}")
                processXml(op, parent, binary = true)
            }
            is OivXmlOperation -> {
                bump(progress, "Editing XML: ${op.filePath}")
                processXml(op, parent, binary = false)
            }
            is OivDefragmentationOperation -> {
                bump(progress, "Defragmenting: ${op.variable}")
                log("Defragmentation requested for ${op.variable}")
                processDefragmentation(op, parent, progress)
            }
            else -> Unit // leaf edit operations are handled by their parent op
        }
    }

    // ------------------------------------------------------------- archives

    private fun processArchive(
        op: OivArchiveOperation,
        parent: ArchiveSupport.ArchiveHandle?,
        progress: (Int, String) -> Unit,
    ) {
        val archivePath = stripModsPrefix(op.archivePath)
        log("Processing archive: $archivePath")
        val handle = if (parent == null) {
            getTopLevelArchive(archivePath, op.createIfNotExist)
        } else {
            getNestedArchive(parent, archivePath, op.createIfNotExist)
        }
        if (handle == null) {
            log("ERROR: Could not open archive $archivePath")
            return
        }
        try {
            ensureOpenEncryption(handle.rpf)
            for (child in op.children) processOperation(child, handle, progress)
        } catch (t: Throwable) {
            log("ERROR processing archive $archivePath: ${t.message ?: t::class.simpleName}")
        } finally {
            runCatching { handle.persist(gameFs) }
                .onFailure { log("ERROR writing archive $archivePath: ${it.message}") }
            ArchiveSupport.disposeDeep(handle)
        }
    }

    private fun processDefragmentation(
        op: OivDefragmentationOperation,
        parent: ArchiveSupport.ArchiveHandle?,
        progress: (Int, String) -> Unit,
    ) {
        if (parent != null) {
            // Inside an <archive> block: defragment the archive currently being edited;
            // its owning operation persists the result at the end of the block.
            log("  Defragmenting ${parent.gameRel}...")
            try {
                parent.rpf.defragment { msg, _ -> log("  $msg") }
                log("  Defragmented ${parent.gameRel} (${parent.rpf.fileSize} bytes)")
            } catch (t: Throwable) {
                log("ERROR defragmenting ${parent.gameRel}: ${t.message ?: t::class.simpleName}")
            }
            return
        }
        val target = stripModsPrefix(op.variable)
        if (target.isEmpty()) {
            log("ERROR: No archive specified for defragmentation")
            return
        }
        val physicalRel = listOf("mods/$target", target).firstOrNull { gameFs.exists(it) }
        if (physicalRel == null) {
            log("WARNING: Archive not found for defragmentation: $target")
            return
        }
        val local = File.createTempFile("oiv-defrag-", ".rpf", tempDir)
        try {
            if (!skipBackup) session?.let {
                backupManager.recordFromGameFs(it, BackupKind.LOOSE_FILE, null, physicalRel, physicalRel)
            }
            gameFs.copyToCache(physicalRel, local)
            val rpf = RpfFile(local).also { it.scanStructure() }
            log("  Defragmenting $physicalRel...")
            rpf.defragment { msg, _ -> log("  $msg") }
            gameFs.writeFromCache(physicalRel, local)
            log("  Defragmented $physicalRel (${rpf.fileSize} bytes)")
            progress(currentOp, "Defragmented $target")
            rpf.close()
        } catch (t: Throwable) {
            log("ERROR defragmenting $target: ${t.message ?: t::class.simpleName}")
        } finally {
            runCatching { if (local.exists()) local.delete() }
        }
    }

    private fun getTopLevelArchive(relativePath: String, createIfNotExist: Boolean): ArchiveSupport.ArchiveHandle? {
        val modsRel = "mods/$relativePath"
        val local = File.createTempFile("oiv-archive-", ".rpf", tempDir)
        val s = session
        try {
            val rpf: RpfFile
            when {
                gameFs.exists(modsRel) -> {
                    if (!skipBackup && s != null) {
                        backupManager.recordFromGameFs(s, BackupKind.LOOSE_FILE, null, modsRel, modsRel)
                    }
                    gameFs.copyToCache(modsRel, local)
                    rpf = RpfFile(local).also { it.scanStructure() }
                }
                gameFs.exists(relativePath) -> {
                    if (!skipBackup && s != null) {
                        backupManager.record(s, BackupKind.LOOSE_FILE, null, modsRel, null)
                    }
                    log("Copying $relativePath to mods folder...")
                    gameFs.copyToCache(relativePath, local)
                    rpf = RpfFile(local).also { it.scanStructure() }
                }
                createIfNotExist -> {
                    if (!skipBackup && s != null) {
                        backupManager.record(s, BackupKind.LOOSE_FILE, null, modsRel, null)
                    }
                    log("Creating new archive: $modsRel")
                    rpf = RpfFile.createNew(local, RpfEncryption.OPEN)
                }
                else -> {
                    log("WARNING: Archive not found: $relativePath")
                    return null
                }
            }
            return ArchiveSupport.ArchiveHandle(rpf, local, null, null, modsRel)
        } catch (t: Throwable) {
            log("ERROR opening RPF $modsRel: ${t.message ?: t::class.simpleName}")
            runCatching { if (local.exists()) local.delete() }
            return null
        }
    }

    private fun getNestedArchive(
        parent: ArchiveSupport.ArchiveHandle,
        nestedPath: String,
        createIfNotExist: Boolean,
    ): ArchiveSupport.ArchiveHandle? {
        val path = ArchiveSupport.normalize(nestedPath)
        val entry = ArchiveSupport.findFile(parent.rpf, path)
        if (entry != null) {
            val data = runCatching { parent.rpf.extractFile(entry) }.getOrNull()
            if (data == null) {
                log("ERROR: Could not extract nested archive: $path")
                return null
            }
            val childFile = File.createTempFile("oiv-nested-", ".rpf", tempDir)
            childFile.writeBytes(data)
            val childRpf = runCatching {
                RpfFile(childFile).also { it.scanStructure() }
            }.getOrElse {
                log("ERROR: Could not open nested archive $path: ${it.message}")
                return null
            }
            if (!skipBackup) session?.let {
                backupManager.record(it, BackupKind.RPF_FILE, parent.archivePath, path, ArchiveSupport.rawBytes(parent.rpf, entry))
            }
            return parent.child(childFile, childRpf, entry)
        }
        if (createIfNotExist) {
            log("Creating nested RPF: $path in ${parent.gameRel}")
            val childFile = File.createTempFile("oiv-nested-", ".rpf", tempDir)
            val childRpf = runCatching { RpfFile.createNew(childFile, RpfEncryption.OPEN) }.getOrElse {
                log("ERROR creating nested RPF $path: ${it.message}")
                return null
            }
            if (!skipBackup) session?.let {
                backupManager.record(it, BackupKind.RPF_ADDED, parent.archivePath, path, null)
            }
            return parent.newChild(childFile, childRpf, path)
        }
        log("WARNING: Nested RPF not found: $path in ${parent.gameRel}")
        return null
    }

    private fun ensureOpenEncryption(rpf: RpfFile) {
        if (rpf.encryption == RpfEncryption.OPEN) return
        try {
            log("Converting ${rpf.encryption} archive to OPEN encryption...")
            RpfFile.ensureValidEncryption(rpf)
        } catch (t: Throwable) {
            log("WARNING: Could not change archive encryption: ${t.message ?: t::class.simpleName}")
        }
    }

    // ------------------------------------------------------------ add/delete

    private fun processTopLevelAdd(op: OivAddOperation) {
        try {
            var dest = ArchiveSupport.normalize(op.destination)
            val wasModsPrefixed = dest.startsWith("mods\\", ignoreCase = true)
            if (wasModsPrefixed) dest = dest.substring(5)
            val useMods = wasModsPrefixed ||
                dest.startsWith("update", ignoreCase = true) ||
                dest.startsWith("x64", ignoreCase = true) ||
                dest.endsWith(".rpf", ignoreCase = true)
            val targetRel = if (useMods) "mods/$dest" else dest
            if (useMods) log("  Targeting mods folder for: $dest")

            val s = session
            if (!skipBackup && s != null) {
                if (gameFs.exists(targetRel)) {
                    backupManager.recordFromGameFs(s, BackupKind.LOOSE_FILE, null, targetRel, targetRel)
                } else {
                    backupManager.record(s, BackupKind.LOOSE_FILE, null, targetRel, null)
                }
            }

            val size = pkg.contentFileSize(op.source)
            if (size > 0 && gameFs is DirectGameFs) {
                val free = File(gameFs.rootLabel).usableSpace
                if (free in 1 until size) {
                    throw IOException(
                        "Not enough free space to install ${op.destination}: " +
                            "needs ${OivPackage.formatSize(size)}, only ${OivPackage.formatSize(free)} free."
                    )
                }
            }
            val local = File(tempDir, "add_${UUID.randomUUID().toString().replace("-", "")}.bin")
            try {
                pkg.copyContentFileTo(op.source, local)
                gameFs.writeFromCache(targetRel, local)
                val written = gameFs.size(targetRel).let { if (it >= 0) it else local.length() }
                log("  Copied to game: $dest (${OivPackage.formatSize(written)})")
            } finally {
                runCatching { if (local.exists()) local.delete() }
            }
        } catch (t: Throwable) {
            log("ERROR copying file ${op.destination}: ${t.message ?: t::class.simpleName}")
        }
    }

    private fun processArchiveAdd(op: OivAddOperation, parent: ArchiveSupport.ArchiveHandle) {
        try {
            val size = pkg.contentFileSize(op.source)
            if (size > OivPackage.MAX_BYTE_ARRAY) {
                log(
                    "ERROR: ${op.source} is ${OivPackage.formatSize(size)}, too large to store inside an archive " +
                        "(limit ${OivPackage.formatSize(OivPackage.MAX_BYTE_ARRAY)} per file). " +
                        "Install a file this large straight to the game folder instead."
                )
                return
            }
            val data = pkg.readContentFile(op.source)
            val path = ArchiveSupport.normalize(op.destination)
            val (dirPath, name) = ArchiveSupport.parentAndName(path)
            val dir = ArchiveSupport.ensureDirectory(parent.rpf, dirPath) ?: run {
                log("ERROR: Could not create directory: $dirPath")
                return
            }
            val existing = ArchiveSupport.findFile(parent.rpf, path)
            if (!skipBackup) session?.let {
                if (existing != null) {
                    log("  Backing up original file: $name")
                    backupManager.record(it, BackupKind.RPF_FILE, parent.archivePath, path, ArchiveSupport.rawBytes(parent.rpf, existing))
                } else {
                    backupManager.record(it, BackupKind.RPF_ADDED, parent.archivePath, path, null)
                }
            }
            RpfFile.createFile(dir, name, data, overwrite = true)
            log("  Added $name (${data.size} bytes)")
        } catch (t: Throwable) {
            log("ERROR adding file ${op.destination}: ${t.message ?: t::class.simpleName}")
        }
    }

    private fun processDelete(op: OivDeleteOperation, parent: ArchiveSupport.ArchiveHandle?) {
        if (parent != null) {
            val path = ArchiveSupport.normalize(op.target)
            val entry = ArchiveSupport.findFile(parent.rpf, path)
            if (entry == null) {
                log("  File not found in RPF: $path")
                return
            }
            if (!skipBackup) session?.let {
                backupManager.record(
                    it, BackupKind.RPF_DELETED, parent.archivePath, path,
                    ArchiveSupport.rawBytes(parent.rpf, entry)
                )
            }
            runCatching { RpfFile.deleteEntry(entry) }
                .onSuccess { log("  Deleted $path from RPF") }
                .onFailure { log("  Could not delete $path: ${it.message}") }
            return
        }
        val targetRel = op.target.replace('\\', '/').trimStart('/')
        if (!gameFs.exists(targetRel)) {
            log("  File not found (skipped): ${op.target}")
            return
        }
        try {
            if (!skipBackup) session?.let {
                backupManager.recordFromGameFs(it, BackupKind.LOOSE_FILE, null, targetRel, targetRel)
            }
            gameFs.delete(targetRel)
            log("  Deleted ${op.target}")
        } catch (t: Throwable) {
            log("  Could not delete ${op.target}: ${t.message ?: t::class.simpleName}")
        }
    }

    // ------------------------------------------------------------ text / xml

    private fun readOriginal(parent: ArchiveSupport.ArchiveHandle?, path: String): Pair<ByteArray?, ByteArray> {
        if (parent != null) {
            val entry = ArchiveSupport.findFile(parent.rpf, path)
            val raw = entry?.let { ArchiveSupport.rawBytes(parent.rpf, it) }
            val data = entry?.let { runCatching { parent.rpf.extractFile(it) }.getOrNull() } ?: ByteArray(0)
            return raw to data
        }
        if (!gameFs.exists(path)) return null to ByteArray(0)
        val bytes = gameFs.openInput(path).use { it.readBytes() }
        return bytes to bytes
    }

    private fun processText(op: OivTextOperation, parent: ArchiveSupport.ArchiveHandle?) {
        log("Editing text file: ${op.filePath}")
        val path = ArchiveSupport.normalize(op.filePath)
        try {
            val (original, data) = readOriginal(parent, path)
            if (original == null && !op.createIfNotExist) {
                log("ERROR: File not found: ${op.filePath}")
                return
            }
            var content = OivEdits.trimBom(String(data, StandardCharsets.UTF_8))
            for (insert in op.inserts) content = OivEdits.applyInsert(content, insert, { log(it) })
            for (replace in op.replacements) content = OivEdits.applyReplace(content, replace, { log(it) })
            for (add in op.adds) content = OivEdits.applyAdd(content, add)
            for (delete in op.deletions) content = OivEdits.applyTextDelete(content, delete, { log(it) })
            val newData = content.toByteArray(StandardCharsets.UTF_8)

            if (!skipBackup) session?.let {
                if (parent != null) {
                    backupManager.record(it, BackupKind.RPF_FILE, parent.archivePath, path, original, listOf(op))
                } else if (original != null) {
                    backupManager.record(it, BackupKind.LOOSE_FILE, null, path, original, listOf(op))
                } else {
                    backupManager.record(it, BackupKind.LOOSE_FILE, null, path, null, listOf(op))
                }
            }
            writeBack(parent, path, newData)
            log("  Modified ${ArchiveSupport.parentAndName(path).second} (${newData.size} bytes)")
        } catch (t: Throwable) {
            log("ERROR editing file ${op.filePath}: ${t.message ?: t::class.simpleName}")
        }
    }

    private fun processXml(op: OivXmlOperation, parent: ArchiveSupport.ArchiveHandle?, binary: Boolean) {
        log("${if (binary) "Processing PSO file" else "Editing XML file"}: ${op.filePath}")
        val path = ArchiveSupport.normalize(op.filePath)
        try {
            val (original, data) = readOriginal(parent, path)
            if (original == null && data.isEmpty()) {
                log("ERROR: File not found: ${op.filePath}")
                return
            }
            // C#'s <xml> operation also decompiles binary meta files via MetaXml,
            // so probe the container for both <xml> and <pso> operations.
            val pso = PsoSupport.parse(data)
            val newData: ByteArray
            if (pso != null) {
                log("  Decompiled binary ${extension(path)} to XML for editing.")
                val xmlView = PsoSupport.toXml(pso)
                val doc = OivEdits.parseXml(xmlView)
                applyXmlEdits(doc, op)
                val editedXml = OivEdits.serialize(doc, xmlView)
                newData = try {
                    val rebuilt = PsoSupport.rebuild(pso, editedXml)
                    log("  Recompiled binary ${extension(path)} (verified lossless).")
                    rebuilt
                } catch (t: PsoSupport.UnsupportedEdit) {
                    log("  ERROR: ${op.filePath} was NOT modified — ${t.message}")
                    log("         The original file has been left untouched to avoid corrupting it.")
                    return
                }
            } else {
                val xmlText = OivEdits.trimBom(String(data, StandardCharsets.UTF_8))
                val doc = OivEdits.parseXml(xmlText)
                applyXmlEdits(doc, op)
                newData = OivEdits.serialize(doc, xmlText).toByteArray(StandardCharsets.UTF_8)
            }
            if (newData.isEmpty()) {
                log("  ERROR: Recompiled data is empty.")
                return
            }
            if (!skipBackup) session?.let {
                if (parent != null) {
                    backupManager.record(it, BackupKind.RPF_FILE, parent.archivePath, path, original, listOf(op))
                } else if (original != null) {
                    backupManager.record(it, BackupKind.LOOSE_FILE, null, path, original, listOf(op))
                } else {
                    backupManager.record(it, BackupKind.LOOSE_FILE, null, path, null, listOf(op))
                }
            }
            writeBack(parent, path, newData)
            log("  Modified ${ArchiveSupport.parentAndName(path).second} (${newData.size} bytes)")
        } catch (t: Throwable) {
            log("ERROR editing XML ${op.filePath}: ${t.message ?: t::class.simpleName}")
        }
    }

    private fun applyXmlEdits(doc: org.w3c.dom.Document, op: OivXmlOperation) {
        for (add in op.adds) OivEdits.applyXmlAdd(doc, add, { log(it) })
        for (replace in op.replacements) OivEdits.applyXmlReplace(doc, replace, { log(it) })
        for (remove in op.removals) OivEdits.applyXmlRemove(doc, remove, { log(it) })
    }

    private fun writeBack(parent: ArchiveSupport.ArchiveHandle?, path: String, data: ByteArray) {
        if (parent != null) {
            val (dirPath, name) = ArchiveSupport.parentAndName(path)
            val dir = ArchiveSupport.ensureDirectory(parent.rpf, dirPath) ?: parent.rpf.root
            RpfFile.createFile(dir, name, data, overwrite = true)
        } else {
            gameFs.openOutput(path).use { it.write(data) }
        }
    }

    // --------------------------------------------------------------- helpers

    private fun extension(path: String): String {
        val name = ArchiveSupport.parentAndName(path).second
        val i = name.lastIndexOf('.')
        return if (i >= 0) name.substring(i).lowercase(Locale.ROOT) else ""
    }

    private fun stripModsPrefix(path: String): String {
        val normalized = ArchiveSupport.normalize(path)
        return if (normalized.startsWith("mods\\", ignoreCase = true)) normalized.substring(5) else normalized
    }

    private fun join(relative: String): String = relative.replace('\\', File.separatorChar).replace('/', File.separatorChar)
}
