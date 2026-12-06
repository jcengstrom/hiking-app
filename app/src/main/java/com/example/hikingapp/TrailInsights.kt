package com.example.hikingapp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun ElevationBreakdown(profile: ElevationProfile, metric: Boolean) {
    Surface(shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            MetricGrid(listOf(
                "Elevation gain" to formatElevation(profile.gain, metric),
                "Elevation loss" to formatElevation(profile.loss, metric),
                "Min elevation" to formatElevation(profile.minimum, metric),
                "Max elevation" to formatElevation(profile.maximum, metric)))
            val color = MaterialTheme.colorScheme.onSurface
            val baseline = MaterialTheme.colorScheme.outlineVariant
            val description = "Elevation profile: ${formatElevation(profile.minimum, metric)} to ${formatElevation(profile.maximum, metric)}"
            Canvas(Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = description }) {
                val minimum = profile.minimum ?: return@Canvas
                val maximum = profile.maximum ?: minimum
                val range = (maximum - minimum).coerceAtLeast(10.0)
                val distance = profile.samples.lastOrNull()?.distance?.coerceAtLeast(1.0) ?: 1.0
                drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                val line = Path()
                var previous: ElevationSample? = null
                profile.samples.forEach { sample ->
                    val elevation = sample.meters
                    if (elevation != null) {
                        val x = (sample.distance / distance * size.width).toFloat()
                        val y = (size.height - (elevation - minimum) / range * (size.height - 8.dp.toPx()) - 4.dp.toPx()).toFloat()
                        if (previous?.meters == null || previous?.segment != sample.segment) line.moveTo(x, y) else line.lineTo(x, y)
                    }
                    previous = sample
                }
                drawPath(line, color, style = Stroke(3.dp.toPx()))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDistance(0.0, metric), style = MaterialTheme.typography.labelSmall)
                Text(formatDistance(profile.samples.lastOrNull()?.distance ?: 0.0, metric), style = MaterialTheme.typography.labelSmall)
            }
            Text("Terrain estimate · ${profile.source} via OpenTopoData${if (profile.complete) "" else " · partial coverage"}. Short climbs may be missed between samples.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MetricGrid(values: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        values.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { (label, value) -> Metric(label, value, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun HikeStatistics(hike: HikeSession, elapsed: Long, metric: Boolean) {
    Surface(shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            MetricGrid(listOf(
                "Recorded time" to "%02d:%02d:%02d".format(elapsed / 3_600_000, elapsed / 60_000 % 60, elapsed / 1000 % 60),
                "Distance covered" to (hike.distanceMeters?.let { formatDistance(it, metric) } ?: "—"),
                "Average pace" to formatPace(hike.averagePace(elapsed), metric),
                "Moving time" to formatDuration(hike.movingMillis),
                "Fastest moving pace" to formatPace(hike.fastestPace, metric),
                "Slowest moving pace" to formatPace(hike.slowestPace, metric),
                "Min elevation" to formatElevation(hike.minElevation, metric),
                "Max elevation" to formatElevation(hike.maxElevation, metric)))
            Text("Paused time is excluded. Average pace includes stops while recording. Fastest and slowest pace use moving sections lasting at least one minute.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            hike.altitudeReference?.let {
                Text("Elevation: $it. GPS elevation can vary with reception.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun DownloadControls(trail: Trail, model: TrailboundViewModel) {
    var selected by remember(trail.id) { mutableStateOf(setOf(model.mapType)) }
    var removing by remember(trail.id) { mutableStateOf<MapType?>(null) }
    val maps = MapType.entries.associateWith { model.offline.state(trail, it) ?: OfflineMapState() }
    val request = selected.filter { maps.getValue(it).canDownload }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Download maps", style = MaterialTheme.typography.titleLarge)
        Text("Select the map styles you want to use offline. Each download includes the trail and about 1 km around it.",
            style = MaterialTheme.typography.bodySmall)
        maps.forEach { (type, state) ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val checked = state.ready || state.progress != null || type in request
                    Row(Modifier.weight(1f).heightIn(min = 56.dp).toggleable(
                        value = checked, enabled = state.canDownload, role = Role.Checkbox,
                        onValueChange = { selected = if (it) selected + type else selected - type }
                    ), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, onCheckedChange = null, enabled = state.canDownload)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(type.label, style = MaterialTheme.typography.titleSmall)
                            val size = if (state.bytes > 0) " · %.1f MB".format(state.bytes / 1_000_000.0) else ""
                            Text(state.label + size, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (!state.pending && model.offline.definition(trail.id, type) != null) {
                        TrailTextButton(onClick = { removing = type }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (state.progress != null) "Cancel" else "Remove", Modifier.semantics {
                                contentDescription = if (state.progress != null) "Cancel ${type.label} download" else "Remove ${type.label} map"
                            })
                        }
                    }
                }
                state.progress?.let { LinearProgressIndicator(progress = { it / 100f }, modifier = Modifier.fillMaxWidth()) }
            }
        }
        model.offline.error?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        FilledTonalButton(onClick = { model.download(trail, request) },
            enabled = request.isNotEmpty() && !model.offline.loading && model.offline.error == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Download selected maps")
        }
    }
    removing?.let { type ->
        val downloading = maps.getValue(type).progress != null
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text(if (downloading) "Cancel ${type.label} download?" else "Remove ${type.label} map?") },
            text = { Text("You can download it again from this trail's details.") },
            confirmButton = { TrailTextButton(onClick = {
                model.offline.remove(trail.id, type)
                selected = selected - type
                removing = null
            }) { Text(if (downloading) "Cancel download" else "Remove") } },
            dismissButton = { TrailTextButton(onClick = { removing = null }) { Text("Keep map") } })
    }
}

@Composable
fun StartMapChoice(preferred: MapType, available: Set<MapType>, onDismiss: () -> Unit, onStart: (Boolean, MapType) -> Unit) {
    var selected by remember { mutableStateOf(preferred.takeIf { it in available } ?: available.first()) }
    TrailBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Choose a map", style = MaterialTheme.typography.headlineMedium)
            Text("Downloaded styles", style = MaterialTheme.typography.titleMedium)
            MapTypeSelector(selected, { selected = it }, available = available)
            Text("Use a saved area without internet, or use the online map as you explore.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { onStart(true, selected) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Start with downloaded map") }
            OutlinedButton(onClick = { onStart(false, preferred) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Start with online map") }
        }
    }
}
