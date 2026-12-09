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

/*
    Ported from CodeWalker.Core/GameFiles/Utils/GTAKeys.cs (HashSearch,
    GTA5Keys.Generate) - but the key bytes are NEVER embedded here: only the
    SHA1 hashes of those byte ranges are. All actual key material is recovered
    from the user's own GTA V executable at runtime.
*/
package com.oivpia.core.rpf

import com.oivpia.core.fs.GameFs
import com.oivpia.core.rpf.io.DataWriter
import com.oivpia.core.rpf.io.DataReader
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

object GtaKeys {
    /** AES-256 key recovered from the game executable. */
    var pcAesKey: ByteArray? = null

    /** Root label of the game folder the key was derived from. */
    var loadedRoot: String? = null
        private set

    internal var ngKeys: Array<ByteArray>? = null
        private set
    internal var ngDecryptTables: Array<Array<UIntArray>>? = null
        private set
    internal var pcLut: ByteArray? = null
        private set

    private val lock = Any()
    private var gameFs: GameFs? = null
    private var gen9: Boolean = false
    private var log: (String) -> Unit = {}

    /** Set cache directory (call from Android app on init). */
    fun setCacheDir(dir: File) {
        synchronized(lock) {
            cacheDir = dir
        }
    }

    /** Cache file for NG keys (stored in app private storage). */
    private const val CACHE_FILENAME = "gta_keys_cache.bin"
    private const val CACHE_VERSION = 1

    /** Cache directory - set by Android app via setCacheDir() */
    private var cacheDir: File? = null

    /**
     * Locates the game executable and recovers the AES key by SHA1 hash search.
     * NG key material is recovered lazily, the first time an NG-encrypted
     * archive (or an NG name hash) is actually used.
     * 
     * Tries to load from cache first; if cache is missing or game exe changed, scans and caches.
     */
    fun loadFromPath(gameFs: GameFs, gen9: Boolean, log: (String) -> Unit) {
        synchronized(lock) {
            this.gameFs = gameFs
            this.gen9 = gen9
            this.log = log

            // Try loading from cache first
            if (tryLoadCache(gameFs.rootLabel)) {
                log("Loaded encryption keys from cache.")
                return
            }

            try {
                log("Searching for AES key...")
                openGameExe(gameFs, gen9).use { exe ->
                    val aes = HashSpec(GtaKeyHashes.PC_AES_KEY_HASH, 32)
                    searchHashes(exe, listOf(aes))
                    pcAesKey = aes.found
                        ?: throw IOException("AES key not found in the game executable")
                loadedRoot = gameFs.rootLabel
                }
                log("Complete.")
                saveCache(gameFs.rootLabel)
            } catch (e: IOException) {
                log("Unable to derive GTA keys: ${e.message}")
                throw e
            }
        }
    }

    /** Called by the crypto layer when NG material is needed. */
    internal fun ensureNgLoaded() {
        if (ngKeys != null && ngDecryptTables != null && pcLut != null) return
        synchronized(lock) {
            if (ngKeys != null && ngDecryptTables != null && pcLut != null) return
            val fs = gameFs ?: throw IllegalStateException(
                "NG keys are not loaded. Call GtaKeys.loadFromPath(gameFs, gen9, log) first.")
            log("Searching for NG keys and decryption tables...")
            openGameExe(fs, gen9).use { exe ->
                val lut = HashSpec(GtaKeyHashes.PC_LUT_HASH, 256)
                val keys = GtaKeyHashes.PC_NG_KEY_HASHES.map { HashSpec(it, 272) }
                val tabs = GtaKeyHashes.PC_NG_DECRYPT_TABLE_HASHES.map { HashSpec(it, 1024) }
                searchHashes(exe, listOf(lut) + keys + tabs)

                pcLut = lut.found ?: throw IOException("NG hash LUT not found in the game executable")
                ngKeys = keys.map { it.found ?: throw IOException("An NG key was not found in the game executable") }
                    .toTypedArray()
                val rawTables = tabs.map {
                    it.found ?: throw IOException("An NG decryption table was not found in the game executable")
                }
                if (rawTables.size != 17 * 16) throw IOException("Unexpected NG decryption table count")

                // CodeWalker: PC_NG_DECRYPT_TABLES[i][j] = tabs[j + 16 * i]
                ngDecryptTables = Array(17) { i ->
                    Array(16) { j -> asUIntArray(rawTables[j + 16 * i]) }
                }
            }
            log("NG keys loaded.")
            saveCache(loadedRoot ?: gameFs.rootLabel)
        }
    }

