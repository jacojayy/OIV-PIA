package com.oivpia.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oivpia.app.ui.common.AnimatedEntry
import com.oivpia.app.ui.common.ProgressRing
import com.oivpia.app.ui.theme.Amber
import com.oivpia.app.ui.theme.GhostButton
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.GlassTopBar
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.Rose
import com.oivpia.app.ui.theme.PrimaryButton
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppUiState
import com.oivpia.app.viewmodel.InstallState
import com.oivpia.core.model.GameVersion
import kotlinx.coroutines.launch

@Composable
fun InstallScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val install = state.install
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(install) {
        when (install) {
            is InstallState.Success -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            is InstallState.Failed -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            else -> Unit
        }
    }
    val loadedPackage = state.loaded
    val packageName = listOfNotNull(
        loadedPackage?.packageRef?.metadata?.name?.takeIf { it.isNotBlank() },
        loadedPackage?.displayName?.takeIf { it.isNotBlank() },
    ).firstOrNull() ?: "Package"

    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        GlassTopBar("Installing", onBack, subtitle = packageName)
        Spacer(Modifier.height(14.dp))
        AnimatedContent(
            targetState = install,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "installState",
        ) { target ->
            when (target) {
                InstallState.Idle -> IdleView(onBack)
                is InstallState.Running -> RunningView(target, packageName, onCancel)
                is InstallState.Success -> ResultView(
                    iconTint = Mint, icon = Icons.Filled.CheckCircle,
                    title = "Installation complete",
                    detail = "$packageName is installed. A backup session was recorded unless backup was skipped.",
                    log = target.log, onRetry = null, onManage = onManage, onBack = onBack,
                )
                is InstallState.Failed -> ResultView(
                    iconTint = Rose, icon = Icons.Filled.ErrorOutline,
                    title = "Installation failed",
                    detail = target.reason,
                    log = target.log, onRetry = onRetry, onManage = null, onBack = onBack,
                )
                is InstallState.Cancelled -> ResultView(
                    iconTint = Amber, icon = Icons.Filled.StopCircle,
                    title = "Installation cancelled",
                    detail = "The operation stopped after the current step. Some files may have changed; check Manage Mods.",
                    log = target.log, onRetry = onRetry, onManage = onManage, onBack = onBack,
                )
            }
        }
    }
}

@Composable
private fun IdleView(onBack: () -> Unit) {
    GlassCard {
        Text("Nothing is installing", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text("Open a package and press Install to begin.", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(14.dp))
        GhostButton("Back", onBack)
    }
}

@Composable
private fun RunningView(state: InstallState.Running, name: String, onCancel: () -> Unit) {
    val progress = (state.done.toFloat() / state.total.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                StatusChip("WORKING", Amber)
                Spacer(Modifier.height(10.dp))
                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(16.dp))
                ProgressRing(progress, "step ${state.done} / ${state.total}")
                Spacer(Modifier.height(8.dp))
                Text(
                    "Copying archives, applying operations and writing backups\u2026",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        GlassCard(padding = 16.dp, accent = Mint) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Live log", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                StatusChip("${state.log.size}", Mint)
            }
            Spacer(Modifier.height(10.dp))
            val listState = rememberLazyListState()
            LaunchedEffect(state.log.size) {
                if (state.log.isNotEmpty()) {
                    launch { listState.animateScrollToItem(state.log.size - 1) }
                }
            }
            Box(
                Modifier.height(240.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f))
            ) {
                LazyColumn(state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
                    itemsIndexed(state.log) { index, line ->
                        AnimatedEntry(index.coerceAtMost(8)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    "%02d".format(index + 1),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Mint,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
        GhostButton("Cancel install", onCancel, danger = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(100.dp))
    }
}

@Composable
private fun ResultView(
    iconTint: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    log: List<String>,
    onRetry: (() -> Unit)?,
    onManage: (() -> Unit)?,
    onBack: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(accent = iconTint) {
            Box(
                Modifier.size(62.dp).clip(CircleShape).background(iconTint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (log.isNotEmpty()) {
            GlassCard(padding = 16.dp) {
                Text("Operation log", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(10.dp))
                log.takeLast(14).forEachIndexed { index, line ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text("${index + 1}.", style = MaterialTheme.typography.labelSmall, color = iconTint)
                        Spacer(Modifier.width(8.dp))
                        Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }
                    if (index < log.takeLast(14).size - 1) Spacer(Modifier.height(5.dp))
                }
            }
        }
        if (onRetry != null) {
            PrimaryButton("Try again", onRetry, colors = listOf(iconTint, iconTint.copy(alpha = 0.72f)))
        }
        if (onManage != null) {
            GhostButton("Manage mods", onManage, modifier = Modifier.fillMaxWidth())
        }
        GhostButton("Back to home", onBack, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(100.dp))
    }
}
