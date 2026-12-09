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

// Ported from CodeWalker.Core/GameFiles/Utils/Data.cs (DataReader/DataWriter).
// Vector/Matrix overloads are deliberately omitted: the RPF header only uses
// scalar and byte-array members.
package com.oivpia.core.rpf.io

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

enum class Endianess { LITTLE_ENDIAN, BIG_ENDIAN }

/** In-memory reader with C#-style little-endian scalar primitives. */
class DataReader(
    private val data: ByteArray,
    var endianess: Endianess = Endianess.LITTLE_ENDIAN,
) {
    var position: Int = 0

    val length: Int get() = data.size

    private fun take(count: Int, reverse: Boolean): ByteArray {
        if (count < 0 || position < 0 || position.toLong() + count > data.size) {
            throw IOException("Unexpected end of data at offset $position (needed $count bytes, length ${data.size})")
        }
        val buf = data.copyOfRange(position, position + count)
        position += count
        if (reverse) buf.reverse()
        return buf
    }

    private fun scalar(count: Int): ByteArray = take(count, false)

    private fun assemble(bytes: ByteArray): ULong {
        var v = 0uL
        if (endianess == Endianess.BIG_ENDIAN) {
            for (b in bytes) v = (v shl 8) or (b.toULong() and 0xFFuL)
        } else {
            for (i in bytes.indices.reversed()) v = (v shl 8) or (bytes[i].toULong() and 0xFFuL)
        }
        return v
    }

    fun readByte(): Int = take(1, false)[0].toInt() and 0xFF
    fun readBytes(count: Int): ByteArray = take(count, false)

    fun readInt16(): Short = readUInt16().toShort()

    fun readUInt16(): UInt = assemble(scalar(2)).toUInt()

    fun readInt32(): Int = readUInt32().toInt()
    fun readUInt32(): UInt = assemble(scalar(4)).toUInt()

    fun readInt64(): Long = readUInt64().toLong()
    fun readUInt64(): ULong = assemble(scalar(8))

    fun readString(): String {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = readByte()
            if (b == 0) break
            out.write(b)
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    fun readBoolean(): Boolean = readByte() != 0

    fun readByteArray(): ByteArray {
        val len = readInt32()
        return readBytes(len)
    }

    fun readUInt(): UInt = readUInt32()
}

/** In-memory writer with C#-style little-endian scalar primitives. */
class DataWriter(
    var endianess: Endianess = Endianess.LITTLE_ENDIAN,
) {
    private val out = ByteArrayOutputStream()
    val length: Int get() = out.size()

    private fun writeScalar(bytes: ByteArray) {
        if (endianess == Endianess.BIG_ENDIAN) bytes.reverse()
        out.write(bytes, 0, bytes.size)
    }

    fun writeByte(value: Int) = out.write(value and 0xFF)

    fun writeBytes(value: ByteArray) = out.write(value, 0, value.size)

    fun writeInt16(value: Short) = writeScalar(u16(value.toInt() and 0xFFFF))
    fun writeUInt16(value: UInt) = writeScalar(u16(value.toInt() and 0xFFFF))
    fun writeInt32(value: Int) = writeScalar(u32(value.toLong() and 0xFFFFFFFFL))
    fun writeUInt32(value: UInt) = writeScalar(u32(value.toLong()))
    fun writeInt64(value: Long) = writeScalar(u64(value))
    fun writeUInt64(value: ULong) = writeScalar(u64(value.toLong()))

    fun writeString(value: String) {
        for (c in value) writeByte(c.code and 0xFF)
        writeByte(0)
    }

    fun writeBoolean(value: Boolean) = writeByte(if (value) 1 else 0)

    fun writeByteArray(value: ByteArray) {
        writeInt32(value.size)
        writeBytes(value)
    }

    fun writeUInt(value: UInt) = writeUInt32(value)

    fun toByteArray(): ByteArray = out.toByteArray()

    companion object {
        private fun u16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
        private fun u32(v: Long) = byteArrayOf(
            v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
        private fun u64(v: Long) = byteArrayOf(
            v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte(),
            (v shr 32).toByte(), (v shr 40).toByte(), (v shr 48).toByte(), (v shr 56).toByte())
    }
}
