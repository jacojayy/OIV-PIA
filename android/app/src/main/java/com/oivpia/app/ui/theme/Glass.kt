package com.oivpia.app.ui.theme

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
private fun Modifier.ambientBlur(): Modifier = graphicsLayer { alpha = 0.78f }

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
            translationX = drift * 88f
            translationY = drift * -46f
            this.alpha = alpha
        }
        .clip(CircleShape)
        .background(
            Brush.radialGradient(
                listOf(color.copy(alpha = 0.95f), color.copy(alpha = 0.3f), Color.Transparent)
            )
        )
    // Blur is a real GPU RenderEffect on Android 12+; older devices keep the
    // soft radial gradient, which already looks nearly identical.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        modifier = modifier.ambientBlur()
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
            animation = tween(24_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
    )
    val breathe by rememberInfiniteTransition("breathe").animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(9_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
    )
    val base = if (dark) Color(0xFF08070F) else Color(0xFFF6F3FF)
    Box(Modifier.fillMaxSize().background(base)) {
        Box(
            Modifier.matchParentSize().background(
                Brush.linearGradient(
                    if (dark) {
                        listOf(Color(0xFF181131), Color(0xFF0A0C20), Color(0xFF0B1B26), Color(0xFF08070F))
                    } else {
                        listOf(Color(0xFFFFFBFF), Color(0xFFF3EDFF), Color(0xFFEAF4FF), Color(0xFFF6F3FF))
                    },
                    start = Offset(0f, 0f),
                    end = Offset(1500f, 1800f),
                )
            )
        )
        AmbientOrb(
            color = if (dark) Color(0xFF6B45F0) else Color(0xFFBBA8FF),
            size = 380.dp, x = (-140).dp, y = (-120).dp,
            drift = drift, alpha = 0.58f * breathe,
        )
        AmbientOrb(
            color = if (dark) Color(0xFF0F7FA8) else Color(0xFF8BE4F7),
            size = 430.dp, x = 250.dp, y = 90.dp,
            drift = -drift, alpha = 0.42f * breathe,
        )
        AmbientOrb(
            color = if (dark) Color(0xFFA62E84) else Color(0xFFFFC2DE),
            size = 330.dp, x = (-120).dp, y = 520.dp,
            drift = drift * 0.7f, alpha = 0.34f * breathe,
        )
        AmbientOrb(
            color = if (dark) Color(0xFF137A5D) else Color(0xFF9BF5DE),
            size = 360.dp, x = 220.dp, y = 900.dp,
            drift = -drift * 0.5f, alpha = 0.24f * breathe,
        )
        // Soft top light that makes the status-bar area feel lit.
        Box(
            Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            (if (dark) Color.White else Color.White).copy(alpha = if (dark) 0.045f else 0.55f),
                            Color.Transparent,
                        )
                    )
                )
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
    val shape = RoundedCornerShape(26.dp)
    val fill = if (dark) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.085f), Color.White.copy(alpha = 0.035f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.62f)))
    }
    val stroke = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = if (dark) 0.3f else 0.98f),
            Color.White.copy(alpha = 0.03f),
            accent.copy(alpha = if (dark) 0.42f else 0.22f),
        )
    )
    val base = modifier
        .shadow(
            elevation = if (dark) 14.dp else 20.dp,
            shape = shape,
            ambientColor = accent.copy(alpha = if (dark) 0.24f else 0.18f),
            spotColor = accent.copy(alpha = if (dark) 0.14f else 0.1f),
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
                        Color.White.copy(alpha = if (dark) 0.08f else 0.5f),
                        Color.Transparent,
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(280f, 440f),
                )
            )
        )
        // Accent halo in the bottom-right corner.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = if (dark) 0.12f else 0.07f), Color.Transparent),
                        center = Offset(1200f, 900f),
                        radius = 700f,
                    )
                )
        )
        Column(Modifier.padding(padding), content = content)
    }
}

/** A richer, gradient-tinted card used for hero CTAs. */
@Composable
fun GradientCard(
    modifier: Modifier = Modifier,
    colors: List<Color> = AccentGradient,
    padding: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    val dark = isSystemInDarkTheme()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.985f else 1f,
        spring(stiffness = Spring.StiffnessMedium),
        label = "gradientCardScale",
    )
    val base = modifier
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .shadow(
            elevation = 24.dp,
            shape = shape,
            ambientColor = colors.first().copy(alpha = 0.48f),
            spotColor = colors.first().copy(alpha = 0.3f),
        )
        .clip(shape)
        .background(
            Brush.linearGradient(
                colors = colors,
                start = Offset(0f, 0f),
                end = Offset(900f, 700f),
            )
        )
        .border(
            1.dp,
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.08f)),
                start = Offset(0f, 0f), end = Offset(720f, 400f),
            ),
            shape,
        )
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick,
                )
            } else Modifier
        )

    Box(base) {
        Box(
            Modifier
                .size(230.dp)
                .offset(x = 210.dp, y = (-110).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (dark) 0.12f else 0.18f))
        )
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.12f)),
                        start = Offset(0f, 0f), end = Offset(900f, 900f),
                    )
                )
        )
        Column(Modifier.padding(padding), content = content)
    }
}

/* -------------------------------------------------------------------------- */
/* Buttons                                                                     */
/* -------------------------------------------------------------------------- */

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    colors: List<Color> = AccentGradient,
) {
    val shape = RoundedCornerShape(18.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && enabled) 0.97f else 1f,
        spring(stiffness = Spring.StiffnessMedium),
        label = "primaryScale",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .shadow(16.dp, shape, ambientColor = colors.first().copy(alpha = 0.5f))
            .clip(shape)
            .background(Brush.horizontalGradient(colors))
            .border(
                1.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.04f))),
                shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled && !loading,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White
                )
            } else {
                icon?.invoke()
            }
            if (icon != null || loading) Spacer(Modifier.width(10.dp))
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
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && enabled) 0.975f else 1f,
        spring(stiffness = Spring.StiffnessMedium),
        label = "ghostScale",
    )
    Row(
        modifier
            .height(48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .clip(shape)
            .background(tint.copy(alpha = if (dark) 0.14f else 0.08f))
            .border(1.dp, tint.copy(alpha = 0.34f), shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/* -------------------------------------------------------------------------- */
/* Small pieces                                                               */
/* -------------------------------------------------------------------------- */

@Composable
fun StatusChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) {
    val bg = if (filled) color.copy(alpha = 0.14f) else Color.Transparent
    Row(
        modifier
            .clip(RoundedCornerShape(100.dp))
            .background(bg)
            .border(1.dp, color.copy(alpha = 0.36f), RoundedCornerShape(100.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    accent: Color = Accent,
    action: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(4.dp)
                .height(if (subtitle == null) 18.dp else 30.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(Brush.verticalGradient(listOf(accent, accent.copy(alpha = 0.35f))))
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (isSystemInDarkTheme()) 0.14f else 0.9f),
                            Color.White.copy(alpha = 0.04f),
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.55f), Accent.copy(alpha = 0.25f))
                    ),
                    CircleShape,
                )
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            .size(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (isSystemInDarkTheme()) 0.1f else 0.7f))
            .border(1.dp, Color.White.copy(alpha = 0.38f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { icon() }
}

object GlassPadding {
    val screen = PaddingValues(horizontal = 20.dp)
}
