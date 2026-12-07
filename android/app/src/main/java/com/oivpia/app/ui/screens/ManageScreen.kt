package com.oivpia.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oivpia.app.ui.common.AnimatedEntry
import com.oivpia.app.ui.common.formatDate
import com.oivpia.app.ui.common.intensityLabel
import com.oivpia.app.ui.theme.Amber
import com.oivpia.app.ui.theme.GhostButton
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.GlassIconButton
import com.oivpia.app.ui.theme.GlassTopBar
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.Rose
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppUiState
import com.oivpia.core.engine.BackupSession
import com.oivpia.core.engine.UninstallMode

@Composable
fun ManageScreen(
    state: AppUiState,
    onRefresh: () -> Unit,
    onUninstall: (BackupSession, UninstallMode) -> Unit,
    onDismissUninstall: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pending by remember { mutableStateOf<BackupSession?>(null) }
    var confirmVanilla by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        GlassTopBar(
            "Manage mods",
            onHome,
            subtitle = "Backup sessions in this game folder",
            actions = {
                GlassIconButton(
                    onClick = onRefresh,
                    contentDescription = "Refresh",
                    icon = { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)) },
                )
            },
        )
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 110.dp),
        ) {
            item {
                GlassCard(accent = Mint) {
                    Text("Installed sessions", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Restore a backup to undo a mod, or reset the touched files to vanilla.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!state.gameFolder.isSet) {
                item {
                    GlassCard(accent = Amber) {
                        StatusChip("No game folder", Amber)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Set a game folder in Settings to load installed sessions.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            } else if (state.backups.isEmpty()) {
                item {
                    GlassCard {
                        Text("No backup sessions yet", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Install a package with backup enabled and it will appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                itemsIndexed(state.backups, key = { _, s -> s.id }) { index, session ->
                    AnimatedEntry(index) {
                        SessionCard(session) { pending = session }
                    }
                }
            }
        }
    }

    if (pending != null && !confirmVanilla) {
        val session = pending!!
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Uninstall ${session.modName}") },
            text = {
                Column {
                    Text("Choose how the touched game files should be restored.")
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Backup restores the exact files captured at install time. Vanilla removes the mod files and restores originals where available.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUninstall(session, UninstallMode.BACKUP)
                    pending = null
                }) { Text("Restore backup") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmVanilla = true }) { Text("Vanilla\u2026") }
                    TextButton(onClick = { pending = null }) { Text("Cancel") }
                }
            },
        )
    }

    if (confirmVanilla && pending != null) {
        val session = pending!!
        AlertDialog(
            onDismissRequest = { confirmVanilla = false },
            title = { Text("Reset to vanilla?") },
            text = {
                Text(
                    "This removes '${session.modName}' and restores untouched game files. " +
                        "Any files added by other mods in the same archives may be affected. " +
                        "Close the game before continuing."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onUninstall(session, UninstallMode.VANILLA)
                    pending = null
                    confirmVanilla = false
                }) { Text("Reset to vanilla", color = Rose) }
            },
            dismissButton = { TextButton(onClick = { confirmVanilla = false }) { Text("Cancel") } },
        )
    }

    state.uninstall?.let { progress ->
        AlertDialog(
            onDismissRequest = { if (progress.done) onDismissUninstall() },
            title = { Text(if (progress.done) "Uninstall finished" else "Uninstalling ${progress.modName}") },
            text = {
                Column {
                    if (!progress.done) {
                        Text("Restoring files\u2026", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                    }
                    progress.log.takeLast(12).forEach { line ->
                        Text("\u2022 $line", style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(3.dp))
                    }
                }
            },
            confirmButton = {
                if (progress.done) TextButton(onClick = onDismissUninstall) { Text("Done") }
            },
        )
    }
}

@Composable
private fun SessionCard(session: BackupSession, onUninstall: () -> Unit) {
    GlassCard(accent = if (session.gameVersion == com.oivpia.core.model.GameVersion.ENHANCED) Mint else com.oivpia.app.ui.theme.Accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                    .background(Mint.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Inventory2, null, tint = Mint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    listOfNotNull(
                        if (session.modName.isBlank()) "Untitled mod" else session.modName,
                        session.modVersion.takeIf { it.isNotBlank() },
                    )
                        .joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOf(formatDate(session.installDate), "${session.entries.size} files")
                        .joinToString("  ·  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            StatusChip(intensityLabel(session.gameVersion), com.oivpia.app.ui.theme.AccentBright)
        }
        if (session.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                session.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        GhostButton(
            "Uninstall", onUninstall, danger = true,
            icon = { Icon(Icons.Filled.DeleteOutline, null, Modifier.size(16.dp)) },
        )
    }
}
