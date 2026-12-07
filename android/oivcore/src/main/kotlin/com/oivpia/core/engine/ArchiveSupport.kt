package com.oivpia.core.engine

import com.oivpia.core.fs.GameFs
import com.oivpia.core.rpf.RpfDirectoryEntry
import com.oivpia.core.rpf.RpfEntry
import com.oivpia.core.rpf.RpfFile
import com.oivpia.core.rpf.RpfFileEntry
import com.oivpia.core.rpf.RpfResourceFileEntry
import java.io.File

/** Shared path/IO helpers for working with the RPF contract. */
internal object ArchiveSupport {
    fun normalize(path: String): String = path.replace('/', '\\').trimStart('\\')

    fun parentAndName(path: String): Pair<String, String> {
        val normalized = normalize(path)
        val idx = normalized.lastIndexOf('\\')
        return if (idx < 0) "" to normalized else normalized.substring(0, idx) to normalized.substring(idx + 1)
    }

    /** Walks/creates a directory path inside an RPF, mirroring EnsureDirectory in the C# installer. */
    fun ensureDirectory(rpf: RpfFile, path: String): RpfDirectoryEntry? {
        var current = rpf.root
        for (part in normalize(path).split('\\')) {
            if (part.isEmpty()) continue
            val existing = current.directories.firstOrNull { it.name.equals(part, ignoreCase = true) }
            current = existing ?: RpfFile.createDirectory(current, part) ?: return null
        }
        return current
    }

    fun findFile(rpf: RpfFile, path: String): RpfFileEntry? = rpf.findEntry(normalize(path))

    /**
     * Prefers a header-preserving raw extractor when the RPF implementation offers
     * one (CodeWalker's RpfFileHelper), otherwise falls back to the contract API.
     * Raw bytes matter for RSC7 resource entries: re-inserting decompressed bytes
     * without the header would turn a resource entry into a plain binary file.
     */
    fun rawBytes(rpf: RpfFile, entry: RpfFileEntry): ByteArray? {
        val methods = runCatching { rpf.javaClass.methods }.getOrNull().orEmpty()
        for (name in listOf("extractFileRaw", "extractRaw", "extractFileHeaderPreserved")) {
            val m = methods.firstOrNull {
                it.name == name && it.parameterCount == 1 && it.parameterTypes[0].isAssignableFrom(entry.javaClass)
            }
            if (m != null) {
                val result = runCatching {
                    m.isAccessible = true
                    m.invoke(rpf, entry) as? ByteArray
                }.getOrNull()
                if (result != null) return result
            }
        }
        val extracted = runCatching { rpf.extractFile(entry) }.getOrNull() ?: return null
        // The contract's extractFile() returns decompressed bytes without the RSC7
        // header. Rebuild a header from the entry's own flags and re-compress, so a
        // restored resource file stays a resource entry (CreateFile keys off the
        // header) and still decompresses on read.
        if (entry is RpfResourceFileEntry && !hasRsc7(extracted)) {
            val header = ByteArray(16)
            putLe(header, 0, 0x37435352u)
            putLe(header, 4, entry.resourceVersion.toUInt())
            putLe(header, 8, entry.systemFlags.value)
            putLe(header, 12, entry.graphicsFlags.value)
            val payload = runCatching { RpfFile.compressBytes(extracted) }.getOrElse { extracted }
            return header + payload
        }
        return extracted
    }

    private fun hasRsc7(data: ByteArray): Boolean =
        data.size >= 4 && u32le(data, 0) == 0x37435352u

    private fun u32le(b: ByteArray, o: Int): UInt =
        (b[o].toUInt() and 0xFFu) or ((b[o + 1].toUInt() and 0xFFu) shl 8) or
            ((b[o + 2].toUInt() and 0xFFu) shl 16) or ((b[o + 3].toUInt() and 0xFFu) shl 24)

    private fun putLe(b: ByteArray, o: Int, v: UInt) {
        b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte()
        b[o + 2] = (v shr 16).toByte(); b[o + 3] = (v shr 24).toByte()
    }

    fun delete(rpf: RpfFile, path: String): Boolean {
        val entry = findFile(rpf, path) ?: return false
        runCatching { RpfFile.deleteEntry(entry) }
        return true
    }

