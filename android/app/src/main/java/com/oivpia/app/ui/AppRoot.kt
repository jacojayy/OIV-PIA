package com.oivpia.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oivpia.app.ui.common.AnimatedEntry
import com.oivpia.app.ui.screens.HomeScreen
import com.oivpia.app.ui.screens.InstallScreen
import com.oivpia.app.ui.screens.ManageScreen
import com.oivpia.app.ui.screens.OivsSelectionScreen
import com.oivpia.app.ui.screens.PackageDetailScreen
import com.oivpia.app.ui.screens.SettingsScreen
import com.oivpia.app.ui.theme.Accent
import com.oivpia.app.ui.theme.AccentBright
import com.oivpia.app.ui.theme.AccentGradient
import com.oivpia.app.ui.theme.AmbientBackground
import com.oivpia.app.ui.theme.Cyan
import com.oivpia.app.ui.theme.GlassCard
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.StatusChip
import com.oivpia.app.viewmodel.AppViewModel
import com.oivpia.app.viewmodel.Screen
import kotlinx.coroutines.delay

@Composable
fun AppRoot(
    vm: AppViewModel,
    onImport: () -> Unit,
    onPickTree: () -> Unit,
    onRequestAllFiles: () -> Unit,
) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

    DisposableEffect(dark) {
        val window = (context as Activity).window
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !dark
        onDispose { }
    }

    BackHandler(enabled = state.screen !is Screen.Home) {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        vm.goBack()
    }

    LaunchedEffect(state.snackbar) {
        if (state.snackbar != null) {
            delay(3_400)
            vm.consumeSnackbar()
        }
    }

    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        AmbientBackground()

        androidx.compose.animation.AnimatedContent(
            targetState = state.screen,
            transitionSpec = {
                (slideInHorizontally { it / 8 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 8 } + fadeOut())
            },
            label = "screen",
            modifier = Modifier.fillMaxSize(),
        ) { screen ->
            Box(Modifier.fillMaxSize()) {
                when (screen) {
                    Screen.Home -> HomeScreen(
                        state = state,
                        onImport = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); onImport() },
                        onPickTree = onPickTree,
                        onEnterPath = { vm.setPathDialog(true) },
                        onOpenRecent = { vm.openRecent(it) },
                        onRemoveRecent = { vm.removeRecent(it) },
                        onManage = { vm.navigate(Screen.Manage) },
                    )
                    is Screen.Detail -> PackageDetailScreen(
                        state = state,
                        onBack = vm::goBack,
                        onInstall = vm::install,
                        onSkipBackup = vm::setSkipBackup,
                    )
                    is Screen.OivsSelect -> OivsSelectionScreen(
                        state = state,
                        onBack = vm::goBack,
                        onToggleModule = vm::toggleOivsModule,
                        onChooseOption = vm::chooseOivsOption,
                        onNameChange = vm::setOivsName,
                        onVersionChange = vm::setOivsVersion,
                        onBuild = vm::buildOivsPackage,
                    )
                    Screen.Install -> InstallScreen(
                        state = state,
                        onBack = vm::goBack,
                        onCancel = vm::cancelInstall,
                        onRetry = vm::install,
                        onManage = { vm.navigate(Screen.Manage) },
                    )
                    Screen.Manage -> ManageScreen(
                        state = state,
                        onRefresh = vm::refreshBackups,
                        onUninstall = { session, mode -> vm.uninstall(session.id, session.modName, mode) },
                        onDismissUninstall = vm::dismissUninstall,
                        onHome = vm::goBack,
                    )
                    Screen.Settings -> SettingsScreen(
                        state = state,
                        onHome = vm::goBack,
                        onPickTree = onPickTree,
                        onEnterPath = { vm.setPathDialog(true) },
                        onClearFolder = vm::clearGameFolder,
                        onDetect = vm::refreshGameStatus,
                        onRequestAllFiles = onRequestAllFiles,
                    )
                }
            }
        }

        val tab = when (state.screen) {
            Screen.Home -> 0
            Screen.Manage -> 1
            Screen.Settings -> 2
            else -> -1
        }
        AnimatedVisibility(
            visible = tab >= 0,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            GlassNavBar(selected = tab.coerceAtLeast(0)) { index ->
                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                vm.navigate(
                    when (index) {
                        0 -> Screen.Home
                        1 -> Screen.Manage
                        else -> Screen.Settings
                    }
                )
                if (index == 1) vm.refreshBackups()
                if (index == 0 || index == 2) vm.refreshGameStatus()
            }
        }

        AnimatedVisibility(
            visible = state.snackbar != null,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
        ) {
            state.snackbar?.let { message ->
                AnimatedEntry {
                    Row(
                        Modifier
                            .padding(horizontal = 20.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
                                    )
                                )
                            )
                            .border(
                                1.dp,
                                Brush.horizontalGradient(listOf(Mint.copy(alpha = 0.5f), Accent.copy(alpha = 0.4f))),
                                RoundedCornerShape(100.dp),
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = Mint,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(message, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
            }
        }

        if (state.busy) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)),
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(padding = 24.dp, accent = Accent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = Accent, strokeWidth = 3.dp, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("Working\u2026", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Preparing your package",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.showPathDialog) {
        PathDialog(
            onDismiss = { vm.setPathDialog(false) },
            onConfirm = { vm.setDirectFolder(it) },
        )
    }
}

