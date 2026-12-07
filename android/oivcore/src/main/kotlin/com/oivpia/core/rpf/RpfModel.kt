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

// Ported from CodeWalker.Core/GameFiles/RpfFile.cs (entry classes) and
// CodeWalker.Core/GameFiles/Utils/Jenk.cs.
package com.oivpia.core.rpf

import com.oivpia.core.rpf.io.DataReader
import com.oivpia.core.rpf.io.DataWriter
import java.io.IOException

enum class RpfEncryption(val value: UInt) {
    NONE(0u),
    OPEN(0x4E45504Fu), // "OPEN" - unencrypted table of contents
    AES(0x0FFFFFF9u),
    NG(0x0FEFFFFFu);

    companion object {
        fun from(value: UInt): RpfEncryption =
            entries.firstOrNull { it.value == value } ?: NG // CodeWalker: unknown -> assume NG
    }
}

abstract class RpfEntry {
    var name: String = ""
    var path: String = ""
    var parent: RpfDirectoryEntry? = null
    var file: RpfFile? = null

    var nameHash: UInt = 0u
    var shortNameHash: UInt = 0u

    internal var nameOffset: UInt = 0u
    internal var h1: UInt = 0u
    internal var h2: UInt = 0u

    internal var nameLower: String = ""
        get() = field.ifEmpty { name.lowercase() }
        set(value) { field = value }

    internal abstract fun readEntry(reader: DataReader)
    internal abstract fun writeEntry(writer: DataWriter)

    internal fun shortName(): String {
        val i = name.lastIndexOf('.')
        return if (i > 0) name.substring(0, i) else name
    }

    internal fun shortNameLower(): String {
        val n = nameLower
        val i = n.lastIndexOf('.')
        return if (i > 0) n.substring(0, i) else n
    }

    internal val owner: RpfFile
        get() = file ?: throw IllegalStateException("Entry '$name' is not attached to an RPF")

    override fun toString(): String = path.ifEmpty { name }
}

class RpfDirectoryEntry : RpfEntry() {
    val directories: MutableList<RpfDirectoryEntry> = mutableListOf()
    val files: MutableList<RpfFileEntry> = mutableListOf()

    internal var entriesIndex: UInt = 0u
    internal var entriesCount: UInt = 0u

    override fun readEntry(reader: DataReader) {
        nameOffset = reader.readUInt32()
        val ident = reader.readUInt32()
        if (ident != 0x7FFFFF00u) throw IOException("Error in RPF7 directory entry (got 0x${ident.toString(16)})")
        entriesIndex = reader.readUInt32()
        entriesCount = reader.readUInt32()
    }

    override fun writeEntry(writer: DataWriter) {
        writer.writeUInt32(nameOffset)
        writer.writeUInt32(0x7FFFFF00u)
        writer.writeUInt32(entriesIndex)
        writer.writeUInt32(entriesCount)
    }
}

abstract class RpfFileEntry : RpfEntry() {
    /** Logical (uncompressed) size of the payload, as exposed to callers. */
    abstract var fileSize: Long

    /** Size stored in the RPF header (0 means uncompressed / derive from flags). */
    internal abstract var storedSize: UInt

    /** 512-byte block index of the payload inside the RPF. */
    internal abstract var fileOffset: UInt

    internal var isEncrypted: Boolean = false

    internal val sizeInBlocks: Long get() = RpfFile.getBlockCount(fileSize)

    internal fun setHashes() {
        nameHash = JenkHash.genHash(name)
        shortNameHash = JenkHash.genHash(shortNameLower())
    }

    internal fun refreshName() {
        nameLower = name.lowercase()
        setHashes()
    }
}

class RpfBinaryFileEntry : RpfFileEntry() {
    /** C# FileOffset: 512-byte block index; DESIGN calls this dataOffset. */
    var dataOffset: UInt
        get() = fileOffset
        set(value) { fileOffset = value }

    /** C# FileUncompressedSize. */
    var uncompressedSize: UInt = 0u

    /** C# EncryptionType (0 = none, 1 = encrypted). */
    var encryptionType: UInt = 0u

    override var storedSize: UInt = 0u
    override var fileOffset: UInt = 0u

