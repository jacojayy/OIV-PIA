package com.oivpia.app.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oivpia.app.ui.common.InfoRow
import com.oivpia.app.ui.theme.Amber
import com.oivpia.app.ui.theme.GhostButton
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.GlassTopBar
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.Sky
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppUiState
import com.oivpia.app.viewmodel.GameFolderMode

@Composable
fun SettingsScreen(
    state: AppUiState,
    onHome: () -> Unit,
    onPickTree: () -> Unit,
    onEnterPath: () -> Unit,
    onClearFolder: () -> Unit,
    onDetect: () -> Unit,
    onRequestAllFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val folder = state.gameFolder
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        GlassTopBar("Settings", onHome, subtitle = "Configure the game folder and access")
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 110.dp),
        ) {
            item {
                GlassCard(accent = Mint) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.FolderOpen, null, tint = Mint, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Game folder", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusChip(
                            when (folder.mode) {
                                GameFolderMode.SAF -> "SAF"
                                GameFolderMode.DIRECT -> "Direct path"
                                GameFolderMode.NONE -> "Unset"
                            },
                            if (folder.isSet) Mint else Amber,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    InfoRow("Source", folder.label)
                    Spacer(Modifier.height(6.dp))
                    InfoRow(
                        "Location",
                        folder.path ?: folder.uri ?: "Not set",
                        if (folder.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    if (folder.error != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(folder.error!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            GhostButton("SAF tree", onPickTree, icon = { Icon(Icons.Filled.FolderOpen, null, Modifier.size(15.dp)) })
                        }
                        Box(Modifier.weight(1f)) {
                            GhostButton("Type path", onEnterPath)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            GhostButton("Re-detect", onDetect, icon = { Icon(Icons.Filled.Refresh, null, Modifier.size(15.dp)) })
                        }
                        Box(Modifier.weight(1f)) {
                            GhostButton("Clear", onClearFolder, danger = true, enabled = folder.isSet)
                        }
                    }
                }
            }
            item {
                GlassCard(accent = Amber) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Security, null, tint = Amber, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Direct path access", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusChip(
                            if (state.allFilesAccess) "Granted" else "Needed",
                            if (state.allFilesAccess) Mint else Amber,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Typing an absolute path (for Winlator or GameNative) needs All Files Access on Android 11+. " +
                            "SAF tree access works without it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Example: /storage/emulated/0/GTA V. Grant access, then use “Type path” above.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!state.allFilesAccess) {
                        Spacer(Modifier.height(12.dp))
                        GhostButton("Request All Files Access", onRequestAllFiles, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            item {
                GlassCard(accent = Sky) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Key, null, tint = Sky, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Game keys", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusChip(
                            if (state.keyLoaded) "Loaded" else "On demand",
                            if (state.keyLoaded) Mint else Amber,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (state.keyLoaded)
                            "Encryption keys were derived from your game executable and are ready for RPF operations."
                        else
                            "Keys are derived from your own game executable when an install needs them - nothing is bundled with the app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                GlassCard(accent = com.oivpia.app.ui.theme.Accent) {
                    Text("About", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(10.dp))
                    InfoRow("Version", "1.0.0")
                    InfoRow("Engine", "oivcore • OpenIV 2.2 package format")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "OIV-PIA is a modern Android front-end for the CodeWalker OpenIV installer engine. " +
                            "Supports GTA V Legacy and Enhanced packages, RPF archives, XML/PSO edits and backup-based uninstall.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
