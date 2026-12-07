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

// Ported from CodeWalker.Core/GameFiles/Utils/GTACrypto.cs.
package com.oivpia.core.rpf

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

internal object GtaCrypto {

    private fun aesKey(): ByteArray {
        val key = GtaKeys.pcAesKey
            ?: throw IllegalStateException("AES key is not loaded. Call GtaKeys.loadFromPath(gameFs, gen9, log) first.")
        require(key.size == 32) { "AES key must be 32 bytes, got ${key.size}" }
        return key
    }

    fun decryptAes(data: ByteArray): ByteArray = aesData(data, aesKey(), Cipher.DECRYPT_MODE)
    fun encryptAes(data: ByteArray): ByteArray = aesData(data, aesKey(), Cipher.ENCRYPT_MODE)

    /** AES-256-ECB, no padding; a trailing partial block is copied verbatim. */
    fun aesData(data: ByteArray, key: ByteArray, mode: Int): ByteArray {
        val out = data.copyOf()
        val length = data.size - data.size % 16
        if (length == 0) return out
        return try {
            val cipher = Cipher.getInstance("AES/ECB/NoPadding")
            cipher.init(mode, SecretKeySpec(key, "AES"))
            val transformed = cipher.doFinal(data, 0, length)
            System.arraycopy(transformed, 0, out, 0, length)
            out
        } catch (e: GeneralSecurityException) {
            throw IllegalStateException("AES ${if (mode == Cipher.DECRYPT_MODE) "de" else "en"}cryption failed", e)
        }
    }

    /** GTA5Hash.CalculateHash - uses the LUT recovered from the game exe. */
    fun ngHash(text: String): UInt {
        GtaKeys.ensureNgLoaded()
        val lut = GtaKeys.pcLut ?: throw IllegalStateException("NG hash LUT is not available")
        var result = 0u
        for (c in text) {
            val idx = c.code and 0xFF
            val temp = 1025u * (lut[idx].toUInt() + result)
            result = (temp shr 6) xor temp
        }
        val nine = 9u * result
        return 32769u * ((nine shr 11) xor nine)
    }

    fun getNgKey(name: String, length: UInt): ByteArray {
        GtaKeys.ensureNgLoaded()
        val keys = GtaKeys.ngKeys
            ?: throw IllegalStateException("NG keys are not available")
        val idx = (ngHash(name) + length + 61u) % 101u
        return keys[idx.toInt()]
    }

    fun decryptNg(data: ByteArray, name: String, length: UInt): ByteArray =
        decryptNg(data, getNgKey(name, length))

    fun decryptNg(data: ByteArray, key: ByteArray): ByteArray {
        GtaKeys.ensureNgLoaded()
        val tables = GtaKeys.ngDecryptTables
            ?: throw IllegalStateException("NG decryption tables are not available")
        val keyU = UIntArray(key.size / 4) { i ->
            var v = 0u
            for (j in 0..3) v = v or ((key[i * 4 + j].toUInt() and 0xFFu) shl (8 * j))
            v
        }
        require(keyU.size >= 68) { "NG key must be 272 bytes" }
        val out = ByteArray(data.size)
        var off = 0
        while (off + 16 <= data.size) {
            val block = data.copyOfRange(off, off + 16)
            System.arraycopy(decryptNgBlock(block, keyU, tables), 0, out, off, 16)
            off += 16
        }
        if (off < data.size) System.arraycopy(data, off, out, off, data.size - off)
        return out
    }

    private fun decryptNgBlock(
        data: ByteArray,
        key: UIntArray,
        tables: Array<Array<UIntArray>>,
    ): ByteArray {
        var buf = data
        buf = roundA(buf, key, tables[0], 0)
        buf = roundA(buf, key, tables[1], 1)
        for (k in 2..15) buf = roundB(buf, key, tables[k], k)
        return roundA(buf, key, tables[16], 16)
    }

    /** Rounds 1, 2 and 17. */
    private fun roundA(
        data: ByteArray,
        key: UIntArray,
        tables: Array<UIntArray>,
        round: Int,
    ): ByteArray {
        val k = round * 4
        val x1 = tables[0][u(data[0])] xor tables[1][u(data[1])] xor
                tables[2][u(data[2])] xor tables[3][u(data[3])] xor key[k]
        val x2 = tables[4][u(data[4])] xor tables[5][u(data[5])] xor
                tables[6][u(data[6])] xor tables[7][u(data[7])] xor key[k + 1]
        val x3 = tables[8][u(data[8])] xor tables[9][u(data[9])] xor
                tables[10][u(data[10])] xor tables[11][u(data[11])] xor key[k + 2]
        val x4 = tables[12][u(data[12])] xor tables[13][u(data[13])] xor
                tables[14][u(data[14])] xor tables[15][u(data[15])] xor key[k + 3]
        val result = ByteArray(16)
        putU32(result, 0, x1)
        putU32(result, 4, x2)
        putU32(result, 8, x3)
        putU32(result, 12, x4)
        return result
    }

    /** Rounds 3..15. */
    private fun roundB(
        data: ByteArray,
        key: UIntArray,
        tables: Array<UIntArray>,
        round: Int,
    ): ByteArray {
        val k = round * 4
        val x1 = tables[0][u(data[0])] xor tables[7][u(data[7])] xor
                tables[10][u(data[10])] xor tables[13][u(data[13])] xor key[k]
        val x2 = tables[1][u(data[1])] xor tables[4][u(data[4])] xor
                tables[11][u(data[11])] xor tables[14][u(data[14])] xor key[k + 1]
        val x3 = tables[2][u(data[2])] xor tables[5][u(data[5])] xor
                tables[8][u(data[8])] xor tables[15][u(data[15])] xor key[k + 2]
        val x4 = tables[3][u(data[3])] xor tables[6][u(data[6])] xor
                tables[9][u(data[9])] xor tables[12][u(data[12])] xor key[k + 3]
        val result = ByteArray(16)
        putU32(result, 0, x1)
        putU32(result, 4, x2)
        putU32(result, 8, x3)
        putU32(result, 12, x4)
        return result
    }

    private fun u(b: Byte): Int = b.toInt() and 0xFF

    private fun putU32(dst: ByteArray, off: Int, v: UInt) {
        dst[off] = v.toByte()
        dst[off + 1] = (v shr 8).toByte()
        dst[off + 2] = (v shr 16).toByte()
        dst[off + 3] = (v shr 24).toByte()
    }
}