@Composable
private fun PathDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var path by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = {
            Column {
                StatusChip("DIRECT PATH", AccentBright, filled = false)
                Spacer(Modifier.height(10.dp))
                Text("Game folder path", style = MaterialTheme.typography.headlineSmall)
            }
        },
        text = {
            Column {
                Text(
                    "Enter the absolute path to your GTA V folder \u2014 for example a Winlator or GameNative drive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    singleLine = true,
                    label = { Text("Folder path") },
                    placeholder = { Text("/storage/emulated/0/GTA V") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(path) }) { Text("Use this path", style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private data class NavItem(
    val label: String,
    val selected: ImageVector,
    val unselected: ImageVector,
)

@Composable
private fun GlassNavBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        NavItem("Home", Icons.Filled.Home, Icons.Outlined.Home),
        NavItem("Mods", Icons.Filled.Layers, Icons.Outlined.Layers),
        NavItem("Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
    )
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .navigationBarsPadding()
            .height(72.dp)
            .shadow(26.dp, shape, ambientColor = Accent.copy(alpha = 0.34f), spotColor = Accent.copy(alpha = 0.16f))
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        if (dark) Color(0xF21B1732) else Color(0xF7FFFFFF),
                        if (dark) Color(0xF2141128) else Color(0xEAF4EFFF),
                    )
                )
            )
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.34f else 0.98f),
                        Accent.copy(alpha = 0.08f),
                        Accent.copy(alpha = 0.26f),
                    ),
                    start = Offset(0f, 0f), end = Offset(700f, 90f),
                ),
                shape,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        items.forEachIndexed { index, item ->
            val active = index == selected
            val interaction = remember { MutableInteractionSource() }
            val scale by animateFloatAsState(
                if (active) 1.06f else 1f,
                spring(stiffness = Spring.StiffnessMediumLow),
                label = "navScale",
            )
            val glow by animateFloatAsState(if (active) 1f else 0f, spring(), label = "navGlow")
            val tint by animateColorAsState(
                if (active) AccentBright else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "navTint",
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                    ) { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .width(62.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Accent.copy(alpha = 0.28f * glow),
                                    AccentBright.copy(alpha = 0.16f * glow),
                                )
                            )
                        )
                        .border(
                            1.dp,
                            Accent.copy(alpha = 0.3f * glow),
                            RoundedCornerShape(13.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (active) item.selected else item.unselected,
                        contentDescription = item.label,
                        tint = tint,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    item.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                )
            }
        }
    }
}
