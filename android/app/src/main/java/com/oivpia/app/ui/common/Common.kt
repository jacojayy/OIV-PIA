package com.oivpia.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Canvas
import com.oivpia.app.ui.theme.Accent
import com.oivpia.app.ui.theme.AccentBright
import com.oivpia.app.ui.theme.Amber
import com.oivpia.app.ui.theme.Cyan
import com.oivpia.app.ui.theme.Mint
import com.oivpia.app.ui.theme.Rose
import com.oivpia.app.ui.theme.Sky
import com.oivpia.app.viewmodel.OperationKind
import com.oivpia.app.viewmodel.OperationNode
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Locale

@Composable
fun AnimatedEntry(
    index: Int = 0,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay((index * 45).coerceAtMost(320).toLong())
        visible = true
    }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(340), label = "entryAlpha")
    val offset by animateDpAsState(
        if (visible) 0.dp else 18.dp,
        spring(stiffness = Spring.StiffnessMediumLow),
        label = "entryOffset",
    )
    Box(modifier.offset(y = offset).graphicsLayer { this.alpha = alpha }) { content() }
}

@Composable
fun ProgressRing(progress: Float, label: String, modifier: Modifier = Modifier, size: Dp = 168.dp) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), spring(), label = "ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val stroke = 14.dp.toPx()
            drawArc(
                color = Color.White.copy(alpha = 0.1f),
                startAngle = 0f, sweepAngle = 360f, useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            if (animated > 0.001f) {
                // Soft bloom behind the progress arc.
                drawArc(
                    brush = Brush.sweepGradient(listOf(Accent, Cyan, Mint, Accent)),
                    startAngle = -90f, sweepAngle = 360f * animated, useCenter = false,
                    style = Stroke(width = stroke + 9.dp.toPx(), cap = StrokeCap.Round),
                    alpha = 0.2f,
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(Accent, AccentBright, Cyan, Mint, Accent)),
                    startAngle = -90f, sweepAngle = 360f * animated, useCenter = false,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${(animated * 100).toInt()}%",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = valueColor,
            modifier = Modifier.weight(1f),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Swatch(colorString: String, label: String) {
    val parsed = remember(colorString) {
        runCatching {
            val hex = colorString.trim().trimStart('#')
            val full = when (hex.length) {
                6 -> "#FF$hex"
                8 -> "#$hex"
                else -> return@runCatching null
            }
            android.graphics.Color.parseColor(full)
        }.getOrNull()
    }
    if (parsed == null || colorString.isBlank()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(parsed))
                .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(colorString, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun OperationTree(nodes: List<OperationNode>, depth: Int = 0) {
    nodes.forEachIndexed { index, node ->
        OperationRow(node, depth, index)
    }
}

@Composable
private fun OperationRow(node: OperationNode, depth: Int, index: Int) {
    var expanded by remember { mutableStateOf(false) }
    val icon = when (node.kind) {
        OperationKind.ARCHIVE -> Icons.Filled.FolderZip
        OperationKind.ADD -> Icons.Filled.InsertDriveFile
        OperationKind.DELETE -> Icons.Filled.DeleteOutline
        OperationKind.TEXT -> Icons.Filled.TextFields
        OperationKind.XML -> Icons.Filled.MergeType
        OperationKind.DEFRAG -> Icons.Filled.DataObject
        OperationKind.OTHER -> Icons.Filled.Description
    }
    val tint = when (node.kind) {
        OperationKind.DELETE -> Rose
        OperationKind.ADD -> Mint
        OperationKind.ARCHIVE -> AccentBright
        OperationKind.TEXT -> Amber
        OperationKind.XML -> Sky
        OperationKind.DEFRAG -> Cyan
        OperationKind.OTHER -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(Modifier.padding(start = (depth * 14).dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(tint.copy(alpha = 0.08f))
                .border(1.dp, tint.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                .clickable(enabled = node.children.isNotEmpty()) { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(node.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (node.detail.isNotBlank()) {
                    Text(
                        node.detail, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (node.children.isNotEmpty()) {
                val rotation by animateFloatAsState(if (expanded) 90f else 0f, spring(), label = "chevron")
                Icon(
                    Icons.Filled.ChevronRight, contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = tint, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = rotation },
                )
            }
        }
        if (expanded) {
            Spacer(Modifier.height(4.dp))
            OperationTree(node.children, depth + 1)
        }
    }
}

fun formatDate(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(millis)

fun intensityLabel(version: com.oivpia.core.model.GameVersion): String = when (version) {
    com.oivpia.core.model.GameVersion.ANY -> "Any version"
    com.oivpia.core.model.GameVersion.LEGACY -> "Legacy (Gen8)"
    com.oivpia.core.model.GameVersion.ENHANCED -> "Enhanced (Gen9)"
}
