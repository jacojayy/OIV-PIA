/*
    Copyright(c) 2015 Neodymium

    Permission is hereby granted, free of charge, to any person obtaining a copy
    of this software and associated documentation files (the "Software"), to deal
    in the Software without restriction, including without limitation the rights
    to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
    copies of the Software, and to permit persons to whom the Software is
    furnished to do so, subject to the following conditions:

    The above copyright notice and this permission notice shall be included in
    all copies or substantial portions of the Software.

    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
    FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
    AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
    LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
    OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
    THE SOFTWARE.
*/

// Faithful Kotlin/JVM port of CodeWalker.Core/GameFiles/RpfFile.cs.
// All file access uses java.io.RandomAccessFile; no Android APIs here.
package com.oivpia.core.rpf

import com.oivpia.core.rpf.io.DataReader
import com.oivpia.core.rpf.io.DataWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.util.ArrayDeque
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

class RpfFile(private val filePath: File) {
    var name: String = filePath.name
    var path: String = filePath.name.lowercase()
    var fileSize: Long = 0L
    var lastError: String = ""

    internal val randomAccess: RandomAccessFile = RandomAccessFile(filePath, "rw")
    internal val ioLock: Any = Any() // shared with children and parent chain

    private var _root: RpfDirectoryEntry = RpfDirectoryEntry().also {
        it.file = this
        it.name = ""
        it.nameLower = ""
        it.path = path
    }

    /** Root directory (replaced by the parsed one after [scanStructure]). */
    val root: RpfDirectoryEntry get() = _root

    var encryption: RpfEncryption = RpfEncryption.OPEN
    internal var version: UInt = 0x52504637u
    internal var entryCount: UInt = 0u
    internal var namesLength: UInt = 0u
    internal var startPos: Long = 0L
    internal var isAesEncrypted: Boolean = false
    internal var isNgEncrypted: Boolean = false

    internal var allEntries: MutableList<RpfEntry> = mutableListOf()
    internal val children: MutableList<RpfFile> = mutableListOf()
    internal var parent: RpfFile? = null
    internal var parentFileEntry: RpfBinaryFileEntry? = null

    init {
        fileSize = randomAccess.length()
    }

    /** Child-archive constructor: shares the physical file with its parent. */
    internal constructor(
        physical: File,
        childName: String,
        childPath: String,
        childSize: Long,
        parentFile: RpfFile,
        entry: RpfBinaryFileEntry,
    ) : this(physical) {
        this.name = childName
        this.nameLowerLocal = childName.lowercase()
        this.path = childPath.lowercase()
        this.fileSize = childSize
        this.parent = parentFile
        this.parentFileEntry = entry
        this.ioLockRef = parentFile.ioLock
        this.startPos = parentFile.startPos + entry.fileOffset.toLong() * 512L
    }

    // A val cannot be reassigned; children need to share the parent's lock.
    private var nameLowerLocal: String = name.lowercase()
    private var ioLockRef: Any? = null

    internal val lock: Any get() = ioLockRef ?: ioLock

    internal var nameLower: String
        get() = nameLowerLocal
        set(value) { nameLowerLocal = value }

    internal fun topParent(): RpfFile {
        var p = this
        while (p.parent != null) p = p.parent!!
        return p
    }

    internal val physicalFile: File get() = topParent().filePath

    /** Releases this archive's file handle (and those of its children). */
    fun close() {
        for (child in children) child.close()
        randomAccess.close()
    }

    /**
     * Port of RpfFile.Defragment: packs every payload into consecutive 512-byte
     * blocks starting just after the header, then truncates the physical file.
     * Children are defragmented first; their start positions are updated when
     * their parent entry moves.
     */
    fun defragment(progress: ((String, Float) -> Unit)? = null) {
        synchronized(lock) {
            for (child in children.toList()) child.defragment(progress)
            val allFiles = allEntries.mapNotNull { it as? RpfFileEntry }.sortedBy { it.fileOffset }
            var destBlock = headerBlockCount()
            val buffer = ByteArray(16384)
            for ((i, entry) in allFiles.withIndex()) {
                progress?.invoke("Relocating ${entry.name}...", i.toFloat() / allFiles.size.coerceAtLeast(1))
                val sourceBlock = entry.fileOffset.toLong()
                val blockCount = getBlockCount(entry.fileSize)
                if (sourceBlock > destBlock) {
                    var source = startPos + sourceBlock * 512L
                    var dest = startPos + destBlock * 512L
                    var remaining = blockCount * 512L
                    while (remaining > 0) {
                        val n = minOf(remaining, buffer.size.toLong()).toInt()
                        randomAccess.seek(source)
                        randomAccess.readFully(buffer, 0, n)
                        randomAccess.seek(dest)
                        randomAccess.write(buffer, 0, n)
                        source += n
                        dest += n
                        remaining -= n
                    }
                    entry.fileOffset = destBlock.toUInt()
                    findChildArchive(entry)?.updateStartPos(startPos + entry.fileOffset.toLong() * 512L)
                }
                destBlock += blockCount
            }
            fileSize = destBlock * 512L
            writeHeader()
            val pe = parentFileEntry
            if (pe != null) {
                pe.uncompressedSize = fileSize.toUInt()
                pe.storedSize = 0u
                parent?.writeHeader()
            }
            if (parent == null) randomAccess.setLength(fileSize)
        }
    }

