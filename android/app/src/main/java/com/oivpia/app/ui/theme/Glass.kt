package com.oivpia.app.ui.theme

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/* -------------------------------------------------------------------------- */
/* Ambient background                                                          */
/* -------------------------------------------------------------------------- */

@RequiresApi(Build.VERSION_CODES.S)
private fun Modifier.ambientBlur(radius: Float): Modifier = graphicsLayer {
    renderEffect = RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
}

@Composable
private fun AmbientOrb(
    color: Color,
    size: Dp,
    x: Dp,
    y: Dp,
    drift: Float,
    alpha: Float,
) {
    var modifier = Modifier
        .size(size)
        .offset(x = x, y = y)
        .graphicsLayer {
            translationX = drift * 74f
            translationY = drift * -38f
            this.alpha = alpha
        }
        .clip(CircleShape)
        .background(
            Brush.radialGradient(
                listOf(color.copy(alpha = 0.92f), color.copy(alpha = 0.34f), Color.Transparent)
            )
        )
    // Blur is a real GPU RenderEffect on Android 12+; older devices keep the
    // soft radial gradient, which already looks nearly identical.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        modifier = modifier.ambientBlur(52f)
    }
    Box(modifier)
}

@Composable
fun AmbientBackground() {
    val dark = isSystemInDarkTheme()
    val drift by rememberInfiniteTransition("ambient").animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(22_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
    )
    val breathe by rememberInfiniteTransition("breathe").animateFloat(
        initialValue = 0.78f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(9_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
    )
    Box(Modifier.fillMaxSize().background(if (dark) Color(0xFF0D0B18) else Color(0xFFF4F1FB))) {
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(
                    if (dark) {
                        listOf(Color(0xFF17122F), Color(0xFF0C1024), Color(0xFF101D26))
                    } else {
                        listOf(Color(0xFFFDFBFF), Color(0xFFF1EDFB), Color(0xFFEAF3FF))
                    },
                    start = Offset(0f, 0f),
                    end = Offset(1400f, 1600f),
                )
            )
        )
        AmbientOrb(
            color = if (dark) Color(0xFF5E43D8) else Color(0xFFB7A6FF),
            size = 340.dp, x = (-110).dp, y = (-80).dp,
            drift = drift, alpha = 0.55f * breathe,
        )
        AmbientOrb(
            color = if (dark) Color(0xFF1A7DA8) else Color(0xFF8FE6F5),
            size = 400.dp, x = 280.dp, y = 120.dp,
            drift = -drift, alpha = 0.42f * breathe,
        )
        AmbientOrb(
            color = if (dark) Color(0xFF9C3C86) else Color(0xFFFFC0D9),
            size = 300.dp, x = (-90).dp, y = 460.dp,
            drift = drift * 0.6f, alpha = 0.32f,
        )
    }
}

/* -------------------------------------------------------------------------- */
/* Glass surfaces                                                              */
/* -------------------------------------------------------------------------- */

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accent: Color = Accent,
    padding: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(24.dp)
    val fill = if (dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.68f)
    val stroke = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.34f else 0.96f),
            Color.White.copy(alpha = 0.04f),
            accent.copy(alpha = if (dark) 0.36f else 0.18f),
        )
    )
    val base = modifier
        .shadow(
            elevation = if (dark) 12.dp else 18.dp,
            shape = shape,
            ambientColor = accent.copy(alpha = 0.20f),
            spotColor = accent.copy(alpha = 0.12f),
        )
        .background(fill, shape)
        .border(BorderStroke(1.dp, stroke), shape)
        .clip(shape)
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)

    Box(base) {
        // A top-left specular sheen sells the frosted-glass look.
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.07f else 0.45f),
                        Color.Transparent,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(260f, 420f),
                )
            )
        )
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    colors: List<Color> = listOf(Accent, Color(0xFF9375FF)),
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .shadow(14.dp, shape, ambientColor = colors.first().copy(alpha = 0.4f))
            .clip(shape)
            .background(Brush.horizontalGradient(colors))
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clickable(enabled = enabled && !loading, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White
                )
            } else {
                icon?.invoke()
            }
            if (icon != null || loading) {
                androidx.compose.foundation.layout.Spacer(Modifier.size(10.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
    }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(18.dp)
    val tint = if (danger) Rose else MaterialTheme.colorScheme.primary
    Row(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(tint.copy(alpha = if (dark) 0.12f else 0.09f))
            .border(1.dp, tint.copy(alpha = 0.32f), shape)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            icon()
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun StatusChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) {
    val bg = if (filled) color.copy(alpha = 0.14f) else Color.Transparent
    Text(
        text = text,
        modifier = modifier
            .clip(RoundedCornerShape(100.dp))
            .background(bg)
            .border(1.dp, color.copy(alpha = 0.34f), RoundedCornerShape(100.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = color,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (action != null) Row(content = action)
    }
}

@Composable
fun GlassTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (isSystemInDarkTheme()) 0.08f else 0.7f))
                .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (actions != null) Row(content = actions)
    }
}

/** Small circular icon-only control used inside glass cards. */
@Composable
fun GlassIconButton(
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (isSystemInDarkTheme()) 0.08f else 0.66f))
            .border(1.dp, Color.White.copy(alpha = 0.36f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { icon() }
}

object GlassPadding {
    val screen = PaddingValues(horizontal = 20.dp)
}