    /**
     * A nested archive is opened from a temporary physical file and written back
     * into its parent when finished. The RPF contract mutates the physical file
     * behind the RpfFile instance, so staging is the only way to keep nested edits
     * inside the parent archive.
     */
    class ArchiveHandle(
        val rpf: RpfFile,
        val file: File,
        val parent: ArchiveHandle?,
        val entry: RpfFileEntry?,
        val gameRel: String,
        val childPath: String? = null,
    ) {
        private val tempFiles = mutableListOf<File>()

        init { tempFiles.add(file) }

        /** Full game-relative archive path, including every nested RPF segment. */
        val archivePath: String
            get() {
                val own = childPath ?: entry?.path
                return if (parent == null || own.isNullOrBlank()) gameRel
                else parent.archivePath + "/" + own.replace('\\', '/')
            }

        fun child(childFile: File, childRpf: RpfFile, childEntry: RpfFileEntry): ArchiveHandle {
            val h = ArchiveHandle(childRpf, childFile, this, childEntry, gameRel, childEntry.path)
            tempFiles.add(childFile)
            return h
        }

        /** A newly created nested archive has no entry until it is persisted into the parent. */
        fun newChild(childFile: File, childRpf: RpfFile, path: String): ArchiveHandle {
            val h = ArchiveHandle(childRpf, childFile, this, null, gameRel, path)
            tempFiles.add(childFile)
            return h
        }

        fun persist(gameFs: GameFs) {
            var h = this
            while (h.parent != null) {
                val p = h.parent!!
                val (dirPath, name) = if (h.entry != null) {
                    parentAndName(h.entry.path)
                } else if (h.childPath != null) {
                    parentAndName(h.childPath)
                } else break
                val dir = ensureDirectory(p.rpf, dirPath) ?: p.rpf.root
                RpfFile.createFile(dir, name, h.file.readBytes(), overwrite = true)
                h = p
            }
            gameFs.writeFromCache(gameRel, h.file)
        }

        fun dispose() {
            runCatching { rpf.close() }
            for (f in tempFiles) runCatching { if (f.exists()) f.delete() }
        }
    }

    fun openArchive(gameFs: GameFs, archiveRel: String, tempDir: File, vanilla: Boolean): ArchiveHandle? {
        val parts = archiveRel.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        val firstRpf = parts.indexOfFirst { it.endsWith(".rpf", ignoreCase = true) }
        if (firstRpf < 0) return null
        var physical = parts.take(firstRpf + 1).toMutableList()
        if (vanilla && physical.firstOrNull()?.equals("mods", ignoreCase = true) == true) {
            physical = physical.drop(1).toMutableList()
        }
        val physicalRel = physical.joinToString("/")
        if (!gameFs.exists(physicalRel)) return null

        val rootFile = File.createTempFile("oiv-archive-", ".rpf", tempDir)
        gameFs.copyToCache(physicalRel, rootFile)
        val rootRpf = runCatching {
            val r = RpfFile(rootFile)
            r.scanStructure()
            r
        }.getOrElse { return null }
        val gameRelForWrite = if (vanilla) "mods/$physicalRel" else physicalRel
        var handle = ArchiveHandle(rootRpf, rootFile, null, null, gameRelForWrite)

        for (i in (firstRpf + 1) until parts.size) {
            val segment = parts[i]
            if (!segment.endsWith(".rpf", ignoreCase = true)) continue
            val searchPath = parts.subList(firstRpf + 1, i + 1).joinToString("\\")
            val entry = handle.rpf.findEntry(searchPath) ?: return null
            val data = handle.rpf.extractFile(entry) ?: return null
            val childFile = File.createTempFile("oiv-nested-", ".rpf", tempDir)
            childFile.writeBytes(data)
            val childRpf = runCatching {
                val r = RpfFile(childFile)
                r.scanStructure()
                r
            }.getOrElse { return null }
            handle = handle.child(childFile, childRpf, entry)
        }
        return handle
    }

    /** Disposes this handle and its descendants, but never an ancestor still in use. */
    fun disposeDeep(handle: ArchiveHandle?) {
        handle?.dispose()
    }

    /** Disposes a whole chain (used by uninstall, where no ancestor stays in use). */
    fun disposeAll(handle: ArchiveHandle?) {
        var h = handle
        while (h != null) {
            h.dispose()
            h = h.parent
        }
    }
}

/** Small helper used by log messages and error messages. */
internal fun RpfEntry.safeName(): String = name.ifEmpty { path }
