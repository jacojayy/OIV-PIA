package com.oivpia.core.engine

import com.oivpia.core.fs.GameFs
import com.oivpia.core.model.GameVersion
import com.oivpia.core.model.OivOperation
import com.oivpia.core.rpf.RpfFile
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class UninstallMode { BACKUP, VANILLA }

enum class BackupKind { RPF_FILE, LOOSE_FILE, RPF_ADDED, RPF_DELETED }

/**
 * One recorded change. `originalRef` points at a byte-for-byte copy stored in the
 * game folder's session directory; `original` is only used for tiny inline data.
 */
data class BackupEntry(
    val kind: BackupKind,
    val archive: String?,
    val path: String,
    val original: ByteArray? = null,
    val editOps: List<OivOperation> = emptyList(),
    val originalRef: String? = null,
)

data class BackupSession(
    val id: String,
    val modName: String,
    val modVersion: String,
    val description: String,
    val installDate: Long,
    val gameVersion: GameVersion,
    val entries: MutableList<BackupEntry> = mutableListOf(),
)

/**
 * Session log + uninstall. Session metadata is JSON under
 * `OIV_CW_Uninstall_Data/<id>/install.json`; original bytes are stored beside it
 * so SAF-backed game folders work without any direct file access.
 */
class BackupManager(private val gameFs: GameFs, private val sessionsDir: File) {
    companion object {
        const val BACKUP_ROOT = "OIV_CW_Uninstall_Data"
    }

    init {
        runCatching { if (!sessionsDir.isDirectory) sessionsDir.mkdirs() }
    }

    fun createSession(name: String, version: String, description: String, isGen9: Boolean): BackupSession {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
        val id = "${stamp}_${UUID.randomUUID().toString().replace("-", "").take(8)}"
        gameFs.mkdirs("$BACKUP_ROOT/$id")
        return BackupSession(
            id = id,
            modName = name,
            modVersion = version,
            description = description,
            installDate = System.currentTimeMillis(),
            gameVersion = if (isGen9) GameVersion.ENHANCED else GameVersion.LEGACY,
        )
    }

    /** Records a change; bytes, when present, are stored outside the JSON to avoid base64 bloat. */
    fun record(
        session: BackupSession,
        kind: BackupKind,
        archive: String?,
        path: String,
        bytes: ByteArray?,
        editOps: List<OivOperation> = emptyList(),
    ): BackupEntry {
        val ref = if (bytes == null) null else {
            val name = "orig_${session.entries.size}.bin"
            val rel = "$BACKUP_ROOT/${session.id}/$name"
            gameFs.openOutput(rel).use { it.write(bytes) }
            rel
        }
        val entry = BackupEntry(kind, archive, path.replace('\\', '/'), null, editOps, ref)
        session.entries.add(entry)
        return entry
    }

