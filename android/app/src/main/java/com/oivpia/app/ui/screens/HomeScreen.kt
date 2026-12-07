@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.oivpia.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oivpia.app.ui.common.AnimatedEntry
import com.oivpia.app.ui.common.formatDate
import com.oivpia.app.ui.common.intensityLabel
import com.oivpia.app.ui.theme.Accent
import com.oivpia.app.ui.theme.AccentBright
import com.oivpia.app.ui.theme.AccentGradient
import com.oivpia.app.ui.theme.Amber
import com.oivpia.app.ui.theme.Cyan
import com.oivpia.app.ui.theme.GhostButton
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.GlassIconButton
import com.oivpia.app.ui.theme.GradientCard
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.Rose
import com.oivpia.app.ui.theme.SectionHeader
import com.oivpia.app.ui.theme.Sky
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppUiState
import com.oivpia.app.viewmodel.GameFolderMode
import com.oivpia.app.viewmodel.RecentPackage
import com.oivpia.core.model.GameVersion

private val packageAccents = listOf(Accent, Mint, Sky, Amber, Rose, Cyan)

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
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 124.dp),
    ) {
        item { BrandHeader(state) }
        item { ImportHero(onImport) }
        item { QuickStats(state, onManage) }
        item { GameFolderCard(state, onPickTree, onEnterPath) }
        item {
            SectionHeader(
                title = "Recent packages",
                subtitle = if (state.recent.isEmpty()) "Your imported mods will appear here" else "Tap a package to review it",
                accent = Mint,
                action = { StatusChip("${state.recent.size}", MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
        if (state.recent.isEmpty()) {
            item { EmptyRecents(onImport) }
        } else {
            itemsIndexed(state.recent, key = { _, r -> r.id }) { index, recent ->
                AnimatedEntry(index) {
                    RecentRow(recent, index, onOpenRecent, onRemoveRecent)
                }
            }
        }
        item { TrustFooter() }
    }
}

@Composable
private fun BrandHeader(state: AppUiState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(Brush.linearGradient(AccentGradient))
                .border(
                    1.dp,
                    Color.White.copy(alpha = 0.34f),
                    RoundedCornerShape(15.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Extension, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "OIV\u00B7PIA",
                style = MaterialTheme.typography.headlineMedium.copy(
                    brush = Brush.linearGradient(
                        listOf(Accent, AccentBright, Sky),
                        start = Offset(0f, 0f), end = Offset(220f, 40f),
                    ),
                ),
            )
            Text(
                "OpenIV package installer",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val detected = state.gameFolder.detected
        when {
            detected == GameVersion.ENHANCED -> StatusChip("GEN9", Mint)
            detected == GameVersion.LEGACY -> StatusChip("GEN8", Sky)
            else -> StatusChip("SETUP", Amber)
        }
    }
}

@Composable
private fun ImportHero(onImport: () -> Unit) {
    GradientCard(colors = AccentGradient, onClick = onImport, padding = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "IMPORT A PACKAGE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Bring a mod\nto life.",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color.White,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    ".oiv  \u00B7  .oivs  \u00B7  .rpf\nInspect every operation before it touches your game.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.86f),
                )
            }
            Spacer(Modifier.width(14.dp))
            Box(
                Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
                    .border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(38.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(Color.White.copy(alpha = 0.18f))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Browse files",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.ArrowForward, null, tint = Color.White, modifier = Modifier.size(15.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "ZIP, Super OIV and RPF containers",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun QuickStats(state: AppUiState, onManage: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile(
            icon = Icons.Filled.Extension,
            value = "${state.recent.size}",
            label = "Packages",
            tint = Accent,
            modifier = Modifier.weight(1f),
        )
        StatTile(
            icon = Icons.Filled.Layers,
            value = "${state.backups.size}",
            label = "Installs",
            tint = Mint,
            modifier = Modifier.weight(1f),
            onClick = onManage,
        )
        StatTile(
            icon = Icons.Filled.SportsEsports,
            value = when (val v = state.gameFolder.detected) {
                GameVersion.LEGACY -> "Gen8"
                GameVersion.ENHANCED -> "Gen9"
                else -> "\u2014"
            },
            label = "Game",
            tint = Sky,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StatTile(
    icon: ImageVector,
    value: String,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    GlassCard(modifier = modifier, accent = tint, padding = 13.dp, onClick = onClick) {
        Box(
            Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(value, style = MaterialTheme.typography.headlineSmall, color = tint)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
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
    val tint = when {
        folder.error != null -> Rose
        good -> Mint
        folder.isSet -> Amber
        else -> Accent
    }
    GlassCard(accent = tint) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(tint.copy(alpha = 0.26f), tint.copy(alpha = 0.1f))
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.FolderOpen, null,
                    tint = tint,
                    modifier = Modifier.size(21.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Game folder", style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !folder.isSet -> "Not configured yet"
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
                StatusChip("Unknown version", Amber)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f))
                .border(1.dp, tint.copy(alpha = 0.16f), RoundedCornerShape(13.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(6.dp).clip(CircleShape).background(
                    if (good) Mint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            )
            Spacer(Modifier.width(9.dp))
            AnimatedContent(folder.path ?: folder.uri ?: "No folder selected \u2014 point at GTA5.exe folder") { target ->
                Text(
                    target,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (folder.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(folder.error!!, style = MaterialTheme.typography.labelSmall, color = Rose)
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
private fun EmptyRecents(onImport: () -> Unit) {
    GlassCard(accent = Mint, padding = 22.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Mint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Extension, null, tint = Mint, modifier = Modifier.size(23.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Nothing imported yet", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(3.dp))
                Text(
                    "Pick a .oiv, .oivs or .rpf package to inspect its manifest, operations and compatibility.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        GhostButton(
            "Import your first package",
            onImport,
            icon = { Icon(Icons.Filled.Add, null, Modifier.size(16.dp)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RecentRow(
    recent: RecentPackage,
    index: Int,
    onOpen: (RecentPackage) -> Unit,
    onRemove: (RecentPackage) -> Unit,
) {
    val tint = packageAccents[index % packageAccents.size]
    GlassCard(onClick = { onOpen(recent) }, padding = 14.dp, accent = tint) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(tint.copy(alpha = 0.24f), tint.copy(alpha = 0.08f))
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Extension, null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    recent.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    listOfNotNull(
                        recent.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                        recent.tag.takeIf { it.isNotBlank() },
                        formatDate(recent.importedAt),
                    ).joinToString("  \u00B7  "),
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

@Composable
private fun TrustFooter() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.26f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Shield, null, tint = Mint, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            "Keys are derived from your own game files. No game data is bundled.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