    // ------------------------------------------------------------------ reading

    /** Reads the RPF7 header, names and directory tree, then recurses into child RPFs. */
    fun scanStructure() {
        synchronized(lock) {
            try {
                scanStructureInternal()
            } catch (e: IOException) {
                lastError = e.toString()
                throw e
            }
        }
    }

    private fun scanStructureInternal() {
        randomAccess.seek(startPos)
        readHeader()
        children.clear()
        allEntries.forEach { entry ->
            val bin = entry as? RpfBinaryFileEntry ?: return@forEach
            val lname = bin.nameLower
            if (!lname.endsWith(".rpf", ignoreCase = true)) return@forEach
            randomAccess.seek(startPos + bin.fileOffset.toLong() * 512L)
            val child = RpfFile(physicalFile, bin.name, bin.path, bin.fileSize, this, bin)
            child.scanStructureInternal()
            children.add(child)
        }
    }

    private fun headerField(): UInt {
        val b = ByteArray(4)
        readFully(b)
        var v = 0u
        for (i in 3 downTo 0) v = (v shl 8) or (b[i].toUInt() and 0xFFu)
        return v
    }

    private fun readFully(b: ByteArray) {
        var off = 0
        while (off < b.size) {
            val n = randomAccess.read(b, off, b.size - off)
            if (n < 0) throw RpfException("Unexpected end of archive '$name'")
            off += n
        }
    }

    private fun readHeader() {
        startPos = randomAccess.filePointer
        version = headerField()
        entryCount = headerField()
        namesLength = headerField()
        encryption = RpfEncryption.from(headerField())

        if (version != 0x52504637u) {
            throw RpfException("Invalid RPF header in '$name': expected RPF7, got 0x${version.toString(16)}")
        }
        val entriesLen = entryCount.toLong() * 16L
        val namesLen = namesLength.toLong()
        val available = randomAccess.length() - startPos - 16L
        if (entriesLen < 0 || entriesLen + namesLen > available) {
            throw RpfException("Corrupt RPF header in '$name': $entryCount entries / $namesLen name bytes do not fit in file")
        }

        val entriesData = ByteArray(entriesLen.toInt())
        readFully(entriesData)
        val namesData = ByteArray(namesLen.toInt())
        readFully(namesData)

        val plainEntries: ByteArray
        val plainNames: ByteArray
        when (encryption) {
            RpfEncryption.NONE, RpfEncryption.OPEN -> {
                plainEntries = entriesData
                plainNames = namesData
            }
            RpfEncryption.AES -> {
                isAesEncrypted = true
                plainEntries = GtaCrypto.decryptAes(entriesData)
                plainNames = GtaCrypto.decryptAes(namesData)
            }
            else -> { // NG and unknown: CodeWalker assumes NG
                isNgEncrypted = true
                val len = fileSize.toUInt()
                plainEntries = GtaCrypto.decryptNg(entriesData, name, len)
                plainNames = GtaCrypto.decryptNg(namesData, name, len)
            }
        }

        val er = DataReader(plainEntries)
        val nr = DataReader(plainNames)
        val parsed = mutableListOf<RpfEntry>()
        repeat(entryCount.toInt()) {
            val y = er.readUInt32()
            val x = er.readUInt32()
            er.position -= 8
            val e: RpfEntry = when {
                x == 0x7FFFFF00u -> RpfDirectoryEntry()
                (x and 0x80000000u) == 0u -> RpfBinaryFileEntry()
                else -> RpfResourceFileEntry()
            }
            e.file = this
            e.h1 = y
            e.h2 = x
            e.readEntry(er)
            nr.position = e.nameOffset.toInt()
            val n = nr.readString()
            e.name = if (n.length > 256) n.substring(0, 256) else n
            e.nameLower = e.name.lowercase()
            if (e is RpfResourceFileEntry) e.isEncrypted = e.nameLower.endsWith(".ysc")
            parsed.add(e)
        }
        if (parsed.isEmpty()) throw RpfException("RPF '$name' has no entries")

        allEntries = parsed
        val newRoot = parsed[0] as? RpfDirectoryEntry
            ?: throw RpfException("RPF '$name' has a non-directory root entry")
        _root = newRoot
        newRoot.path = path.lowercase()

        val stack = ArrayDeque<RpfDirectoryEntry>()
        stack.add(newRoot)
        while (stack.isNotEmpty()) {
            val item = stack.removeLast()
            val start = item.entriesIndex.toLong()
            val end = start + item.entriesCount.toLong()
            if (start < 0 || end > parsed.size || end < start) {
                throw RpfException("Corrupt directory entry '${item.name}' in '$name'")
            }
            for (i in start.toInt() until end.toInt()) {
                val e = parsed[i]
                e.parent = item
                when (e) {
                    is RpfDirectoryEntry -> {
                        e.path = item.path + "\\" + e.nameLower
                        item.directories.add(e)
                        stack.add(e)
                    }
                    is RpfFileEntry -> {
                        e.path = item.path + "\\" + e.nameLower
                        item.files.add(e)
                    }
                }
            }
        }
        randomAccess.seek(startPos)
    }