    override var fileSize: Long
        get() = if (storedSize == 0u) uncompressedSize.toLong() else storedSize.toLong()
        set(value) {
            if (storedSize == 0u) uncompressedSize = value.toUInt() else storedSize = value.toUInt()
        }

    override fun readEntry(reader: DataReader) {
        val buf = reader.readUInt64()
        nameOffset = buf.toUInt() and 0xFFFFu
        storedSize = (buf shr 16).toUInt() and 0xFFFFFFu
        fileOffset = (buf shr 40).toUInt() and 0xFFFFFFu
        uncompressedSize = reader.readUInt32()
        encryptionType = reader.readUInt32()
        isEncrypted = when (encryptionType) {
            0u -> false
            1u -> true
            else -> throw IOException("Error in RPF7 file entry (unknown encryption type $encryptionType)")
        }
    }

    override fun writeEntry(writer: DataWriter) {
        writer.writeUInt16(nameOffset and 0xFFFFu)
        writer.writeBytes(byteArrayOf(
            (storedSize.toByte()),
            ((storedSize shr 8).toByte()),
            ((storedSize shr 16).toByte()),
            ((fileOffset).toByte()),
            ((fileOffset shr 8).toByte()),
            ((fileOffset shr 16).toByte()),
        ))
        writer.writeUInt32(uncompressedSize)
        writer.writeUInt32(if (isEncrypted) 1u else 0u)
    }
}

class RpfResourceFileEntry : RpfFileEntry() {
    var systemFlags: RpfResourcePageFlags = RpfResourcePageFlags(0u)
    var graphicsFlags: RpfResourcePageFlags = RpfResourcePageFlags(0u)

    override var storedSize: UInt = 0u
    override var fileOffset: UInt = 0u

    val systemSize: UInt get() = systemFlags.size
    val graphicsSize: UInt get() = graphicsFlags.size
    val resourceVersion: Int
        get() = ((((systemFlags.value shr 28) and 0xFu) shl 4) or
                ((graphicsFlags.value shr 28) and 0xFu)).toInt()

    override var fileSize: Long
        get() = if (storedSize == 0u) (systemSize + graphicsSize).toLong() else storedSize.toLong()
        set(value) { storedSize = value.toUInt() }

    override fun readEntry(reader: DataReader) {
        nameOffset = reader.readUInt16().toUInt()
        val b1 = reader.readBytes(3)
        storedSize = b1[0].toUInt() + (b1[1].toUInt() shl 8) + (b1[2].toUInt() shl 16)
        val b2 = reader.readBytes(3)
        fileOffset = (b2[0].toUInt() + (b2[1].toUInt() shl 8) + (b2[2].toUInt() shl 16)) and 0x7FFFFFu
        systemFlags = RpfResourcePageFlags(reader.readUInt32())
        graphicsFlags = RpfResourcePageFlags(reader.readUInt32())
        // 0xFFFFFF means "size is in the RSC7 header at the payload offset".
        if (storedSize == 0xFFFFFFu) {
            val rpf = file ?: throw IOException("Resource entry '$name' has no archive")
            val raf = rpf.randomAccess
            val pos = raf.filePointer
            try {
                raf.seek(rpf.startPos + fileOffset.toLong() * 512L)
                val h = ByteArray(16)
                var hoff = 0
                while (hoff < 16) {
                    val n = raf.read(h, hoff, 16 - hoff)
                    if (n < 0) throw IOException("Truncated RSC7 header for '$name'")
                    hoff += n
                }
                storedSize = (h[7].toUInt()) or
                        (h[14].toUInt() shl 8) or
                        (h[5].toUInt() shl 16) or
                        (h[2].toUInt() shl 24)
            } finally {
                raf.seek(pos)
            }
        }
    }

    override fun writeEntry(writer: DataWriter) {
        writer.writeUInt16((nameOffset and 0xFFFFu))
        val fs = if (storedSize > 0xFFFFFFu) 0xFFFFFFu else storedSize
        writer.writeBytes(byteArrayOf(fs.toByte(), (fs shr 8).toByte(), (fs shr 16).toByte()))
        writer.writeBytes(byteArrayOf(
            fileOffset.toByte(), (fileOffset shr 8).toByte(), ((fileOffset shr 16) or 0x80u).toByte()))
        writer.writeUInt32(systemFlags.value)
        writer.writeUInt32(graphicsFlags.value)
    }
}

