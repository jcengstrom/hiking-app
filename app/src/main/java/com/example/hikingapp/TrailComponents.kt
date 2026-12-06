package com.example.hikingapp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun TrailTextButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    TextButton(onClick, modifier, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), content = content)
}

@Composable
fun TrailOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    OutlinedButton(onClick, modifier, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface), content = content)
}

@Composable
fun RouteThumbnail(trail: Trail?, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    val segments = trail?.segments.orEmpty()
    val path = segments.flatten()
    Box(modifier.background(MaterialTheme.colorScheme.onSurface), contentAlignment = Alignment.Center) {
        if (path.size >= 2) {
            Canvas(Modifier.fillMaxSize().padding(20.dp)) {
                val minX = path.minOf { it.longitude }
                val minY = path.minOf { it.latitude }
                val width = (path.maxOf { it.longitude } - minX).coerceAtLeast(0.00001)
                val height = (path.maxOf { it.latitude } - minY).coerceAtLeast(0.00001)
                val scale = minOf(size.width / width, size.height / height)
                fun position(point: Coordinates) = Offset(
                    ((point.longitude - minX) * scale + (size.width - width * scale) / 2).toFloat(),
                    (size.height - ((point.latitude - minY) * scale + (size.height - height * scale) / 2)).toFloat()
                )
                val line = Path()
                segments.forEach { segment ->
                    segment.forEachIndexed { index, point ->
                        val offset = position(point)
                        if (index == 0) line.moveTo(offset.x, offset.y) else line.lineTo(offset.x, offset.y)
                    }
                }
                drawPath(line, color, style = Stroke(width = 4.dp.toPx()))
                drawCircle(color, 5.dp.toPx(), position(path.first()))
            }
        } else {
            Icon(Icons.Default.Place, null, Modifier.size(30.dp), tint = color)
        }
    }
}

@Composable
fun OfflineStatus(state: OfflineMapState?, modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Text(state?.label ?: "Online map", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun SaveButton(trail: Trail, saved: Boolean, onClick: () -> Unit) {
    IconToggleButton(checked = saved, onCheckedChange = { onClick() }, modifier = Modifier.size(48.dp)) {
        Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if (saved) "Remove ${trail.name} from saved" else "Save ${trail.name}", tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun TrailCard(trail: Trail, location: Coordinates?, metric: Boolean, saved: Boolean, onOpen: () -> Unit, onSave: () -> Unit, offline: OfflineMapState? = null) {
    Card(onClick = onOpen, shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                RouteThumbnail(trail, Modifier.size(72.dp).clip(MaterialTheme.shapes.medium))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(trail.name, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(trailSummary(trail),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SaveButton(trail, saved, onSave)
            }
            TrailMetrics(trail, location, metric)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                OfflineStatus(offline)
                Text("View details  →", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun TrailMetrics(trail: Trail, location: Coordinates?, metric: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric(trail.lengthLabel, trail.lengthMeters?.let { formatDistance(it, metric) } ?: "—", Modifier.weight(1f))
            Metric("Elevation gain", formatElevation(trail.gain, metric), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric("Estimated time", trail.estimatedMinutes?.let { "~${formatDuration(it * 60_000L)}" } ?: "—", Modifier.weight(1f))
            Metric("Distance from me", location?.let {
                formatDistance(trail.distanceFrom(it), metric)
            } ?: "—", Modifier.weight(1f))
        }
    }
}

@Composable
fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun InfoNotice(text: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
        Text(text, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.onSurface) {
            Icon(Icons.Default.Place, null, Modifier.padding(20.dp).size(28.dp), tint = MaterialTheme.colorScheme.surface)
        }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) Button(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) { Text(action) }
    }
}

@Composable
fun SettingRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    ListItem(
        modifier = Modifier.heightIn(min = 64.dp).toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        headlineContent = { Text(title) }, supportingContent = { Text(description) },
        trailingContent = { Switch(checked, onCheckedChange = null, enabled = enabled) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailBottomSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    key(light) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            properties = ModalBottomSheetProperties(isAppearanceLightStatusBars = light, isAppearanceLightNavigationBars = light),
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapTypeSelector(selected: MapType, onSelect: (MapType) -> Unit, modifier: Modifier = Modifier, available: Set<MapType> = MapType.entries.toSet()) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        MapType.entries.forEachIndexed { index, type ->
            SegmentedButton(selected = type == selected, onClick = { onSelect(type) }, enabled = type in available,
                shape = SegmentedButtonDefaults.itemShape(index, MapType.entries.size), icon = {}, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(type.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
fun StatsBar(remaining: Double?, completed: Double?, elapsed: Long, metric: Boolean, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("Remaining", remaining?.let { formatDistance(it, metric) } ?: "—", Modifier.weight(1f))
            Metric("Completed", completed?.let { formatDistance(it, metric) } ?: "—", Modifier.weight(1f))
            Metric("Elapsed", "%02d:%02d:%02d".format(elapsed / 3_600_000, elapsed / 60_000 % 60, elapsed / 1000 % 60), Modifier.weight(1f))
        }
    }
}

fun trailSummary(trail: Trail): String = listOfNotNull(trail.difficulty?.label, trail.resolvedRouteType?.label)
    .joinToString(" · ").ifEmpty { trail.kind }
