package com.example.hikingapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveNavigation(model: TrailboundViewModel, onEnd: () -> Unit, onLocation: () -> Unit) {
    val active = model.active ?: return
    var settings by remember { mutableStateOf(false) }
    var confirmEnd by remember { mutableStateOf(false) }
    val map: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
            TrailMap(route = active.trail, location = model.location, mapType = model.mapType,
                onLocate = onLocation, locating = model.locating, locationError = model.locationError, recenterRequest = model.recenterRequest,
                downloadedOnly = model.downloadedMapsOnly, showWaypoints = model.showWaypoints,
                onUseStandardMap = { model.setOfflineOnly(false); model.updateMapType(MapType.STANDARD) }, modifier = Modifier.fillMaxSize())
            if (model.statistics == StatisticsDisplay.OVERLAY) {
                StatsBar(model.remaining, active.distanceMeters, model.elapsed, model.metric,
                    Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 84.dp, bottom = 40.dp).widthIn(max = 540.dp))
            }
        }
    }
    val controls: @Composable () -> Unit = {
        Surface {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (active.paused) "Paused" else model.trackingMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { settings = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Navigation settings") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = { if (active.paused) model.resumeHike() else model.pauseHike() },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(if (active.paused) "Resume" else "Pause") }
                    Button(onClick = { confirmEnd = true }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text("End Hike") }
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            if (model.statistics == StatisticsDisplay.TOP_BAR) {
                StatsBar(model.remaining, active.distanceMeters, model.elapsed, model.metric, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        MapTypeSelector(model.mapType, model::updateMapType, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        map(Modifier.weight(1f).fillMaxWidth())
                    }
                    Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) { controls() }
                }
            } else {
                MapTypeSelector(model.mapType, model::updateMapType, Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                map(Modifier.weight(1f).fillMaxWidth())
                controls()
            }
        }
    }
    if (confirmEnd) AlertDialog(onDismissRequest = { confirmEnd = false }, title = { Text("End this hike?") },
        text = { Text("Save this recording to Trips?") },
        confirmButton = { TextButton(onClick = { confirmEnd = false; onEnd() }) { Text("End & save") } },
        dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text("Keep hiking") } })
    if (settings) TrailBottomSheet(onDismiss = { settings = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Navigation settings", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.headlineMedium)
            Text("Statistics display", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleMedium)
            StatisticsDisplay.entries.forEach { display ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = model.statistics == display, role = Role.RadioButton,
                    onClick = { model.updateStatistics(display) }).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = model.statistics == display, onClick = null)
                    Text(display.label, Modifier.padding(start = 12.dp))
                }
            }
            SettingRow("Show waypoints", "Start and end of the mapped path", model.showWaypoints, model::setWaypoints)
            SettingRow("Downloaded maps only", "Use saved map tiles", model.downloadedMapsOnly, model::setOfflineOnly)
            Text("Keep the app open to record.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
