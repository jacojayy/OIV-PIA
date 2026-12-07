package com.oivpia.core.fs

import com.oivpia.core.model.GameVersion
import com.oivpia.core.model.OivMetadata
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Game filesystem abstraction. Every path is relative to the game folder and
 * accepts both `\` and `/` separators, because OIV packages use Windows paths.
 */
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

    /** Reads a whole (small) file. Provided as a convenience for JSON metadata. */
    fun readText(relative: String): String = openInput(relative).bufferedReader().use { it.readText() }

    /** Copies a file within the game filesystem without buffering it in memory. */
    fun copyWithin(sourceRelative: String, destRelative: String) {
        val tmp = File.createTempFile("oiv-copy-", ".bin")
        try {
            copyToCache(sourceRelative, tmp)
            writeFromCache(destRelative, tmp)
        } finally {
            tmp.delete()
        }
    }
}

/** Normalises OIV paths into relative components, rejecting traversal/absolute paths. */
object FsPath {
    fun parts(relative: String): List<String> {
        val cleaned = relative.replace('\\', '/').trim()
        if (cleaned.isEmpty()) return emptyList()
        if (cleaned.startsWith("/") || (cleaned.length >= 2 && cleaned[1] == ':')) {
            throw IOException("Absolute game path is not allowed: $relative")
        }
        val result = ArrayDeque<String>()
        for (p in cleaned.split('/')) {
            when (p) {
                "", "." -> Unit
                ".." -> if (result.isNotEmpty()) result.removeLast()
                else -> result.add(p)
            }
        }
        return result.toList()
    }

    fun join(relative: String): String = parts(relative).joinToString(File.separator)
}

/** Direct `java.io.File` backed implementation, also used for local testing. */
class DirectGameFs(private val root: File) : GameFs {
    override val rootLabel: String get() = root.absolutePath

    private fun file(relative: String): File {
        val parts = FsPath.parts(relative)
        var f = root
        for (p in parts) f = File(f, p)
        val canonicalRoot = root.canonicalPath
        val canonical = f.canonicalPath
        if (canonical != canonicalRoot && !canonical.startsWith(canonicalRoot + File.separator)) {
            throw IOException("Path escapes game folder: $relative")
        }
        return f
    }

    override fun exists(relative: String) = file(relative).exists()
    override fun isDirectory(relative: String) = file(relative).isDirectory

    override fun list(relative: String): List<String> =
        file(relative).list()?.toList() ?: emptyList()

    override fun mkdirs(relative: String) {
        val f = file(relative)
        if (!f.isDirectory && !f.mkdirs() && !f.isDirectory) {
            throw IOException("Could not create directory: ${f.path}")
        }
    }

    override fun openInput(relative: String): InputStream {
        val f = file(relative)
        if (!f.isFile) throw IOException("Game file not found: $relative")
        return f.inputStream().buffered()
    }

    override fun openOutput(relative: String, append: Boolean): OutputStream {
        val f = file(relative)
        f.parentFile?.mkdirs()
        return FileOutputStreamCompat(f, append)
    }

    override fun delete(relative: String) {
        val f = file(relative)
        if (f.exists() && !f.delete() && !(!f.exists())) {
            throw IOException("Could not delete: $relative")
        }
        pruneEmptyParents(f.parentFile)
    }

    override fun copyToCache(relative: String, target: File) {
        val source = file(relative)
        if (!source.isFile) throw IOException("Game file not found: $relative")
        target.parentFile?.mkdirs()
        java.nio.file.Files.copy(source.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    override fun writeFromCache(relative: String, source: File) {
        if (!source.isFile) throw IOException("Cache file not found: ${source.path}")
        val dest = file(relative)
        dest.parentFile?.mkdirs()
        java.nio.file.Files.copy(source.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    override fun size(relative: String): Long {
        val f = file(relative)
        return if (f.isFile) f.length() else -1L
    }

    private fun pruneEmptyParents(dir: File?) {
        var d = dir
        val stop = root.canonicalFile
        while (d != null && d.canonicalFile != stop && d.list()?.isEmpty() == true) {
            if (!d.delete()) break
            d = d.parentFile
        }
    }

    private class FileOutputStreamCompat(f: File, append: Boolean) : OutputStream by java.io.FileOutputStream(f, append)
}

object GameDetector {
    /** Gen9 detection mirrors OivInstaller.cs: eboot.bin or GTA5_Enhanced.exe. */
    fun isGen9(gameFs: GameFs): Boolean =
        gameFs.exists("eboot.bin") || gameFs.exists("GTA5_Enhanced.exe")

    fun detect(gameFs: GameFs): GameVersion = when {
        isGen9(gameFs) -> GameVersion.ENHANCED
        gameFs.exists("GTA5.exe") -> GameVersion.LEGACY
        else -> GameVersion.ANY
    }

    data class Validation(val compatible: Boolean, val warnings: List<String>)

    /**
     * Keeps the CLI's wrong-game-version behaviour: warn loudly but continue.
     * The app has no folder picker here, so a mismatch is a warning, not an abort.
     */
    fun validate(gameFs: GameFs, metadata: OivMetadata): Validation {
        val gen9 = isGen9(gameFs)
        val warnings = mutableListOf<String>()
        var compatible = true
        if (metadata.gameVersion == GameVersion.ENHANCED && !gen9) {
            compatible = false
            warnings.add("WARNING: This package targets Enhanced (Gen9), but the selected game folder appears to be the wrong version.")
        } else if (metadata.gameVersion == GameVersion.LEGACY && gen9) {
            compatible = false
            warnings.add("WARNING: This package targets Legacy (Old Gen), but the selected game folder appears to be the wrong version.")
        } else if (metadata.gameVersion == GameVersion.ANY) {
            warnings.add("NOTICE: This package does not specify a target Game Version. Mod authors can add <gameversion> to assembly.xml.")
        }
        if (!gameFs.exists("GTA5.exe") && !gameFs.exists("GTA5_Enhanced.exe") && !gameFs.exists("eboot.bin")) {
            warnings.add("WARNING: No GTA5.exe, GTA5_Enhanced.exe or eboot.bin found in the selected folder.")
        }
        return Validation(compatible, warnings)
    }

    /** Mirrors CliHandler.CheckModdingEnvironment's informational warnings. */
    fun checkEnvironment(gameFs: GameFs): List<String> {
        val gen9 = isGen9(gameFs)
        val asiLoader = if (gen9) "xinput1_4.dll" else "dinput8.dll"
        val versionAsi = if (gen9) "OpenRPF.asi" else "OpenIV.asi"
        val hasLoader = gameFs.exists(asiLoader)
        val hasMods = gameFs.exists(versionAsi) || gameFs.exists("RageOpenV.asi")
        val lines = mutableListOf(
            "Modding Environment:",
            "  Detected Version: ${if (gen9) "Enhanced (Gen9)" else "Legacy"}",
            "  ASI Loader ($asiLoader): ${if (hasLoader) "Present" else "MISSING"}",
            "  Mods Loader ($versionAsi or RageOpenV.asi): ${if (hasMods) "Present" else "MISSING"}"
        )
        if (!hasLoader || !hasMods) {
            lines.add("WARNING: Essential modding files are missing! Mods will NOT load in-game without $asiLoader and either $versionAsi or RageOpenV.asi.")
        }
        return lines
    }
}
