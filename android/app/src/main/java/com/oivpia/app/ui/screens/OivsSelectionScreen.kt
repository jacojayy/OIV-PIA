package com.oivpia.app.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oivpia.app.ui.theme.Accent
import com.oivpia.app.ui.theme.AccentBright
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.GlassTopBar
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.PrimaryButton
import com.oivpia.app.ui.theme.SectionHeader
import com.oivpia.app.ui.theme.Sky
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppUiState
import com.oivpia.core.oivs.OivsGroup
import com.oivpia.core.oivs.OivsMedia
import com.oivpia.core.oivs.OivsModule
import java.io.File

/**
 * Selection UI for `.oivs` super packages: required modules stay on, optional
 * modules can be toggled, and each group gets exactly one choice ("none" is a
 * real choice when the group allows it). Building hands a normal `OivPackage`
 * back to the existing Detail / Install flow.
 */
@Composable
fun OivsSelectionScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onToggleModule: (String, Boolean) -> Unit,
    onChooseOption: (String, String) -> Unit,
    onNameChange: (String) -> Unit,
    onVersionChange: (String) -> Unit,
    onBuild: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selection = state.oivs
    if (selection == null) {
        Column(modifier.padding(20.dp)) {
            GlassTopBar("Package options", onBack)
            Spacer(Modifier.height(16.dp))
            GlassCard {
                Text("No super OIV loaded", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Import a .oivs file from the Home tab to choose its modules and options.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        return
    }

    val pkg = selection.packageRef
    val haptic = LocalHapticFeedback.current
    val contentPath = pkg.contentPath
    val rootPath = pkg.rootPath

    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, top = 12.dp, end = 20.dp, bottom = 180.dp,
            ),
        ) {
            item {
                GlassTopBar("Package options", onBack, subtitle = selection.displayName)
            }
            item {
                GlassCard(accent = AccentBright) {
                    Text("Build your install", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Required modules are locked on. Toggle optional modules, then pick one option per group." +
                            " Choose “None” to skip a group when the author allows it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    StatusChip("${selection.enabledModules.size} modules", Mint)
                }
            }
            item {
                GlassCard(accent = Sky) {
                    Text("Package identity", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = selection.buildName,
                        onValueChange = onNameChange,
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = selection.buildVersion,
                        onValueChange = onVersionChange,
                        label = { Text("Version") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (pkg.modules.isNotEmpty()) {
                item { SectionHeader("Modules", subtitle = "Select the parts to install") }
                itemsIndexed(pkg.modules) { _, module ->
                    ModuleCard(
                        module = module,
                        enabled = module.id in selection.enabledModules,
                        contentPath = contentPath,
                        rootPath = rootPath,
                        onToggle = { checked ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleModule(module.id, checked)
                        },
                    )
                }
            }
            if (pkg.groups.isNotEmpty()) {
                item { SectionHeader("Options", subtitle = "One choice per group") }
                itemsIndexed(pkg.groups) { _, group ->
                    GroupCard(
                        group = group,
                        selectedId = selection.groupChoices[group.id] ?: "none",
                        contentPath = contentPath,
                        rootPath = rootPath,
                        onChoose = { optionId ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onChooseOption(group.id, optionId)
                        },
                    )
                }
            }
            item {
                Text(
                    "The package is assembled from your selection and then opened for a final review before installing.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            GlassCard(padding = 14.dp, accent = Mint) {
                PrimaryButton(
                    text = "Build & continue",
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onBuild()
                    },
                )
            }
        }
    }
}

@Composable
private fun ModuleCard(
    module: OivsModule,
    enabled: Boolean,
    contentPath: File,
    rootPath: File,
    onToggle: (Boolean) -> Unit,
) {
    GlassCard(accent = if (enabled) Mint else Accent) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        module.name.ifBlank { module.id.ifBlank { "Module" } },
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (module.required) {
                        StatusChip("Required", Mint)
                    } else {
                        StatusChip("Optional", AccentBright, filled = false)
                    }
                }
                if (module.description.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        module.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                enabled = !module.required,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = Mint),
            )
        }
        MediaPreviews(module.media, contentPath, rootPath)
    }
}

@Composable
private fun GroupCard(
    group: OivsGroup,
    selectedId: String,
    contentPath: File,
    rootPath: File,
    onChoose: (String) -> Unit,
) {
    GlassCard(accent = Accent) {
        Text(
            group.title.ifBlank { group.id.ifBlank { "Options" } },
            style = MaterialTheme.typography.titleSmall,
        )
        if (group.description.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                group.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (group.options.isEmpty()) {
            Text("No options listed for this group.", style = MaterialTheme.typography.labelSmall)
        }
        group.options.forEach { option ->
            val selected = selectedId == option.id
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .backgroundTint(selected)
                    .clickable { onChoose(option.id) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    RadioButton(selected = selected, onClick = { onChoose(option.id) }, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            option.name.ifBlank { option.id.ifBlank { "Option" } },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (option.description.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                option.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                MediaPreviews(option.media, contentPath, rootPath)
            }
            Spacer(Modifier.height(4.dp))
        }
        if (group.allowNone) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .backgroundTint(selectedId == "none")
                    .clickable { onChoose("none") }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = selectedId == "none",
                    onClick = { onChoose("none") },
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("None", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Small helper that keeps the selected row visually consistent with glass cards. */
@Composable
private fun Modifier.backgroundTint(selected: Boolean): Modifier =
    background(
        if (selected) Mint.copy(alpha = 0.14f) else Accent.copy(alpha = 0.07f),
        RoundedCornerShape(14.dp),
    )

@Composable
private fun MediaPreviews(media: List<OivsMedia>, contentPath: File, rootPath: File) {
    media.forEach { item ->
        val image = remember(item.image, contentPath, rootPath) {
            decodeMediaImage(item.image, contentPath, rootPath)
        }
        val hasText = item.title.isNotBlank() || item.caption.isNotBlank() ||
            item.before.isNotBlank() || item.after.isNotBlank()
        if (image == null && !hasText) return@forEach
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .backgroundTint(false)
                .padding(10.dp),
        ) {
            if (item.title.isNotBlank()) {
                Text(item.title, style = MaterialTheme.typography.labelMedium)
            }
            if (image != null) {
                Spacer(Modifier.height(6.dp))
                Image(
                    bitmap = image,
                    contentDescription = item.title.ifBlank { "Preview" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 170.dp).clip(RoundedCornerShape(12.dp)),
                )
            }
            if (item.caption.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    item.caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.before.isNotBlank()) {
                Text("Before: ${item.before}", style = MaterialTheme.typography.labelSmall, color = AccentBright)
            }
            if (item.after.isNotBlank()) {
                Text("After: ${item.after}", style = MaterialTheme.typography.labelSmall, color = Mint)
            }
        }
    }
}

/** Tries embedded base64, an absolute path, then both OIVS roots. */
private fun decodeMediaImage(raw: String, contentPath: File, rootPath: File): ImageBitmap? {
    if (raw.isBlank()) return null
    if (raw.startsWith("data:image", ignoreCase = true)) {
        return runCatching {
            val payload = raw.substringAfter(',', "")
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
    val candidates = if (raw.startsWith("/")) {
        listOf(File(raw))
    } else {
        listOf(File(contentPath, raw), File(rootPath, raw), File(raw))
    }
    for (candidate in candidates) {
        val bitmap = runCatching {
            if (candidate.isFile) BitmapFactory.decodeFile(candidate.absolutePath) else null
        }.getOrNull()
        if (bitmap != null) return bitmap.asImageBitmap()
    }
    return null
}