    /** Load cached keys if available and valid for this game folder. */
    private fun tryLoadCache(rootLabel: String): Boolean {
        val cacheFile = getCacheFile()
        if (!cacheFile.exists()) return false

        return try {
            DataReader(cacheFile.readBytes()).use { reader ->
                val version = reader.readInt()
                if (version != CACHE_VERSION) return@use false

                val cachedRoot = reader.readString()
                if (cachedRoot != rootLabel) return@use false

                val cachedGen9 = reader.readBoolean()
                if (cachedGen9 != gen9) return@use false

                // AES key
                pcAesKey = reader.readByteArray()
                loadedRoot = rootLabel

                // PC LUT
                pcLut = reader.readByteArray()

                // NG keys
                val ngKeyCount = reader.readInt()
                ngKeys = Array(ngKeyCount) { reader.readByteArray() }

                // NG decrypt tables
                val tableCount = reader.readInt()
                ngDecryptTables = Array(tableCount) { i ->
                    val rowCount = reader.readInt()
                    Array(rowCount) { j ->
                        val colCount = reader.readInt()
                        UIntArray(colCount) { k -> reader.readUInt() }
                    }
                }

                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /** Save found keys to cache file. */
    private fun saveCache(rootLabel: String) {
        if (pcAesKey == null) return
        try {
            val cacheFile = getCacheFile()
            cacheFile.parentFile?.mkdirs()
            DataWriter().use { writer ->
                writer.writeInt(CACHE_VERSION)
                writer.writeString(rootLabel)
                writer.writeBoolean(gen9)
                writer.writeByteArray(pcAesKey!!)
                writer.writeByteArray(pcLut!!)
                writer.writeInt(ngKeys?.size ?: 0)
                ngKeys?.forEach { writer.writeByteArray(it) }
                writer.writeInt(ngDecryptTables?.size ?: 0)
                ngDecryptTables?.forEach { table ->
                    writer.writeInt(table.size)
                    table.forEach { row ->
                        writer.writeInt(row.size)
                        row.forEach { writer.writeUInt(it) }
                    }
                }
                cacheFile.writeBytes(writer.toByteArray())
            }
        } catch (e: Exception) {
            log("Failed to save key cache: ${e.message}")
        }
    }

    private fun getCacheFile(): File {
        val dir = cacheDir ?: throw IllegalStateException("Cache directory not set. Call GtaKeys.setCacheDir() first.")
        return File(dir, CACHE_FILENAME)
    }

    /** Called by the crypto layer when NG material is needed. */
    internal fun ensureNgLoaded() {
        if (ngKeys != null && ngDecryptTables != null && pcLut != null) return
        synchronized(lock) {
            if (ngKeys != null && ngDecryptTables != null && pcLut != null) return
            val fs = gameFs ?: throw IllegalStateException(
                "NG keys are not loaded. Call GtaKeys.loadFromPath(gameFs, gen9, log) first.")
            log("Searching for NG keys and decryption tables...")
            openGameExe(fs, gen9).use { exe ->
                val lut = HashSpec(GtaKeyHashes.PC_LUT_HASH, 256)
                val keys = GtaKeyHashes.PC_NG_KEY_HASHES.map { HashSpec(it, 272) }
                val tabs = GtaKeyHashes.PC_NG_DECRYPT_TABLE_HASHES.map { HashSpec(it, 1024) }
                searchHashes(exe, listOf(lut) + keys + tabs)

                pcLut = lut.found ?: throw IOException("NG hash LUT not found in the game executable")
                ngKeys = keys.map { it.found ?: throw IOException("An NG key was not found in the game executable") }
                    .toTypedArray()
                val rawTables = tabs.map {
                    it.found ?: throw IOException("An NG decryption table was not found in the game executable")
                }
                if (rawTables.size != 17 * 16) throw IOException("Unexpected NG decryption table count")

                // CodeWalker: PC_NG_DECRYPT_TABLES[i][j] = tabs[j + 16 * i]
                ngDecryptTables = Array(17) { i ->
                    Array(16) { j -> asUIntArray(rawTables[j + 16 * i]) }
                }
            }
            log("NG keys loaded.")
        }
    }

    private fun asUIntArray(bytes: ByteArray): UIntArray {
        require(bytes.size % 4 == 0) { "Unaligned NG table" }
        return UIntArray(bytes.size / 4) { i ->
            var v = 0u
            for (j in 0..3) v = v or ((bytes[i * 4 + j].toUInt() and 0xFFu) shl (8 * j))
            v
        }
    }

    private fun openGameExe(fs: GameFs, gen9: Boolean): InputStream {
        val candidates = if (gen9) {
            listOf("gta5_enhanced.exe", "GTA5_Enhanced.exe", "eboot.bin", "GTA5.exe", "gta5.exe")
        } else {
            listOf("gta5.exe", "GTA5.exe", "GTA5_Enhanced.exe", "gta5_enhanced.exe")
        }
        for (candidate in candidates) {
            if (fs.exists(candidate)) return fs.openInput(candidate)
        }
        throw FileNotFoundException("Game executable not found (tried: ${candidates.joinToString()})")
    }

    private class HashSpec(val hash: ByteArray, val length: Int) {
        var found: ByteArray? = null
    }

    /**
     * Scans 8-byte-aligned windows of the executable, exactly like
     * CodeWalker's HashSearch, but in a single streaming pass for all hashes.
     */
    private fun searchHashes(exe: InputStream, specs: List<HashSpec>) {
        if (specs.isEmpty()) return
        val digest = MessageDigest.getInstance("SHA-1")
        val block = 1 shl 20
        val maxLen = specs.maxOf { it.length }
        val buf = ByteArray(block + maxLen)
        var filled = 0
        var base = 0L
        var remaining = specs.size

        while (true) {
            while (filled < buf.size) {
                val n = exe.read(buf, filled, buf.size - filled)
                if (n < 0) break
                filled += n
            }
            if (filled == 0) break

            var pos = 0
            while (pos < block && remaining > 0) {
                for (spec in specs) {
                    if (spec.found != null) continue
                    if (pos.toLong() + spec.length > filled) continue
                    digest.reset()
                    digest.update(buf, pos, spec.length)
                    if (digest.digest().contentEquals(spec.hash)) {
                        spec.found = buf.copyOfRange(pos, pos + spec.length)
                        remaining--
                    }
                }
                pos += 8
            }
            if (remaining == 0) break
            if (filled < buf.size) break // EOF
            System.arraycopy(buf, block, buf, 0, filled - block)
            filled -= block
            base += block.toLong()
        }
        // `base` is intentionally advanced identically to CodeWalker's blocks.
    }
}
