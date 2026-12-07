@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.oivpia.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oivpia.app.ui.common.AnimatedEntry
import com.oivpia.app.ui.common.formatDate
import com.oivpia.app.ui.common.intensityLabel
import com.oivpia.app.ui.theme.Accent
import com.oivpia.app.ui.theme.AccentBright
import com.oivpia.app.ui.theme.GhostButton
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.GlassIconButton
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppUiState
import com.oivpia.app.viewmodel.GameFolderMode
import com.oivpia.app.viewmodel.RecentPackage
import com.oivpia.core.model.GameVersion

@Composable
fun HomeScreen(
    state: AppUiState,
    onImport: () -> Unit,
    onPickTree: () -> Unit,
    onEnterPath: () -> Unit,
    onOpenRecent: (RecentPackage) -> Unit,
    onRemoveRecent: (RecentPackage) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 104.dp),
    ) {
        item { Hero(onImport) }
        item { GameFolderCard(state, onPickTree, onEnterPath) }
        item { StatsRow(state, onManage) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent packages", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(8.dp))
                StatusChip("${state.recent.size}", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state.recent.isEmpty()) {
            item {
                GlassCard(accent = Mint, padding = 24.dp) {
                    Text("Nothing imported yet", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Pick a .oiv, .oivs or .rpf package to inspect its manifest, operations and compatibility before installing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            itemsIndexed(state.recent, key = { _, r -> r.id }) { index, recent ->
                AnimatedEntry(index) {
                    RecentRow(recent, index, onOpenRecent, onRemoveRecent)
                }
            }
        }
    }
}

@Composable
private fun Hero(onImport: () -> Unit) {
    Column {
        StatusChip(
            text = "LIQUID GLASS • MATERIAL 3",
            color = AccentBright,
            filled = false,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "OIV\u00B7PIA",
            style = MaterialTheme.typography.displayLarge.copy(
                brush = Brush.linearGradient(
                    listOf(Accent, AccentBright, Color(0xFF35C9E8)),
                    start = Offset(0f, 0f), end = Offset(360f, 80f),
                ),
            ),
        )
        Text(
            "OpenIV packages, beautifully installed.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        GlassCard(accent = Accent, padding = 18.dp, onClick = onImport) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(Accent, Color(0xFF9A78FF)))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Import .oiv / .oivs", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Browse your device for a package",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Filled.KeyboardArrowRight, null, tint = Accent)
            }
        }
    }
}

@Composable
private fun GameFolderCard(
    state: AppUiState,
    onPickTree: () -> Unit,
    onEnterPath: () -> Unit,
) {
    val folder = state.gameFolder
    val detected = folder.detected
    val good = folder.isSet && folder.error == null && detected != null && detected != GameVersion.ANY
    GlassCard(accent = if (good) Mint else Accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape)
                    .background((if (good) Mint else Accent).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.FolderOpen, null,
                    tint = if (good) Mint else Accent,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Game folder", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        !folder.isSet -> "Not configured"
                        folder.mode == GameFolderMode.SAF -> "Document provider (SAF)"
                        else -> "Direct path"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (detected != null && detected != GameVersion.ANY) {
                StatusChip(intensityLabel(detected), Mint)
            } else if (folder.isSet) {
                StatusChip("Unknown version", com.oivpia.app.ui.theme.Amber)
            }
        }
        Spacer(Modifier.height(12.dp))
        AnimatedContent(folder.path ?: folder.uri ?: "No folder selected") { target ->
            Text(
                target,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (folder.error != null) {
            Spacer(Modifier.height(6.dp))
            Text(folder.error!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                GhostButton("Browse", onPickTree, icon = { Icon(Icons.Filled.FolderOpen, null, Modifier.size(16.dp)) })
            }
            Box(Modifier.weight(1f)) {
                GhostButton("Type path", onEnterPath, icon = { Icon(Icons.Filled.KeyboardArrowRight, null, Modifier.size(16.dp)) })
            }
        }
    }
}

@Composable
private fun StatsRow(state: AppUiState, onManage: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatCard("Packages", "${state.recent.size}", Accent, Modifier.weight(1f))
        StatCard(
            "Installed", "${state.backups.size}", Mint, Modifier.weight(1f), onClick = onManage
        )
        StatCard(
            "Game",
            when (val v = state.gameFolder.detected) {
                null, GameVersion.ANY -> "—"
                GameVersion.LEGACY -> "Gen8"
                GameVersion.ENHANCED -> "Gen9"
            },
            Color(0xFF4D7CFE),
            Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatCard(label: String, value: String, color: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    GlassCard(modifier = modifier, accent = color, padding = 14.dp, onClick = onClick) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RecentRow(
    recent: RecentPackage,
    index: Int,
    onOpen: (RecentPackage) -> Unit,
    onRemove: (RecentPackage) -> Unit,
) {
    GlassCard(onClick = { onOpen(recent) }, padding = 14.dp, accent = if (index % 2 == 0) Accent else Mint) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Accent.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Extension, null, tint = Accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(recent.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(recent.version.takeIf { it.isNotBlank() }, recent.tag.takeIf { it.isNotBlank() }, formatDate(recent.importedAt))
                        .joinToString("  ·  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlassIconButton(
                onClick = { onRemove(recent) },
                contentDescription = "Remove from recents",
                icon = { Icon(Icons.Filled.Close, null, Modifier.size(16.dp)) },
            )
        }
    }
}