    /** Streams an existing game file into the session without buffering it in memory. */
    fun recordFromGameFs(
        session: BackupSession,
        kind: BackupKind,
        archive: String?,
        path: String,
        sourceRelative: String,
        editOps: List<OivOperation> = emptyList(),
    ): BackupEntry {
        val ref = "$BACKUP_ROOT/${session.id}/orig_${session.entries.size}.bin"
        val buffer = ByteArray(64 * 1024)
        gameFs.openInput(sourceRelative).use { input ->
            gameFs.openOutput(ref).use { output ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                }
            }
        }
        val entry = BackupEntry(kind, archive, path.replace('\\', '/'), null, editOps, ref)
        session.entries.add(entry)
        return entry
    }

    fun save(session: BackupSession) {
        val json = serialize(session)
        val local = File(sessionsDir, session.id)
        runCatching {
            if (!local.isDirectory) local.mkdirs()
            File(local, "install.json").writeText(json, StandardCharsets.UTF_8)
        }
        gameFs.mkdirs("$BACKUP_ROOT/${session.id}")
        gameFs.openOutput("$BACKUP_ROOT/${session.id}/install.json").use {
            it.write(json.toByteArray(StandardCharsets.UTF_8))
        }
        fileLog("Saved session ${session.id} (${session.entries.size} entries)")
    }

    fun list(): List<BackupSession> {
        if (!gameFs.exists(BACKUP_ROOT)) return emptyList()
        return gameFs.list(BACKUP_ROOT).mapNotNull { id ->
            val rel = "$BACKUP_ROOT/$id/install.json"
            if (!gameFs.exists(rel)) return@mapNotNull null
            runCatching {
                val text = gameFs.openInput(rel).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                parseSession(Json.asObject(Json.parse(text)))
            }.onFailure { fileLog("Could not load session $id: ${it.message}") }.getOrNull()
        }.sortedByDescending { it.installDate }
    }

    fun uninstall(sessionId: String, mode: UninstallMode, progress: (String) -> Unit) {
        val session = list().firstOrNull { it.id == sessionId }
            ?: throw IOException("Backup session not found: $sessionId")
        var hadErrors = false
        for (entry in session.entries.asReversed()) {
            progress("Reverting: ${entry.path}")
            try {
                when (entry.kind) {
                    BackupKind.LOOSE_FILE -> restoreLoose(entry, mode, progress)
                    BackupKind.RPF_ADDED -> removeFromRpf(entry, progress)
                    BackupKind.RPF_FILE, BackupKind.RPF_DELETED -> restoreRpf(entry, mode, progress)
                }
            } catch (t: Throwable) {
                hadErrors = true
                progress("ERROR: Failed to revert ${entry.path}: ${t.message ?: t::class.simpleName}")
                fileLog("Uninstall error for ${entry.path}: ${t.stackTraceToString()}")
            }
        }

        if (hadErrors) {
            progress("WARNING: Uninstall completed with errors.")
            progress("Backup files were NOT deleted to allow manual recovery: ${session.id}")
        } else {
            progress("Cleaning up backup files...")
            deleteGameDir("$BACKUP_ROOT/${session.id}")
            runCatching { File(sessionsDir, session.id).let { if (it.exists()) it.deleteRecursively() } }
            progress("Uninstall complete.")
        }
    }

    private fun restoreLoose(entry: BackupEntry, mode: UninstallMode, progress: (String) -> Unit) {
        val target = entry.path.replace('\\', '/')
        if (mode == UninstallMode.VANILLA) {
            val vanilla = if (target.startsWith("mods/", ignoreCase = true)) target.substring(5) else target
            if (gameFs.exists(vanilla) && vanilla != target) {
                val tmp = File.createTempFile("oiv-restore-", ".bin", sessionsDir)
                try {
                    gameFs.copyToCache(vanilla, tmp)
                    gameFs.writeFromCache(target, tmp)
                    progress("Restored vanilla: $target")
                } finally {
                    runCatching { if (tmp.exists()) tmp.delete() }
                }
            } else if (gameFs.exists(target) && !gameFs.exists(vanilla)) {
                gameFs.delete(target)
                progress("Removed: $target")
            }
            return
        }
        val bytes = readOriginal(entry)
        if (bytes != null) {
            gameFs.openOutput(target).use { it.write(bytes) }
            progress("Restored: $target")
        } else if (gameFs.exists(target)) {
            gameFs.delete(target)
            progress("Removed added file: $target")
        }
    }

    private fun removeFromRpf(entry: BackupEntry, progress: (String) -> Unit) {
        val handle = ArchiveSupport.openArchive(gameFs, entry.archive ?: "", sessionsDir, vanilla = false)
        if (handle == null) {
            progress("WARNING: Archive not found for ${entry.path}; left as installed.")
            return
        }
        try {
            if (ArchiveSupport.delete(handle.rpf, entry.path)) {
                handle.persist(gameFs)
                progress("Removed from archive: ${entry.path}")
            } else {
                progress("Already absent: ${entry.path}")
            }
        } finally {
            ArchiveSupport.disposeDeep(handle)
        }
    }

    private fun restoreRpf(entry: BackupEntry, mode: UninstallMode, progress: (String) -> Unit) {
        val archive = entry.archive ?: run {
            progress("WARNING: No archive recorded for ${entry.path}")
            return
        }
        val handle = ArchiveSupport.openArchive(gameFs, archive, sessionsDir, vanilla = false)
        if (handle == null) {
            progress("WARNING: Archive not found: $archive; ${entry.path} left as installed.")
            return
        }
        try {
            var bytes = if (mode == UninstallMode.VANILLA) readVanillaBytes(entry) else null
            if (bytes == null) bytes = readOriginal(entry)
            val (dirPath, name) = ArchiveSupport.parentAndName(entry.path)
            if (bytes == null) {
                ArchiveSupport.delete(handle.rpf, entry.path)
                progress("Removed: ${entry.path}")
            } else {
                val dir = ArchiveSupport.ensureDirectory(handle.rpf, dirPath) ?: handle.rpf.root
                RpfFile.createFile(dir, name, bytes, overwrite = true)
                progress("Restored in archive: ${entry.path}")
            }
            handle.persist(gameFs)
        } finally {
            ArchiveSupport.disposeDeep(handle)
        }
    }

    /** Reads the file from the pristine game archive, stripping a leading mods/ segment. */
    private fun readVanillaBytes(entry: BackupEntry): ByteArray? {
        val archive = entry.archive ?: return null
        val handle = ArchiveSupport.openArchive(gameFs, archive, sessionsDir, vanilla = true) ?: return null
        return try {
            val found = ArchiveSupport.findFile(handle.rpf, entry.path)
            found?.let { runCatching { handle.rpf.extractFile(it) }.getOrNull() }
        } finally {
            ArchiveSupport.disposeDeep(handle)
        }
    }

    private fun readOriginal(entry: BackupEntry): ByteArray? {
        if (entry.original != null) return entry.original
        val ref = entry.originalRef ?: return null
        if (!gameFs.exists(ref)) return null
        return gameFs.openInput(ref).use { it.readBytes() }
    }

    private fun deleteGameDir(relative: String) {
        if (!gameFs.exists(relative)) return
        for (child in gameFs.list(relative)) {
            val childRel = "$relative/$child"
            if (gameFs.isDirectory(childRel)) deleteGameDir(childRel)
            else runCatching { gameFs.delete(childRel) }
        }
        runCatching { gameFs.delete(relative) }
    }

    private fun serialize(session: BackupSession): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"id\": ").append(Json.escape(session.id)).append(",\n")
        sb.append("  \"modName\": ").append(Json.escape(session.modName)).append(",\n")
        sb.append("  \"modVersion\": ").append(Json.escape(session.modVersion)).append(",\n")
        sb.append("  \"description\": ").append(Json.escape(session.description)).append(",\n")
        sb.append("  \"installDate\": ").append(session.installDate).append(",\n")
        sb.append("  \"gameVersion\": ").append(Json.escape(session.gameVersion.name)).append(",\n")
        sb.append("  \"entries\": [\n")
        session.entries.forEachIndexed { i, e ->
            sb.append("    {\"kind\": ").append(Json.escape(e.kind.name))
            sb.append(", \"archive\": ").append(if (e.archive == null) "null" else Json.escape(e.archive))
            sb.append(", \"path\": ").append(Json.escape(e.path))
            sb.append(", \"originalRef\": ").append(if (e.originalRef == null) "null" else Json.escape(e.originalRef))
            sb.append(", \"original\": ")
            sb.append(
                if (e.original == null) "null"
                else Json.escape(Base64.getEncoder().encodeToString(e.original))
            )
            sb.append(", \"editOps\": [")
            sb.append(e.editOps.joinToString(", ") { Json.escape(it::class.simpleName ?: "Operation") })
            sb.append("]}")
            if (i != session.entries.lastIndex) sb.append(',')
            sb.append('\n')
        }
        sb.append("  ]\n}\n")
        return sb.toString()
    }

    private fun parseSession(obj: Map<String, Any?>): BackupSession {
        val entries = Json.asArray(obj["entries"]).mapNotNull { raw ->
            val e = Json.asObject(raw)
            val originalText = Json.asString(e["original"])
            val original = if (originalText.isEmpty()) null else runCatching {
                Base64.getDecoder().decode(originalText)
            }.getOrNull()
            BackupEntry(
                kind = runCatching { BackupKind.valueOf(Json.asString(e["kind"])) }
                    .getOrDefault(BackupKind.LOOSE_FILE),
                archive = (e["archive"] as? String)?.takeIf { it.isNotEmpty() },
                path = Json.asString(e["path"]),
                original = original,
                editOps = emptyList(),
                originalRef = (e["originalRef"] as? String)?.takeIf { it.isNotEmpty() },
            )
        }.toMutableList()
        return BackupSession(
            id = Json.asString(obj["id"]),
            modName = Json.asString(obj["modName"]),
            modVersion = Json.asString(obj["modVersion"]),
            description = Json.asString(obj["description"]),
            installDate = Json.asLong(obj["installDate"]),
            gameVersion = runCatching { GameVersion.valueOf(Json.asString(obj["gameVersion"])) }
                .getOrDefault(GameVersion.ANY),
            entries = entries,
        )
    }

    private fun fileLog(message: String) {
        runCatching {
            gameFs.mkdirs("OIV_CW_Logs")
            val rel = "OIV_CW_Logs/uninstall.log"
            val stamp = SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())
            val existing = if (gameFs.exists(rel)) gameFs.openInput(rel).use { it.readBytes() } else ByteArray(0)
            gameFs.openOutput(rel).use {
                it.write(existing)
                it.write("[$stamp] $message\n".toByteArray(StandardCharsets.UTF_8))
            }
        }
    }
}