    // ---------------------------------------------------------------- extraction

    /** Extracts a file entry to a fresh byte array (decrypted and decompressed). */
    fun extractFile(entry: RpfFileEntry): ByteArray {
        val owner = entry.file ?: this
        synchronized(owner.lock) {
            val raf = owner.randomAccess
            raf.seek(owner.startPos + entry.fileOffset.toLong() * 512L)
            return when (entry) {
                is RpfBinaryFileEntry -> extractBinary(entry, raf, owner)
                is RpfResourceFileEntry -> extractResource(entry, raf, owner)
                else -> ByteArray(0)
            }
        }
    }

    private fun extractBinary(entry: RpfBinaryFileEntry, raf: RandomAccessFile, owner: RpfFile): ByteArray {
        val len = entry.fileSize
        if (len <= 0) return ByteArray(0)
        val bytes = ByteArray(len.toInt())
        readFully(raf, bytes)
        var data = bytes
        if (entry.isEncrypted) {
            data = if (owner.isAesEncrypted) GtaCrypto.decryptAes(bytes)
            else GtaCrypto.decryptNg(bytes, entry.name, entry.uncompressedSize)
        }
        return if (entry.storedSize > 0u) (decompress(data) ?: data) else data
    }

    private fun extractResource(entry: RpfResourceFileEntry, raf: RandomAccessFile, owner: RpfFile): ByteArray {
        if (entry.storedSize == 0u) return ByteArray(0)
        val len = entry.storedSize.toLong() - 16L
        if (len < 0) throw RpfException("Resource '${entry.name}' is smaller than its 16-byte RSC header")
        raf.seek(raf.filePointer + 16L)
        val bytes = ByteArray(len.toInt())
        readFully(raf, bytes)
        var data = bytes
        if (entry.isEncrypted) {
            data = if (owner.isAesEncrypted) GtaCrypto.decryptAes(bytes)
            else GtaCrypto.decryptNg(bytes, entry.name, entry.storedSize)
        }
        return decompress(data) ?: data
    }

    private fun readFully(raf: RandomAccessFile, b: ByteArray) {
        var off = 0
        while (off < b.size) {
            val n = raf.read(b, off, b.size - off)
            if (n < 0) throw RpfException("Unexpected end of archive while reading file data")
            off += n
        }
    }

    /** Raw DEFLATE (the format CodeWalker's DeflateStream uses), with zlib fallback. */
    fun decompressBytes(data: ByteArray): ByteArray =
        decompress(data) ?: throw RpfException("Could not decompress data")

    // ------------------------------------------------------------------ lookup

    private fun splitPath(p: String): List<String> =
        p.replace('/', '\\').split('\\').filter { it.isNotEmpty() }.map { it.lowercase() }

    /** Case-insensitive lookup; both '\' and '/' are accepted as separators. */
    fun findEntry(path: String): RpfFileEntry? {
        var parts = splitPath(path)
        val rootName = root.name.lowercase()
        val idx = parts.indexOfLast { it == rootName }
        if (idx >= 0) parts = parts.drop(idx + 1)
        if (parts.isEmpty()) return null
        var dir = root
        for (p in parts.dropLast(1)) {
            dir = dir.directories.firstOrNull { it.nameLower == p } ?: return null
        }
        return dir.files.firstOrNull { it.nameLower == parts.last() }
    }

    fun findDirectory(path: String): RpfDirectoryEntry? {
        var parts = splitPath(path)
        val rootName = root.name.lowercase()
        val idx = parts.indexOfLast { it == rootName }
        if (idx >= 0) parts = parts.drop(idx + 1)
        if (parts.isEmpty()) return root
        var dir = root
        for (p in parts) {
            dir = dir.directories.firstOrNull { it.nameLower == p } ?: return null
        }
        return dir
    }

    fun getFiles(folder: String, recurse: Boolean): List<RpfFileEntry> {
        val result = mutableListOf<RpfFileEntry>()
        collectFiles(findDirectory(folder) ?: return result, result, recurse)
        return result
    }

    private fun collectFiles(dir: RpfDirectoryEntry, result: MutableList<RpfFileEntry>, recurse: Boolean) {
        result.addAll(dir.files)
        if (recurse) for (sub in dir.directories) collectFiles(sub, result, true)
    }

    internal fun findChildArchive(entry: RpfFileEntry): RpfFile? =
        children.firstOrNull { it.parentFileEntry === entry }

    internal fun updateStartPos(newStart: Long) {
        startPos = newStart
        for (child in children) {
            val pe = child.parentFileEntry ?: continue
            child.startPos = startPos + pe.fileOffset.toLong() * 512L
            child.updateStartPos(child.startPos)
        }
    }

