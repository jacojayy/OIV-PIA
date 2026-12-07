package com.oivpia.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Attachment
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oivpia.app.ui.common.InfoRow
import com.oivpia.app.ui.common.OperationTree
import com.oivpia.app.ui.common.Swatch
import com.oivpia.app.ui.common.intensityLabel
import com.oivpia.app.ui.theme.Accent
import com.oivpia.app.ui.theme.AccentBright
import com.oivpia.app.ui.theme.AccentGradient
import com.oivpia.app.ui.theme.Amber
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.GlassTopBar
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.PrimaryButton
import com.oivpia.app.ui.theme.Rose
import com.oivpia.app.ui.theme.Sky
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppUiState
import com.oivpia.core.model.GameVersion

@Composable
fun PackageDetailScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onInstall: () -> Unit,
    onSkipBackup: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val loaded = state.loaded
    if (loaded == null) {
        Column(modifier.padding(20.dp)) {
            GlassTopBar("Package details", onBack)
            Spacer(Modifier.height(16.dp))
            GlassCard {
                Text("No package loaded", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Import a package from the Home tab to see its details.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }
    val meta = loaded.packageRef.metadata
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showFullDescription by remember(loaded.id) { mutableStateOf(false) }
    var showAllOps by remember(loaded.id) { mutableStateOf(false) }
    var skipConfirm by remember { mutableStateOf(false) }

    fun openLink(raw: String) {
        if (raw.isBlank()) return
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(raw))) }
    }

    val issue: String? = when {
        meta.gameVersion == GameVersion.ANY -> null
        state.gameFolder.detected == null || state.gameFolder.detected == GameVersion.ANY ->
            "Set a detected game folder to confirm compatibility."
        meta.gameVersion != state.gameFolder.detected ->
            "This package targets ${intensityLabel(meta.gameVersion)}, but ${intensityLabel(state.gameFolder.detected!!)} was detected."
        else -> null
    }

    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, top = 12.dp, end = 20.dp, bottom = 190.dp
            ),
        ) {
            item {
                GlassTopBar("Package details", onBack, subtitle = loaded.displayName)
            }
            item {
                Hero(
                    name = if (meta.name.isBlank()) loaded.displayName else meta.name,
                    meta = meta,
                    icon = loaded.icon,
                    fiveM = loaded.packageRef.isFiveM,
                    operationCount = loaded.operationCount,
                )
            }
            item {
                GlassCard {
                    Text("Compatibility", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    if (issue == null) {
                        StatusChip("Looks compatible", Mint)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (state.gameFolder.detected == null) "Game version is unrestricted for this package."
                            else "Detected ${intensityLabel(state.gameFolder.detected!!)}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        StatusChip("Check before installing", Amber)
                        Spacer(Modifier.height(8.dp))
                        Text(issue, style = MaterialTheme.typography.bodyMedium, color = Amber)
                    }
                    if (!state.gameFolder.isSet) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "No game folder configured - install will be unavailable until you set one in Settings.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            item {
                GlassCard(accent = Mint) {
                    Text("Description", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (meta.description.isBlank()) "No short description provided." else meta.description,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FooterLink(meta.descriptionFooterLinkTitle, meta.descriptionFooterLink) { openLink(it) }
                    if (meta.largeDescription.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            meta.largeDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (showFullDescription) Int.MAX_VALUE else 6,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.animateContentSize().clickable { showFullDescription = !showFullDescription },
                        )
                        TextButton(onClick = { showFullDescription = !showFullDescription }) {
                            Text(if (showFullDescription) "Show less" else "Read full notes")
                        }
                        FooterLink(meta.largeDescriptionFooterLinkTitle, meta.largeDescriptionFooterLink) { openLink(it) }
                    }
                }
            }
            item {
                GlassCard(accent = Sky) {
                    Text("Authorship & license", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    InfoRow("Author", if (meta.authorDisplayName.isBlank()) "Unknown" else meta.authorDisplayName)
                    if (meta.license.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        InfoRow("License", meta.license)
                    }
                    FooterLink(meta.licenseFooterLinkTitle, meta.licenseFooterLink) { openLink(it) }
                    val links = buildList {
                        if (meta.authorActionLink.isNotBlank()) add("Home" to meta.authorActionLink)
                        if (meta.authorWeb.isNotBlank()) add("Web" to meta.authorWeb)
                        if (meta.authorYoutube.isNotBlank()) {
                            val url = if (meta.authorYoutube.startsWith("http", true)) meta.authorYoutube
                            else "https://www.youtube.com/c/${meta.authorYoutube}"
                            add("YouTube" to url)
                        }
                        if (meta.authorFacebook.isNotBlank()) {
                            val url = if (meta.authorFacebook.startsWith("http", true)) meta.authorFacebook
                            else "https://facebook.com/${meta.authorFacebook}"
                            add("Facebook" to url)
                        }
                        if (meta.authorTwitter.isNotBlank()) {
                            val url = if (meta.authorTwitter.startsWith("http", true)) meta.authorTwitter
                            else "https://twitter.com/${meta.authorTwitter}"
                            add("Twitter" to url)
                        }
                    }
                    if (links.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            links.take(3).forEach { (label, url) -> LinkChip(label, url) { openLink(it) } }
                        }
                    }
                }
            }
            if (meta.headerBackground.isNotBlank() || meta.iconBackground.isNotBlank() || meta.useBlackTextColor) {
                item {
                    GlassCard(accent = Amber) {
                        Text("Manifest colors", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Swatch(meta.headerBackground, "Header")
                            Swatch(meta.iconBackground, "Icon")
                        }
                        if (meta.useBlackTextColor) {
                            Spacer(Modifier.height(10.dp))
                            StatusChip("Dark header text", Color(0xFF3B3A44))
                        }
                    }
                }
            }
            item {
                GlassCard(accent = AccentBright) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Operations", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        StatusChip("${loaded.operationCount}", AccentBright)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (loaded.operationTree.isEmpty()) {
                        Text("No operations found.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        val visible = if (showAllOps) loaded.operationTree else loaded.operationTree.take(12)
                        OperationTree(visible)
                        if (loaded.operationTree.size > 12) {
                            TextButton(onClick = { showAllOps = !showAllOps }) {
                                Text(if (showAllOps) "Show less" else "Show all ${loaded.operationTree.size} groups")
                            }
                        }
                    }
                }
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(24.dp)),
        ) {
            GlassCard(padding = 14.dp, accent = Mint) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tune, null, tint = Mint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Skip backup", style = MaterialTheme.typography.labelMedium)
                        Text(
                            "Cannot be reverted from Manage Mods",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.skipBackup,
                        onCheckedChange = { checked ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (checked) skipConfirm = true else onSkipBackup(false)
                        },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Mint),
                    )
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = "Install package",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onInstall()
                    },
                    enabled = state.gameFolder.isSet,
                    icon = { Icon(Icons.Filled.Attachment, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }

    if (skipConfirm) {
        AlertDialog(
            onDismissRequest = { skipConfirm = false },
            title = { Text("Skip backup?") },
            text = {
                Text(
                    "No backup of the touched game files will be created.\n\n" +
                        "\u2022 This install will not appear in Manage Mods\n" +
                        "\u2022 You will not be able to revert it in the app"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onSkipBackup(true)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    skipConfirm = false
                }) { Text("Continue without backup") }
            },
            dismissButton = { TextButton(onClick = { skipConfirm = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(
    name: String,
    meta: com.oivpia.core.model.OivMetadata,
    icon: androidx.compose.ui.graphics.ImageBitmap?,
    fiveM: Boolean,
    operationCount: Int,
) {
    GlassCard(padding = 18.dp, accent = Accent) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(Brush.horizontalGradient(AccentGradient))
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val bitmap = icon
            if (bitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(74.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                )
            } else {
                Box(
                    Modifier
                        .size(74.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Accent, AccentBright, Sky))),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        meta.tag.take(2).let { if (it.isBlank()) "OIV" else it },
                        color = Color.White, style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (meta.version.isNotBlank() && meta.version != "0.0") StatusChip("v${meta.version}", Accent)
                    if (meta.tag.isNotBlank()) StatusChip(meta.tag, Sky)
                    if (fiveM) StatusChip("FiveM", Mint)
                    StatusChip(intensityLabel(meta.gameVersion), Amber)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniStat("${operationCount}", "operations", Accent, Modifier.weight(1f))
            MiniStat(
                if (meta.authorDisplayName.isBlank()) "\u2014" else meta.authorDisplayName,
                "author",
                Mint,
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MiniStat(value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(tint.copy(alpha = 0.09f))
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Text(value, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FooterLink(title: String, url: String, onClick: (String) -> Unit) {
    if (url.isBlank()) return
    Spacer(Modifier.height(8.dp))
    Text(
        if (title.isBlank()) "Read more" else title,
        style = MaterialTheme.typography.labelSmall,
        color = com.oivpia.app.ui.theme.AccentBright,
        modifier = Modifier.clickable { onClick(url) },
    )
}

@Composable
private fun LinkChip(label: String, url: String, onClick: (String) -> Unit) {
    val icon = when {
        label.contains("YouTube", true) -> Icons.Filled.PlayCircle
        label.equals("Web", true) || label.equals("Home", true) -> Icons.Filled.Language
        else -> Icons.Filled.Link
    }
    Row(
        Modifier.clip(RoundedCornerShape(100.dp))
            .background(com.oivpia.app.ui.theme.Accent.copy(alpha = 0.12f))
            .clickable { onClick(url) }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(14.dp), tint = com.oivpia.app.ui.theme.AccentBright)
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = com.oivpia.app.ui.theme.AccentBright)
    }
}
