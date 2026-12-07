package com.oivpia.app.viewmodel

import androidx.compose.ui.graphics.ImageBitmap
import com.oivpia.core.OivPackage
import com.oivpia.core.model.GameVersion
import com.oivpia.core.oivs.OivsPackage

/** State-driven navigation - Navigation Compose is deliberately not a dependency. */
sealed interface Screen {
    data object Home : Screen
    data class Detail(val packageId: String) : Screen
    /** Selection screen shown for a `.oivs` super package before it is built. */
    data class OivsSelect(val packageId: String) : Screen
    data object Install : Screen
    data object Manage : Screen
    data object Settings : Screen
}

enum class GameFolderMode { NONE, SAF, DIRECT }

data class GameFolderState(
    val mode: GameFolderMode = GameFolderMode.NONE,
    val uri: String? = null,
    val path: String? = null,
    val label: String = "No game folder set",
    val detected: GameVersion? = null,
    val error: String? = null,
) {
    val isSet: Boolean get() = mode != GameFolderMode.NONE
}

data class RecentPackage(
    val id: String,
    val name: String,
    val version: String,
    val tag: String,
    val importedAt: Long,
    val path: String,
)

data class LoadedPackage(
    val id: String,
    val displayName: String,
    val packageRef: OivPackage,
    val icon: ImageBitmap?,
    val operationTree: List<OperationNode>,
    val operationCount: Int,
)

/**
 * A loaded `.oivs` super package plus the user's current selection.
 * `enabledModules` / `groupChoices` are kept as immutable snapshots so Compose
 * sees state changes; they are copied into an engine `OivsSelection` on build.
 */
data class OivsUiState(
    val id: String,
    val displayName: String,
    val sourcePath: String,
    val packageRef: OivsPackage,
    val enabledModules: Set<String>,
    val groupChoices: Map<String, String>,
    val buildName: String,
    val buildVersion: String,
)

enum class OperationKind { ARCHIVE, ADD, DELETE, TEXT, XML, DEFRAG, OTHER }

data class OperationNode(
    val key: String,
    val label: String,
    val detail: String,
    val kind: OperationKind,
    val children: List<OperationNode> = emptyList(),
)

sealed interface InstallState {
    data object Idle : InstallState
    data class Running(val done: Int, val total: Int, val log: List<String>) : InstallState
    data class Success(val log: List<String>) : InstallState
    data class Failed(val reason: String, val log: List<String>) : InstallState
    data class Cancelled(val log: List<String>) : InstallState
}

data class UninstallState(val modName: String, val log: List<String>, val done: Boolean = false)

data class AppUiState(
    val screen: Screen = Screen.Home,
    val recent: List<RecentPackage> = emptyList(),
    val loaded: LoadedPackage? = null,
    val oivs: OivsUiState? = null,
    val gameFolder: GameFolderState = GameFolderState(),
    val install: InstallState = InstallState.Idle,
    val backups: List<com.oivpia.core.engine.BackupSession> = emptyList(),
    val uninstall: UninstallState? = null,
    val skipBackup: Boolean = false,
    val busy: Boolean = false,
    val keyLoaded: Boolean = false,
    val allFilesAccess: Boolean = false,
    val snackbar: String? = null,
    val showPathDialog: Boolean = false,
)