/** Port of RpfResourcePageFlags: bit-packed resource page counts/base shift. */
class RpfResourcePageFlags(var value: UInt = 0u) {
    val typeVal: UInt get() = (value shr 28) and 0xFu
    val baseShift: UInt get() = value and 0xFu
    val baseSize: UInt get() = 0x200u shl baseShift.toInt()

    val pageCounts: UIntArray
        get() = uintArrayOf(
            (value shr 4) and 0x1u, (value shr 5) and 0x3u,
            (value shr 7) and 0xFu, (value shr 11) and 0x3Fu,
            (value shr 17) and 0x7Fu, (value shr 24) and 0x1u,
            (value shr 25) and 0x1u, (value shr 26) and 0x1u,
            (value shr 27) and 0x1u)

    val count: UInt get() = pageCounts.fold(0u) { a, b -> a + b }

    val size: UInt get() = getSizeFromFlags(value)

    constructor(pageCounts: UIntArray, baseShift: UInt) : this(0u) {
        var v = baseShift and 0xFu
        v += (pageCounts[0] and 0x1u) shl 4
        v += (pageCounts[1] and 0x3u) shl 5
        v += (pageCounts[2] and 0xFu) shl 7
        v += (pageCounts[3] and 0x3Fu) shl 11
        v += (pageCounts[4] and 0x7Fu) shl 17
        v += (pageCounts[5] and 0x1u) shl 24
        v += (pageCounts[6] and 0x1u) shl 25
        v += (pageCounts[7] and 0x1u) shl 26
        v += (pageCounts[8] and 0x1u) shl 27
        value = v
    }

    companion object {
        fun getSizeFromFlags(flags: UInt): UInt {
            val s0 = (flags shr 27) and 0x1u
            val s1 = ((flags shr 26) and 0x1u) shl 1
            val s2 = ((flags shr 25) and 0x1u) shl 2
            val s3 = ((flags shr 24) and 0x1u) shl 3
            val s4 = ((flags shr 17) and 0x7Fu) shl 4
            val s5 = ((flags shr 11) and 0x3Fu) shl 5
            val s6 = ((flags shr 7) and 0xFu) shl 6
            val s7 = ((flags shr 5) and 0x3u) shl 7
            val s8 = ((flags shr 4) and 0x1u) shl 8
            val base = 0x200u shl (flags and 0xFu).toInt()
            return base * (s0 + s1 + s2 + s3 + s4 + s5 + s6 + s7 + s8)
        }

        fun getFlagsFromSize(size: Int, version: UInt): UInt {
            val orig = size
            var sz = size
            val remainder = sz and 0x1FF
            var blockSize = 0x200
            if (remainder != 0) sz = (sz - remainder) + blockSize
            var blockCount = (sz ushr 9).toUInt()
            var ss = 0u
            while (blockCount > 1024u) {
                ss++
                blockCount = blockCount shr 1
            }
            if (ss > 0u) {
                sz = orig
                blockSize = blockSize shl ss.toInt()
                val rem = sz and (blockSize - 1)
                if (rem != 0) sz = (sz - rem) + blockSize
            }
            var f = (version and 0xFu) shl 28
            f = f or (((blockCount) and 0x1u) shl 27)
            f = f or (((blockCount shr 1) and 0x1u) shl 26)
            f = f or (((blockCount shr 2) and 0x1u) shl 25)
            f = f or (((blockCount shr 3) and 0x1u) shl 24)
            f = f or (((blockCount shr 4) and 0x7Fu) shl 17)
            f = f or (ss and 0xFu)
            return f
        }
    }
}

/** JenkHash.GenHash(string) - used for entry name hashes. */
internal object JenkHash {
    fun genHash(text: String): UInt {
        var h = 0u
        for (c in text) {
            h += (c.code and 0xFF).toUInt()
            h += h shl 10
            h = h xor (h shr 6)
        }
        h += h shl 3
        h = h xor (h shr 11)
        h += h shl 15
        return h
    }
}
