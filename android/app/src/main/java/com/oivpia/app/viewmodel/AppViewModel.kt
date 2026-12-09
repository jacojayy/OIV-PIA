package com.oivpia.app.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oivpia.app.fs.SafGameFs
import com.oivpia.core.engine.BackupManager
import com.oivpia.core.engine.OivInstaller
import com.oivpia.core.engine.UninstallMode
import com.oivpia.core.fs.DirectGameFs
import com.oivpia.core.fs.GameDetector
import com.oivpia.core.fs.GameFs
import com.oivpia.core.model.OivAddOperation
import com.oivpia.core.model.OivArchiveOperation
import com.oivpia.core.model.OivDefragmentationOperation
import com.oivpia.core.model.OivDeleteOperation
import com.oivpia.core.model.OivInsertOperation
import com.oivpia.core.model.OivOperation
import com.oivpia.core.model.OivPsoOperation
import com.oivpia.core.model.OivReplaceOperation
import com.oivpia.core.model.OivTextAddOperation
import com.oivpia.core.model.OivTextDeleteOperation
import com.oivpia.core.model.OivTextOperation
import com.oivpia.core.model.OivXmlAddOperation
import com.oivpia.core.model.OivXmlOperation
import com.oivpia.core.model.OivXmlRemoveOperation
import com.oivpia.core.model.OivXmlReplaceOperation
import com.oivpia.core.OivPackage
import com.oivpia.core.oivs.OivsPackage
import com.oivpia.core.oivs.OivsSelection
import com.oivpia.core.rpf.GtaKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application = application
    private val prefs: android.content.SharedPreferences =
        app.getSharedPreferences("oivpia", Context.MODE_PRIVATE)

    private val _ui = MutableStateFlow(AppUiState())
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()

    private var installJob: Job? = null
    private var installCancelled: AtomicBoolean? = null

    init {
        // Set cache directory for GtaKeys to persist NG keys across launches
        GtaKeys.setCacheDir(File(app.cacheDir, "keys"))

        val mode = runCatching {
            GameFolderMode.valueOf(prefs.getString("folder_mode", GameFolderMode.NONE.name)!!)
        }.getOrDefault(GameFolderMode.NONE)
        _ui.update {
            it.copy(
                recent = loadRecents(),
                skipBackup = prefs.getBoolean("skip_backup", false),
                gameFolder = GameFolderState(
                    mode = mode,
                    uri = prefs.getString("folder_uri", null),
                    path = prefs.getString("folder_path", null),
                    label = prefs.getString("folder_label", null)
                        ?: if (mode == GameFolderMode.NONE) "No game folder set" else "Game folder",
                ),
                keyLoaded = GtaKeys.pcAesKey != null,
                allFilesAccess = hasAllFilesAccess(),
            )
        }
    }

    /* ---------------------------------------------------------------------- */
    /* Navigation                                                             */
    /* ---------------------------------------------------------------------- */

    fun navigate(screen: Screen) = _ui.update { it.copy(screen = screen, snackbar = null) }

    fun goBack() = _ui.update { it.copy(screen = Screen.Home) }

    fun consumeSnackbar() = _ui.update { it.copy(snackbar = null) }

    fun setPathDialog(show: Boolean) = _ui.update { it.copy(showPathDialog = show) }

    fun setSkipBackup(value: Boolean) {
        prefs.edit().putBoolean("skip_backup", value).apply()
        _ui.update { it.copy(skipBackup = value) }
    }

    /* ---------------------------------------------------------------------- */
    /* Game folder                                                            */
    /* ---------------------------------------------------------------------- */

    private fun currentFs(): GameFs? {
        val folder = _ui.value.gameFolder
        return when (folder.mode) {
            GameFolderMode.SAF -> {
                val uri = folder.uri?.toUri() ?: throw IOException("No game folder URI saved")
                SafGameFs(app, uri)
            }
            GameFolderMode.DIRECT -> {
                val file = File(folder.path ?: throw IOException("No game folder path saved"))
                if (!file.isDirectory) throw IOException("Game folder not found: ${file.absolutePath}")
                DirectGameFs(file)
            }
            GameFolderMode.NONE -> null
        }
    }

    fun refreshGameStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val folder = _ui.value.gameFolder
            if (!folder.isSet) {
                _ui.update { it.copy(gameFolder = it.gameFolder.copy(detected = null, error = null)) }
                return@launch
            }
            try {
                val fs = currentFs() ?: throw IOException("No game folder selected")
                val detected = GameDetector.detect(fs)
                _ui.update {
                    it.copy(
                        gameFolder = it.gameFolder.copy(
                            label = fs.rootLabel,
                            detected = detected,
                            error = null,
                        )
                    )
                }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(gameFolder = it.gameFolder.copy(error = t.message ?: "Could not read game folder"))
                }
            }
        }
    }

    fun setSafFolder(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Persist access across restarts where the provider allows it.
                runCatching {
                    app.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                val fs = SafGameFs(app, uri)
                val detected = GameDetector.detect(fs)
                persistFolder(GameFolderMode.SAF, uri.toString(), null, fs.rootLabel)
                _ui.update {
                    it.copy(
                        gameFolder = GameFolderState(
                            GameFolderMode.SAF, uri.toString(), null, fs.rootLabel, detected, null
                        ),
                        snackbar = "Game folder connected",
                    )
                }
                refreshBackups()
            } catch (t: Throwable) {
                _ui.update { it.copy(snackbar = "Could not open folder: ${t.message ?: "unknown error"}") }
            }
        }
    }

    fun setDirectFolder(rawPath: String) {
        val path = rawPath.trim().trimEnd(File.separatorChar).removeSuffix("/")
        if (path.isBlank()) {
            _ui.update { it.copy(snackbar = "Enter a folder path first") }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = File(path)
                if (!file.exists()) throw IOException("Folder does not exist: $path")
                if (!file.isDirectory) throw IOException("Not a folder: $path")
                val fs = DirectGameFs(file)
                val detected = GameDetector.detect(fs)
                persistFolder(GameFolderMode.DIRECT, null, path, fs.rootLabel)
                _ui.update {
                    it.copy(
                        gameFolder = GameFolderState(
                            GameFolderMode.DIRECT, null, path, fs.rootLabel, detected, null
                        ),
                        showPathDialog = false,
                        snackbar = "Game folder set",
                    )
                }
                refreshBackups()
            } catch (t: Throwable) {
                _ui.update { it.copy(snackbar = "Could not use path: ${t.message ?: "unknown error"}") }
            }
        }
    }

    fun clearGameFolder() {
        prefs.edit().remove("folder_mode").remove("folder_uri").remove("folder_path")
            .remove("folder_label").apply()
        _ui.update {
            it.copy(
                gameFolder = GameFolderState(),
                backups = emptyList(),
                snackbar = "Game folder cleared",
            )
        }
    }

    private fun persistFolder(mode: GameFolderMode, uri: String?, path: String?, label: String) {
        prefs.edit()
            .putString("folder_mode", mode.name)
            .putString("folder_uri", uri)
            .putString("folder_path", path)
            .putString("folder_label", label)
            .apply()
    }

    /* ---------------------------------------------------------------------- */
    /* Packages                                                               */
    /* ---------------------------------------------------------------------- */

    fun importPackage(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busy = true, snackbar = null) }
            try {
                val name = queryDisplayName(uri) ?: "mod.oiv"
                val rawExtension = name.substringAfterLast('.', "oiv").lowercase()
                val extension = if (rawExtension.isBlank()) "oiv" else rawExtension
                val isOivs = extension == "oivs"
                val id = "${UUID.randomUUID()}.$extension"
                val target = File(File(app.filesDir, "imports"), id)
                target.parentFile?.mkdirs()
                app.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().use { output -> input.copyTo(output, 256 * 1024) }
                } ?: throw IOException("Cannot read the selected file")
                if (isOivs) loadOivsPackage(target, name, id) else loadPackage(target, name, id)
                _ui.update {
                    it.copy(
                        busy = false,
                        screen = if (isOivs) Screen.OivsSelect(id) else Screen.Detail(id),
                        snackbar = if (isOivs) "Super OIV loaded - choose options" else "Package ready",
                    )
                }
            } catch (t: Throwable) {
                _ui.update { it.copy(busy = false, snackbar = "Import failed: ${t.message ?: "unknown error"}") }
            }
        }
    }

    fun openRecent(recent: RecentPackage) {
        viewModelScope.launch(Dispatchers.IO) {
            val file = File(recent.path)
            if (!file.exists()) {
                _ui.update {
                    it.copy(
                        recent = it.recent.filterNot { r -> r.id == recent.id },
                        snackbar = "Cached package is gone - import it again",
                    )
                }
                saveRecents()
                return@launch
            }
            _ui.update { it.copy(busy = true) }
            val isOivs = isOivsPackage(recent.path, recent.id)
            try {
                if (isOivs) loadOivsPackage(file, recent.name, recent.id)
                else loadPackage(file, recent.name, recent.id)
                _ui.update {
                    it.copy(
                        busy = false,
                        screen = if (isOivs) Screen.OivsSelect(recent.id) else Screen.Detail(recent.id),
                    )
                }
            } catch (t: Throwable) {
                _ui.update { it.copy(busy = false, snackbar = "Could not open package: ${t.message}") }
            }
        }
    }

    fun removeRecent(recent: RecentPackage) {
        _ui.update { it.copy(recent = it.recent.filterNot { r -> r.id == recent.id }) }
        saveRecents()
        runCatching { File(recent.path).delete() }
    }

    private fun isOivsPackage(path: String, id: String): Boolean =
        path.substringAfterLast('.', "").equals("oivs", ignoreCase = true) ||
            id.substringAfterLast('.', "").equals("oivs", ignoreCase = true)

    private fun loadPackage(file: File, displayName: String, id: String) {
        // A normal package replaces any pending super-OIV selection.
        runCatching { _ui.value.oivs?.packageRef?.close() }
        _ui.update { it.copy(oivs = null) }
        val workDir = File(app.cacheDir, "oiv-work/$id").apply {
            deleteRecursively()
            mkdirs()
        }
        val pkg = OivPackage.load(file, workDir)
        attachPackage(pkg, id, displayName, file.absolutePath)
    }

    private fun loadOivsPackage(file: File, displayName: String, id: String) {
        // Close the previous super OIV before reusing any cache directory.
        runCatching { _ui.value.oivs?.packageRef?.close() }
        runCatching { _ui.value.loaded?.packageRef?.close() }
        val workDir = File(app.cacheDir, "oivs-work/$id").apply {
            deleteRecursively()
            mkdirs()
        }
        val pkg = OivsPackage.load(file, workDir)
        val (enabled, choices) = initialSelection(pkg)
        _ui.update { state ->
            state.copy(
                loaded = null,
                oivs = OivsUiState(
                    id = id,
                    displayName = displayName,
                    sourcePath = file.absolutePath,
                    packageRef = pkg,
                    enabledModules = enabled,
                    groupChoices = choices,
                    buildName = displayName.substringBeforeLast('.', displayName),
                    buildVersion = "1.0",
                ),
            )
        }
    }

    private fun initialSelection(pkg: OivsPackage): Pair<Set<String>, Map<String, String>> {
        val enabled = pkg.modules.filter { it.required || it.default }.map { it.id }.toSet()
        val choices = pkg.groups.associate { group ->
            val fallback = if (group.allowNone) "none" else group.options.firstOrNull()?.id ?: "none"
            val choice = when (group.default) {
                "none" -> fallback
                else -> if (group.options.any { it.id == group.default }) group.default else fallback
            }
            group.id to choice
        }
        return enabled to choices
    }

    /** Shared final step for ordinary packages and packages built from `.oivs`. */
    private fun attachPackage(pkg: OivPackage, id: String, displayName: String, sourcePath: String) {
        val icon = pkg.icon?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                .getOrNull()
        }
        val loaded = LoadedPackage(
            id = id,
            displayName = displayName,
            packageRef = pkg,
            icon = icon,
            operationTree = buildTree(pkg.operations),
            operationCount = pkg.operations.size,
        )
        val rec = RecentPackage(
            id = id,
            name = if (pkg.metadata.name.isBlank()) displayName else pkg.metadata.name,
            version = pkg.metadata.version,
            tag = pkg.metadata.tag,
            importedAt = System.currentTimeMillis(),
            path = sourcePath,
        )
        val old = _ui.value.loaded?.packageRef
        _ui.update { state ->
            state.copy(
                loaded = loaded,
                recent = listOf(rec) + state.recent.filterNot { it.id == id },
            )
        }
        saveRecents()
        if (old !== pkg) runCatching { old?.close() }
    }

    /* ---------------------------------------------------------------------- */
    /* Super OIV selection                                                     */
    /* ---------------------------------------------------------------------- */

    fun toggleOivsModule(id: String, checked: Boolean) = _ui.update { state ->
        state.oivs?.let { current ->
            val next = if (checked) current.enabledModules + id else current.enabledModules - id
            state.copy(oivs = current.copy(enabledModules = next))
        } ?: state
    }

    fun chooseOivsOption(groupId: String, optionId: String) = _ui.update { state ->
        state.oivs?.let { current ->
            state.copy(oivs = current.copy(groupChoices = current.groupChoices + (groupId to optionId)))
        } ?: state
    }

    fun setOivsName(value: String) = _ui.update { state ->
        state.oivs?.let { current -> state.copy(oivs = current.copy(buildName = value)) } ?: state
    }

    fun setOivsVersion(value: String) = _ui.update { state ->
        state.oivs?.let { current -> state.copy(oivs = current.copy(buildVersion = value)) } ?: state
    }

    fun buildOivsPackage() {
        val current = _ui.value.oivs ?: run {
            _ui.update { it.copy(snackbar = "Load a .oivs package first") }
            return
        }
        val name = current.buildName.trim().ifBlank {
            current.displayName.substringBeforeLast('.', current.displayName)
        }
        val version = current.buildVersion.trim().ifBlank { "1.0" }
        val selection = OivsSelection().apply {
            enabledModules.addAll(current.enabledModules)
            groupChoices.putAll(current.groupChoices)
        }
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(busy = true, snackbar = null) }
            try {
                val workDir = File(app.cacheDir, "oiv-build/${current.id}").apply {
                    deleteRecursively()
                    mkdirs()
                }
                val pkg = current.packageRef.buildPackage(selection, name, version, workDir)
                attachPackage(pkg, current.id, name, current.sourcePath)
                _ui.update {
                    it.copy(
                        busy = false,
                        screen = Screen.Detail(current.id),
                        snackbar = "Package built from your selection",
                    )
                }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(busy = false, snackbar = "Could not build package: ${t.message ?: "unknown error"}")
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) return cursor.getString(index)
        }
        return uri.lastPathSegment
    }

    private fun loadRecents(): List<RecentPackage> {
        val raw = prefs.getString("recent", "") ?: return emptyList()
        return raw.split('\u001E').filter { it.isNotBlank() }.mapNotNull { line ->
            val f = line.split('\u001F')
            if (f.size != 6) return@mapNotNull null
            runCatching {
                RecentPackage(
                    id = Uri.decode(f[0]), name = Uri.decode(f[1]),
                    version = Uri.decode(f[2]), tag = Uri.decode(f[3]),
                    importedAt = Uri.decode(f[4]).toLongOrNull() ?: 0L,
                    path = Uri.decode(f[5]),
                )
            }.getOrNull()
        }
    }

    private fun saveRecents() {
        val encoded = _ui.value.recent.joinToString("\u001E") { r ->
            listOf(r.id, r.name, r.version, r.tag, r.importedAt.toString(), r.path)
                .joinToString("\u001F") { Uri.encode(it) }
        }
        prefs.edit().putString("recent", encoded).apply()
    }

    /* ---------------------------------------------------------------------- */
    /* Operation preview                                                      */
    /* ---------------------------------------------------------------------- */

    private fun buildTree(ops: List<OivOperation>, prefix: String = "op"): List<OperationNode> =
        ops.mapIndexed { index, op ->
            val key = "$prefix/$index"
            when (op) {
                is OivArchiveOperation -> OperationNode(
                    key, "Archive", "${op.archivePath}  ·  ${op.type}" +
                        if (op.createIfNotExist) "  ·  create if missing" else "",
                    OperationKind.ARCHIVE,
                    buildTree(op.children, key),
                )
                is OivAddOperation -> OperationNode(
                    key, "Add file", "${op.source} → ${op.destination}", OperationKind.ADD
                )
                is OivDeleteOperation -> OperationNode(
                    key, "Delete file", op.target, OperationKind.DELETE
                )
                is OivDefragmentationOperation -> OperationNode(
                    key, "Defragment", op.variable, OperationKind.DEFRAG
                )
                is OivPsoOperation -> OperationNode(
                    key, "PSO edit", op.filePath, OperationKind.XML, buildXmlChildren(op, key)
                )
                is OivTextOperation -> OperationNode(
                    key, "Text edit", op.filePath, OperationKind.TEXT, buildTextChildren(op, key)
                )
                is OivXmlOperation -> OperationNode(
                    key, "XML edit", op.filePath, OperationKind.XML, buildXmlChildren(op, key)
                )
                else -> OperationNode(
                    key, op::class.simpleName
                        ?.removePrefix("Oiv")
                        ?.removeSuffix("Operation")
                        ?.replace(Regex("([a-z])([A-Z])"), "$1 $2") ?: "Operation",
                    "", OperationKind.OTHER,
                )
            }
        }

    private fun buildTextChildren(op: OivTextOperation, key: String): List<OperationNode> = buildList {
        op.inserts.forEachIndexed { i, n: OivInsertOperation ->
            add(OperationNode("$key/i$i", "Insert · ${n.where} / ${n.condition}", n.linePattern, OperationKind.TEXT))
        }
        op.replacements.forEachIndexed { i, n: OivReplaceOperation ->
            add(OperationNode("$key/r$i", "Replace · ${n.condition}", n.linePattern, OperationKind.TEXT))
        }
        op.adds.forEachIndexed { i, n: OivTextAddOperation ->
            add(OperationNode("$key/a$i", "Append line", n.content.take(64), OperationKind.TEXT))
        }
        op.deletions.forEachIndexed { i, n: OivTextDeleteOperation ->
            add(OperationNode("$key/d$i", "Delete · ${n.condition}", n.content.take(64), OperationKind.TEXT))
        }
    }

    private fun buildXmlChildren(op: OivXmlOperation, key: String): List<OperationNode> = buildList {
        op.adds.forEachIndexed { i, n: OivXmlAddOperation ->
            add(OperationNode("$key/a$i", "Add · ${n.append}", n.xpath, OperationKind.XML))
        }
        op.replacements.forEachIndexed { i, n: OivXmlReplaceOperation ->
            add(OperationNode("$key/r$i", "Replace", n.xpath, OperationKind.XML))
        }
        op.removals.forEachIndexed { i, n: OivXmlRemoveOperation ->
            add(OperationNode("$key/d$i", "Remove", n.xpath, OperationKind.XML))
        }
    }

    /* ---------------------------------------------------------------------- */
    /* Install                                                                */
    /* ---------------------------------------------------------------------- */

    private class CancelledByUser : CancellationException("Install cancelled")

    fun install() {
        val state = _ui.value
        val pkg = state.loaded?.packageRef ?: run {
            _ui.update { it.copy(snackbar = "Load a package first") }
            return
        }
        val id = state.loaded!!.id
        val fs = try {
            currentFs()
        } catch (t: Throwable) {
            _ui.update { it.copy(snackbar = "Game folder error: ${t.message}") }
            return
        }
        if (fs == null) {
            _ui.update { it.copy(snackbar = "Set a game folder before installing") }
            return
        }
        installJob?.cancel()
        val cancelled = AtomicBoolean(false)
        installCancelled = cancelled
        val tempDir = File(app.cacheDir, "install/$id").apply {
            deleteRecursively()
            mkdirs()
        }
        val skipBackup = state.skipBackup

        installJob = viewModelScope.launch(Dispatchers.IO) {
            val log = ArrayList<String>()
            fun append(message: String) {
                if (message.isBlank()) return
                synchronized(log) { log.add(message) }
                _ui.update { it.copy(install = runningState(log.toList())) }
            }
            val total = try {
                OivInstaller(fs, pkg, tempDir, File(app.filesDir, "backups")) { message -> append(message) }.countOperations()
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(install = InstallState.Failed(t.message ?: "Cannot prepare installer", emptyList()))
                }
                return@launch
            }
            _ui.update {
                it.copy(screen = Screen.Install, install = InstallState.Running(0, total.coerceAtLeast(1), emptyList()))
            }
            try {
                val installer = OivInstaller(fs, pkg, tempDir, File(app.filesDir, "backups")) { message -> append(message) }
                installer.install(
                    progress = { done, message ->
                        if (cancelled.get()) throw CancelledByUser()
                        append(message)
                        _ui.update {
                            it.copy(install = InstallState.Running(done, total.coerceAtLeast(1), log.toList()))
                        }
                    },
                    skipBackup = skipBackup,
                )
                _ui.update {
                    it.copy(
                        install = InstallState.Success(log.toList()),
                        keyLoaded = GtaKeys.pcAesKey != null,
                    )
                }
                refreshBackups()
            } catch (e: CancelledByUser) {
                _ui.update { it.copy(install = InstallState.Cancelled(log.toList())) }
            } catch (e: CancellationException) {
                _ui.update { it.copy(install = InstallState.Cancelled(log.toList())) }
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(
                        install = InstallState.Failed(
                            t.message ?: t::class.simpleName ?: "Unknown error", log.toList()
                        )
                    )
                }
            }
        }
    }

    private fun runningState(log: List<String>): InstallState {
        val current = _ui.value.install
        val done = if (current is InstallState.Running) current.done else 0
        val total = if (current is InstallState.Running) current.total else 1
        return InstallState.Running(done, total, log)
    }

    fun cancelInstall() {
        installCancelled?.set(true)
        installJob?.cancel()
        _ui.update {
            it.copy(
                install = when (val current = it.install) {
                    is InstallState.Running -> InstallState.Cancelled(current.log + "Cancel requested - stopping after the current step…")
                    else -> current
                }
            )
        }
    }

    fun resetInstall() {
        installJob?.cancel()
        _ui.update { it.copy(install = InstallState.Idle) }
    }

    /* ---------------------------------------------------------------------- */
    /* Backups / uninstall                                                    */
    /* ---------------------------------------------------------------------- */

    fun refreshBackups() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fs = currentFs()
                val sessions = if (fs != null) {
                    BackupManager(fs, File(app.filesDir, "backups")).list()
                } else emptyList()
                _ui.update { it.copy(backups = sessions) }
            } catch (t: Throwable) {
                _ui.update { it.copy(snackbar = "Could not load backups: ${t.message}") }
            }
        }
    }

    fun uninstall(sessionId: String, modName: String, mode: UninstallMode) {
        viewModelScope.launch(Dispatchers.IO) {
            val fs = try {
                currentFs()
            } catch (t: Throwable) {
                _ui.update { it.copy(snackbar = "Game folder error: ${t.message}") }
                return@launch
            }
            if (fs == null) {
                _ui.update { it.copy(snackbar = "Set a game folder first") }
                return@launch
            }
            val log = ArrayList<String>()
            _ui.update { it.copy(uninstall = UninstallState(modName, emptyList()), busy = true) }
            try {
                BackupManager(fs, File(app.filesDir, "backups")).uninstall(sessionId, mode) { message ->
                    if (message.isNotBlank()) {
                        synchronized(log) { log.add(message) }
                        _ui.update { it.copy(uninstall = UninstallState(modName, log.toList())) }
                    }
                }
                log.add("Uninstall finished.")
                _ui.update {
                    it.copy(
                        uninstall = UninstallState(modName, log.toList(), done = true),
                        busy = false,
                        snackbar = "Uninstall complete",
                    )
                }
                refreshBackups()
            } catch (t: Throwable) {
                log.add("Failed: ${t.message ?: "unknown error"}")
                _ui.update {
                    it.copy(
                        uninstall = UninstallState(modName, log.toList(), done = true),
                        busy = false,
                    )
                }
            }
        }
    }

    fun dismissUninstall() = _ui.update { it.copy(uninstall = null) }

    /* ---------------------------------------------------------------------- */
    /* Settings helpers                                                       */
    /* ---------------------------------------------------------------------- */

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true

    fun refreshAllFilesAccess() {
        _ui.update { it.copy(allFilesAccess = hasAllFilesAccess(), keyLoaded = GtaKeys.pcAesKey != null) }
    }
}