    override fun toString(): String = path

    // ------------------------------------------------------ header writing core

    private fun padLength(l: Long, n: Long): Long {
        val rem = l % n
        return l + if (rem > 0L) n - rem else 0L
    }

    private fun padBuffer(buf: ByteArray, n: Int): ByteArray {
        val newLen = padLength(buf.size.toLong(), n.toLong()).toInt()
        if (newLen == buf.size) return buf
        return buf.copyOf(newLen)
    }

    private fun writePadding(to: Long) {
        while (randomAccess.filePointer < to) {
            val remain = to - randomAccess.filePointer
            randomAccess.write(ByteArray(minOf(remain, 65536L).toInt()))
        }
    }

    private fun ensureAllEntries() {
        val list = mutableListOf<RpfEntry>()
        list.add(root)
        val stack = ArrayDeque<RpfDirectoryEntry>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val item = stack.removeLast()
            item.entriesCount = (item.directories.size + item.files.size).toUInt()
            item.entriesIndex = list.size.toUInt()
            val temp = mutableListOf<RpfEntry>()
            temp.addAll(item.directories)
            temp.addAll(item.files)
            temp.sortWith(compareBy<String> { it.name })
            for (e in temp) {
                list.add(e)
                if (e is RpfDirectoryEntry) stack.add(e)
            }
        }
        allEntries = list
        entryCount = list.size.toUInt()
    }

    private fun headerNamesData(): ByteArray {
        val out = DataWriter()
        val offsets = LinkedHashMap<String, UInt>()
        for (e in allEntries) {
            val name = e.name
            val off = offsets[name]
            if (off != null) {
                e.nameOffset = off
            } else {
                e.nameOffset = out.length.toUInt()
                offsets[name] = e.nameOffset
                out.writeString(name)
            }
        }
        return padBuffer(out.toByteArray(), 16)
    }

    private fun headerEntriesData(): ByteArray {
        val out = DataWriter()
        for (e in allEntries) e.writeEntry(out)
        return out.toByteArray()
    }

    internal fun headerBlockCount(): Long {
        val used = 16L + entryCount.toLong() * 16L + namesLength.toLong()
        return getBlockCount(used)
    }

    internal fun writeHeader() {
        val names = headerNamesData()
        namesLength = names.size.toUInt()
        val headerBytes = headerBlockCount() * 512L
        ensureSpace(null, headerBytes)

        var entries = headerEntriesData()
        var namesOut = names
        when (encryption) {
            RpfEncryption.AES -> {
                entries = GtaCrypto.encryptAes(entries)
                namesOut = GtaCrypto.encryptAes(namesOut)
                isAesEncrypted = true
            }
            RpfEncryption.NG -> throw UnsupportedOperationException(
                "Writing NG-encrypted RPFs is not supported; call ensureValidEncryption(file) to convert to OPEN first")
            else -> Unit
        }

        val out = DataWriter()
        out.writeUInt32(version)
        out.writeUInt32(entryCount)
        out.writeUInt32(namesLength)
        out.writeUInt32(encryption.value)
        out.writeBytes(entries)
        out.writeBytes(namesOut)
        randomAccess.seek(startPos)
        randomAccess.write(out.toByteArray())
        writePadding(startPos + headerBytes)
    }

    private fun findFirstFileAfter(block: UInt): RpfFileEntry? {
        var next: RpfFileEntry? = null
        for (e in allEntries) {
            val f = e as? RpfFileEntry ?: continue
            if (f.fileOffset > block && (next == null || f.fileOffset < next!!.fileOffset)) next = f
        }
        return next
    }

    private fun findHole(reqBlocks: Long, ignoreStart: Long, ignoreEnd: Long): Long {
        val files = allEntries.mapNotNull { it as? RpfFileEntry }.sortedBy { it.fileOffset }
        var found = 0L
        var foundSize = Long.MAX_VALUE
        var e1Next = headerBlockCount()
        for (e2 in files) {
            val e2Cnt = getBlockCount(e2.fileSize)
            val e2Beg = e2.fileOffset.toLong()
            val e1End = e1Next
            e1Next = e2Beg + e2Cnt
            if (e2Beg > ignoreStart && e1End < ignoreEnd) continue
            if (e1End < e2Beg) {
                val space = e2Beg - e1End
                if (space >= reqBlocks && space < foundSize) {
                    found = e1End
                    foundSize = space
                }
            }
        }
        return found
    }

    private fun findEndBlock(): Long {
        var end = 0L
        for (e in allEntries) {
            val f = e as? RpfFileEntry ?: continue
            val eEnd = f.fileOffset.toLong() + getBlockCount(f.fileSize)
            if (eEnd > end) end = eEnd
        }
        if (end == 0L) end = headerBlockCount()
        return end
    }

    private fun growArchive(newBlockCount: Long) {
        val newSize = newBlockCount * 512L
        if (newSize <= fileSize) return
        fileSize = newSize
        if (randomAccess.length() < startPos + newSize) randomAccess.setLength(startPos + newSize)
        val p = parent ?: return
        val pe = parentFileEntry ?: throw RpfException("Can't grow archive '$path': parent entry is null")
        pe.uncompressedSize = newSize.toUInt()
        pe.storedSize = 0u
        p.ensureSpace(pe, newSize)
    }

    private fun relocateFile(f: RpfFileEntry, newBlock: UInt) {
        val flen = getBlockCount(f.fileSize)
        val fbeg = f.fileOffset.toLong()
        val fend = fbeg + flen
        val nbeg = newBlock.toLong()
        val nend = nbeg + flen
        if (nend > fbeg && nbeg < fend) {
            throw RpfException("Unable to relocate '${f.path}': new position is inside the original")
        }
        val source = startPos + fbeg * 512L
        var dest = startPos + nbeg * 512L
        var length = flen * 512L
        val buffer = ByteArray(16384)
        if (dest > source) {
            // Copy backwards so overlapping regions are not overwritten.
            while (length > 0) {
                val chunk = minOf(length, buffer.size.toLong()).toInt()
                randomAccess.seek(source + length - chunk)
                randomAccess.readFully(buffer, 0, chunk)
                randomAccess.seek(dest + length - chunk)
                randomAccess.write(buffer, 0, chunk)
                length -= chunk.toLong()
            }
        } else {
            var src = source
            while (length > 0) {
                val chunk = minOf(length, buffer.size.toLong()).toInt()
                randomAccess.seek(src)
                randomAccess.readFully(buffer, 0, chunk)
                randomAccess.seek(dest)
                randomAccess.write(buffer, 0, chunk)
                src += chunk.toLong()
                dest += chunk.toLong()
                length -= chunk.toLong()
            }
        }
        writePadding(startPos + nend * 512L)
        f.fileOffset = newBlock
        findChildArchive(f)?.updateStartPos(startPos + nbeg * 512L)
    }

    private fun ensureSpace(e: RpfFileEntry?, bytecount: Long) {
        val blockCount = getBlockCount(bytecount)
        val startBlock = e?.fileOffset ?: 0u
        val endBlock = startBlock.toLong() + blockCount
        var next = findFirstFileAfter(startBlock)
        while (next != null) {
            if (next.fileOffset.toLong() >= endBlock) break
            val entryBlocks = getBlockCount(next.fileSize)
            var newBlock = findHole(entryBlocks, startBlock.toLong(), endBlock)
            if (newBlock == 0L) {
                newBlock = findEndBlock()
                growArchive(newBlock + entryBlocks)
            }
            relocateFile(next, newBlock.toUInt())
            next = findFirstFileAfter(startBlock)
        }
        if (next == null) {
            val newBlock = findEndBlock()
            growArchive(newBlock + (if (e != null) blockCount else 0L))
        }
        if (e != null) writeHeader()
    }

    private fun insertFileSpace(entry: RpfFileEntry) {
        val blocks = getBlockCount(entry.fileSize)
        entry.fileOffset = findHole(blocks, 0L, 0L).toUInt()
        if (entry.fileOffset == 0u) {
            entry.fileOffset = findEndBlock().toUInt()
            growArchive(entry.fileOffset.toLong() + blocks)
        }
        ensureAllEntries()
        writeHeader()
    }

    private fun writeNewArchive(newEncryption: RpfEncryption) {
        encryption = newEncryption
        version = 0x52504637u
        isAesEncrypted = newEncryption == RpfEncryption.AES
        isNgEncrypted = newEncryption == RpfEncryption.NG
        startPos = randomAccess.filePointer
        ensureAllEntries()
        writeHeader()
        fileSize = randomAccess.filePointer - startPos
    }

    // ------------------------------------------------------- companion mutations

    companion object {
        internal class RpfException(message: String, cause: Throwable? = null) : IOException(message, cause)

        internal fun getBlockCount(bytes: Long): Long = (bytes + 511L) / 512L

        fun decompress(data: ByteArray): ByteArray? {
            if (data.isEmpty()) return ByteArray(0)
            val raw = inflate(data, true)
            return raw ?: inflate(data, false)
        }

        private fun inflate(data: ByteArray, nowrap: Boolean): ByteArray? {
            val inf = Inflater(nowrap)
            try {
                inf.setInput(data)
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16384)
                while (!inf.finished()) {
                    val n = try {
                        inf.inflate(buf)
                    } catch (e: DataFormatException) {
                        return null
                    }
                    if (n == 0) {
                        if (inf.needsDictionary() || inf.needsInput()) return null
                        break
                    }
                    if (out.size().toLong() + n > MAX_DECOMPRESSED) {
                        throw RpfException("Decompressed data exceeds $MAX_DECOMPRESSED bytes")
                    }
                    out.write(buf, 0, n)
                }
                return out.toByteArray()
            } finally {
                inf.end()
            }
        }

        private const val MAX_DECOMPRESSED = 1024L * 1024L * 1024L

        /** Raw DEFLATE compression. */
        fun compressBytes(data: ByteArray): ByteArray {
            val def = Deflater(Deflater.DEFAULT_COMPRESSION, true)
            try {
                def.setInput(data)
                def.finish()
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16384)
                while (!def.finished()) {
                    val n = def.deflate(buf)
                    if (n == 0) break
                    out.write(buf, 0, n)
                }
                return out.toByteArray()
            } finally {
                def.end()
            }
        }

        /** Creates a new top-level RPF7 archive at [path]. */
        fun createNew(path: File, encryption: RpfEncryption = RpfEncryption.OPEN): RpfFile {
            if (path.exists()) throw RpfException("File $path already exists!")
            val parent = path.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                throw RpfException("Unable to create directory $parent")
            }
            if (!path.createNewFile()) throw RpfException("Unable to create file $path")
            val file = RpfFile(path)
            synchronized(file.lock) {
                file.randomAccess.seek(0L)
                file.writeNewArchive(encryption)
                file.randomAccess.setLength(file.fileSize)
            }
            return file
        }

        /** Creates a new empty RPF inside a directory of a parent archive. */
        fun createNew(
            dir: RpfDirectoryEntry,
            name: String,
            encryption: RpfEncryption = RpfEncryption.OPEN,
        ): RpfFile {
            val parent = dir.owner
            val namel = name.lowercase()
            val rpath = dir.path + "\\" + namel
            val physical = parent.physicalFile
            if (!physical.exists()) throw RpfException("Root RPF file $physical does not exist!")

            val child = RpfFile(physical, name, rpath, 512L, parent, RpfBinaryFileEntry())
            val entry = child.parentFileEntry!!
            entry.parent = dir
            entry.file = parent
            entry.fileOffset = 0u
            entry.storedSize = 0u
            entry.uncompressedSize = child.fileSize.toUInt()
            entry.encryptionType = 0u
            entry.isEncrypted = false
            entry.path = rpath
            entry.name = name
            entry.nameLower = namel
            entry.nameHash = JenkHash.genHash(name)
            entry.shortNameHash = JenkHash.genHash(entry.shortNameLower())
            dir.files.add(entry)
            parent.children.add(child)

            synchronized(parent.lock) {
                parent.insertFileSpace(entry)
                child.startPos = parent.startPos + entry.fileOffset.toLong() * 512L
                child.randomAccess.seek(child.startPos)
                child.writeNewArchive(encryption)
                var current: RpfFile? = parent
                while (current != null) {
                    current.ensureAllEntries()
                    current.writeHeader()
                    current = current.parent
                }
            }
            return child
        }

        fun createDirectory(parent: RpfDirectoryEntry, name: String): RpfDirectoryEntry {
            val rpf = parent.owner
            val namel = name.lowercase()
            val rpath = parent.path + "\\" + namel
            if (!rpf.physicalFile.exists()) throw RpfException("Root RPF file ${rpf.physicalFile} does not exist!")
            if (parent.directories.any { it.nameLower == namel }) {
                throw RpfException("RPF Directory '$name' already exists!")
            }
            val entry = RpfDirectoryEntry()
            entry.parent = parent
            entry.file = rpf
            entry.path = rpath
            entry.name = name
            entry.nameLower = namel
            entry.nameHash = JenkHash.genHash(name)
            entry.shortNameHash = JenkHash.genHash(entry.shortNameLower())
            parent.directories.add(entry)
            synchronized(rpf.lock) {
                rpf.ensureAllEntries()
                rpf.writeHeader()
            }
            return entry
        }

        private data class Prepared(val entry: RpfFileEntry, val isRpf: Boolean, val start: Long)

        /**
         * Creates the entry and allocates space; the caller must then write the
         * payload at [Prepared.start]. Shared by the byte-array and streaming paths.
         */
        private fun prepareFileEntry(
            dir: RpfDirectoryEntry,
            name: String,
            originalSize: Long,
            payloadSize: Long,
            header: ByteArray,
            compressed: Boolean,
            overwrite: Boolean,
        ): Prepared {
            val parent = dir.owner
            val namel = name.lowercase()
            if (overwrite) {
                val existing = dir.files.firstOrNull { it.nameLower == namel }
                if (existing != null) deleteEntry(existing)
            }
            val rpath = dir.path + "\\" + namel
            if (!parent.physicalFile.exists()) throw RpfException("Root RPF file ${parent.physicalFile} does not exist!")
            val hdr = if (header.size >= 4) u32(header, 0) else 0u

            val entry: RpfFileEntry
            if (hdr == 0x37435352u) { // RSC7 resource
                val re = RpfResourceFileEntry()
                re.systemFlags = RpfResourcePageFlags(u32(header, 8))
                re.graphicsFlags = RpfResourcePageFlags(u32(header, 12))
                re.storedSize = payloadSize.toUInt()
                entry = re
            } else {
                val be = RpfBinaryFileEntry()
                be.uncompressedSize = originalSize.toUInt()
                be.storedSize = if (compressed) payloadSize.toUInt() else 0u
                be.encryptionType = 0u
                be.isEncrypted = false
                entry = be
            }
            val isRpf = namel.endsWith(".rpf") && hdr == 0x52504637u
            entry.parent = dir
            entry.file = parent
            entry.path = rpath
            entry.name = name
            entry.nameLower = namel
            entry.nameHash = JenkHash.genHash(name)
            entry.shortNameHash = JenkHash.genHash(entry.shortNameLower())

            if (dir.files.any { it.nameLower == entry.nameLower }) {
                throw RpfException("File '${entry.name}' already exists!")
            }
            dir.files.add(entry)
            synchronized(parent.lock) {
                parent.insertFileSpace(entry)
            }
            return Prepared(entry, isRpf, parent.startPos + entry.fileOffset.toLong() * 512L)
        }

        private fun u32(b: ByteArray, off: Int): UInt {
            var v = 0u
            for (i in 0..3) v = v or ((b[off + i].toUInt() and 0xFFu) shl (8 * i))
            return v
        }

        private fun finishFile(prepared: Prepared, writtenSize: Long) {
            val entry = prepared.entry
            val parent = entry.owner
            val end = prepared.start + getBlockCount(entry.fileSize) * 512L
            synchronized(parent.lock) {
                parent.randomAccess.seek(prepared.start + writtenSize)
                parent.writePadding(end)
                if (prepared.isRpf && writtenSize >= 16L) {
                    val child = RpfFile(
                        parent.physicalFile, entry.name, entry.path, writtenSize, parent,
                        entry as RpfBinaryFileEntry)
                    child.startPos = prepared.start
                    child.scanStructureInternal()
                    parent.children.add(child)
                }
            }
        }

        /** Creates or replaces a file entry with the given bytes. */
        fun createFile(
            dir: RpfDirectoryEntry,
            name: String,
            data: ByteArray,
            overwrite: Boolean = true,
        ): RpfFileEntry {
            val header = data.copyOfRange(0, minOf(16, data.size))
            val hdr = if (data.size >= 4) u32(data, 0) else 0u
            val namel = name.lowercase()
            val isRpf = namel.endsWith(".rpf") && hdr == 0x52504637u
            val isAwc = namel.endsWith(".awc")

            var payload = data
            var compressed = false
            if (hdr != 0x37435352u && !isRpf && !isAwc && data.isNotEmpty()) {
                val deflated = compressBytes(data)
                if (deflated.size in 1..0xFFFFFF) {
                    payload = deflated
                    compressed = true
                }
            }
            // Huge RSC7 payloads hide their true size in these bytes of the header.
            if (hdr == 0x37435352u && data.size >= 0xFFFFFF && payload.size >= 16) {
                val len = data.size.toUInt()
                payload[7] = len.toByte()
                payload[14] = (len shr 8).toByte()
                payload[5] = (len shr 16).toByte()
                payload[2] = (len shr 24).toByte()
            }
            val prepared = prepareFileEntry(
                dir, name, data.size.toLong(), payload.size.toLong(), header, compressed, overwrite)
            synchronized(prepared.entry.owner.lock) {
                prepared.entry.owner.randomAccess.seek(prepared.start)
                prepared.entry.owner.randomAccess.write(payload)
            }
            finishFile(prepared, payload.size.toLong())
            return prepared.entry
        }

        /**
         * Streaming variant for large payloads: data larger than 16 MiB is stored
         * uncompressed (16 MiB is the RPF header's maximum size field).
         */
        fun createFileFromSource(
            dir: RpfDirectoryEntry,
            name: String,
            source: File,
            overwrite: Boolean = true,
        ): RpfFileEntry {
            if (!source.exists()) throw RpfException("Source file $source does not exist")
            val size = source.length()
            val header = ByteArray(minOf(16L, size).toInt())
            RandomAccessFile(source, "r").use { it.readFully(header) }
            val hdr = if (header.size >= 4) u32(header, 0) else 0u
            val namel = name.lowercase()
            val compress = size in 1L..0xFFFFFFL &&
                    hdr != 0x37435352u &&
                    !namel.endsWith(".rpf") && !namel.endsWith(".awc")
            val deflated: ByteArray? = if (compress) compressBytes(source.readBytes()) else null
            val payloadSize = deflated?.size?.toLong() ?: size

            if (hdr == 0x37435352u && size >= 0xFFFFFFL && header.size >= 16) {
                val len = size.toUInt()
                header[7] = len.toByte()
                header[14] = (len shr 8).toByte()
                header[5] = (len shr 16).toByte()
                header[2] = (len shr 24).toByte()
            }
            val prepared = prepareFileEntry(
                dir, name, size, payloadSize, header, compress, overwrite)
            val owner = prepared.entry.owner
            synchronized(owner.lock) {
                owner.randomAccess.seek(prepared.start)
                var written = 0L
                if (deflated != null) {
                    owner.randomAccess.write(deflated)
                    written = deflated.size.toLong()
                } else {
                    // Write the (possibly patched) RSC7 header first.
                    if (header.isNotEmpty()) owner.randomAccess.write(header)
                    FileChannel.open(source.toPath(), java.nio.file.StandardOpenOption.READ).use { channel ->
                        var pos = header.size.toLong()
                        while (pos < size) {
                            val n = channel.transferTo(pos, minOf(65536L, size - pos), owner.randomAccess.channel)
                            if (n <= 0L) throw RpfException("Unable to read $source")
                            pos += n
                        }
                    }
                    written = size
                }
            }
            finishFile(prepared, written)
            return prepared.entry
        }

        fun renameEntry(entry: RpfEntry, newName: String) {
            val rpf = entry.owner
            synchronized(rpf.lock) {
                entry.name = newName
                entry.nameLower = newName.lowercase()
                entry.path = parentPath(entry.path) + newName
                if (entry is RpfFileEntry) {
                    entry.nameHash = JenkHash.genHash(newName)
                    entry.shortNameHash = JenkHash.genHash(entry.shortNameLower())
                } else {
                    entry.nameHash = JenkHash.genHash(newName)
                    entry.shortNameHash = JenkHash.genHash(entry.shortNameLower())
                }
                rpf.ensureAllEntries()
                rpf.writeHeader()
                if (entry is RpfDirectoryEntry) rpf.updatePaths(entry)
            }
        }

        fun renameArchive(file: RpfFile, newName: String) {
            synchronized(file.lock) {
                file.name = newName
                file.nameLower = newName.lowercase()
                file.path = parentPath(file.path) + newName
                file.updatePaths()
            }
        }

        private fun parentPath(path: String): String {
            val i = path.lastIndexOf('\\')
            return if (i >= 0) path.substring(0, i + 1) else ""
        }

        fun deleteEntry(entry: RpfEntry) {
            val rpf = entry.owner
            synchronized(rpf.lock) {
                if (!rpf.physicalFile.exists()) throw RpfException("Root RPF file ${rpf.physicalFile} does not exist!")
                if (entry is RpfDirectoryEntry) {
                    for (d in entry.directories.toList()) deleteEntry(d)
                    for (f in entry.files.toList()) deleteEntry(f)
                }
                val parentDir = entry.parent ?: throw RpfException("Parent directory of '$entry' is null")
                if (entry is RpfDirectoryEntry) parentDir.directories.remove(entry)
                if (entry is RpfFileEntry) {
                    parentDir.files.remove(entry)
                    val child = rpf.findChildArchive(entry)
                    if (child != null) rpf.children.remove(child)
                }
                rpf.ensureAllEntries()
                rpf.writeHeader()
            }
        }

        fun findChildArchive(file: RpfFile, entry: RpfFileEntry): RpfFile? = file.findChildArchive(entry)

        fun isValidEncryption(file: RpfFile, recursive: Boolean = false): Boolean {
            if (file.encryption != RpfEncryption.OPEN) return false
            var p = file.parent
            while (p != null) {
                if (p.encryption != RpfEncryption.OPEN) return false
                p = p.parent
            }
            if (recursive) {
                val stack = ArrayDeque(file.children)
                while (stack.isNotEmpty()) {
                    val c = stack.removeLast()
                    if (c.encryption != RpfEncryption.OPEN) return false
                    stack.addAll(c.children)
                }
            }
            return true
        }

        /** Converts this archive (and optionally child/parent archives) to OPEN. */
        fun ensureValidEncryption(
            file: RpfFile,
            confirm: (RpfFile) -> Boolean = { true },
            recursive: Boolean = true,
        ): Boolean {
            val files = mutableListOf<RpfFile>()
            if (recursive) {
                val stack = ArrayDeque<RpfFile>()
                stack.addAll(file.children)
                while (stack.isNotEmpty()) {
                    val c = stack.removeLast()
                    if (c.encryption != RpfEncryption.OPEN) files.add(c)
                    stack.addAll(c.children)
                }
                files.reverse()
            }
            var f: RpfFile? = file
            while (f != null) {
                if (f.encryption != RpfEncryption.OPEN) {
                    if (!confirm(f)) return false
                    files.add(f)
                }
                f = f.parent
            }
            files.reverse()
            for (c in files) setEncryptionType(c, RpfEncryption.OPEN)
            return true
        }

        fun setEncryptionType(file: RpfFile, encryption: RpfEncryption) {
            if (encryption == RpfEncryption.NG) {
                throw UnsupportedOperationException("Writing NG-encrypted RPFs is not supported")
            }
            synchronized(file.lock) {
                file.encryption = encryption
                file.writeHeader()
            }
        }

        private fun RpfFile.updatePaths(dir: RpfDirectoryEntry? = null) {
            val d = dir ?: root.also { it.path = path.lowercase() }
            for (f in d.files) {
                f.path = d.path + "\\" + f.nameLower
                if (f is RpfBinaryFileEntry && f.nameLower.endsWith(".rpf")) {
                    val child = findChildArchive(f)
                    if (child != null) {
                        child.path = f.path
                        child.updatePaths()
                    }
                }
            }
            for (sub in d.directories) {
                sub.path = d.path + "\\" + sub.nameLower
                updatePaths(sub)
            }
        }
    }
}
