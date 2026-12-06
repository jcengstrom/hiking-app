package com.example.hikingapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(model: TrailboundViewModel, locate: () -> Unit, onOpen: (Trail) -> Unit, onTrack: () -> Unit, mapTopInset: Dp = 0.dp) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissKeyboard = { focus.clearFocus(); keyboard?.hide(); Unit }
    val searchPlace = { dismissKeyboard(); model.searchPlace() }
    var filtersOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Trail?>(null) }
    val visible = model.visibleTrails
    val status = when {
        model.error != null -> if (visible.isEmpty()) "Try another search" else "${visible.size} previously loaded trails"
        model.loading -> "Searching this area…"
        model.searchCenter == null -> "Find a trail near you"
        else -> "${visible.size} trails · ${model.searchLabel}"
    }
    val controls: @Composable (Boolean) -> Unit = { compact ->
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!compact && !model.showMap) Text("Explore", style = MaterialTheme.typography.headlineLarge)
            if (!model.showMap) TextField(value = model.query, onValueChange = { model.query = it; preview = null },
                modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, CircleShape), singleLine = true,
                shape = CircleShape,
                colors = TextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                placeholder = { Text("Search trails or places") },
                trailingIcon = { IconButton(onClick = searchPlace, enabled = !model.loading && model.query.isNotBlank()) {
                    Icon(Icons.Default.Search, "Search for this place")
                } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { searchPlace() }))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    listOf("List", "Map").forEachIndexed { index, label ->
                        SegmentedButton(selected = model.showMap == (index == 1), onClick = { dismissKeyboard(); model.showMap = index == 1 },
                            colors = if (model.showMap) SegmentedButtonDefaults.colors(inactiveContainerColor = Color.White.copy(alpha = 0.9f),
                                inactiveContentColor = Color.Black, inactiveBorderColor = Color.Black, activeBorderColor = Color.Black)
                                else SegmentedButtonDefaults.colors(),
                            shape = SegmentedButtonDefaults.itemShape(index, 2), icon = {}, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
                    }
                }
                FilledTonalButton(onClick = { dismissKeyboard(); filtersOpen = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    val count = model.filters.count
                    Text("Filters & sort${if (count > 0) " ($count)" else ""}")
                }
            }
            if (model.showMap) Surface(color = Color.White.copy(alpha = 0.9f), contentColor = Color.Black, shape = CircleShape) {
                Text(status, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
            } else Text(status, style = MaterialTheme.typography.labelMedium)
            if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            model.error?.let {
                InfoNotice(it)
                TrailTextButton(onClick = model::retrySearch) { Text("Retry trail search") }
            }
        }
    }
    if (model.showMap) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                TrailMap(trails = visible, mapType = model.mapType, location = model.location, center = model.mapCenter, zoom = model.mapZoom, focusRequest = model.mapFocusRequest,
                    onLocate = locate, locating = model.locating, recenterRequest = model.recenterRequest,
                    onSelect = { preview = it }, onViewportChanged = { center, radius, zoom -> preview = null; model.viewportChanged(center, radius, zoom) }, modifier = Modifier.fillMaxSize())
                Column(Modifier.align(Alignment.TopStart).padding(top = mapTopInset).widthIn(max = 520.dp)) {
                    controls(true)
                    val notice = model.locationError ?: if (visible.isEmpty() && model.searchCenter != null && !model.loading && model.error == null)
                        "No matching trails in this area" else null
                    notice?.let { InfoNotice(it, Modifier.padding(horizontal = 20.dp)) }
                }
                Button(onClick = onTrack, modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 88.dp, bottom = 40.dp).heightIn(min = 56.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (model.active == null) "Start tracking" else "Open recording")
                }
            }
            preview?.takeIf { candidate -> visible.any { it.id == candidate.id } }?.let { trail ->
                Surface {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(trail.name, style = MaterialTheme.typography.titleMedium)
                            Text(trail.lengthMeters?.let { "${formatDistance(it, model.metric)} · ${trail.lengthLabel.lowercase()}" } ?: trail.kind,
                                style = MaterialTheme.typography.labelSmall)
                        }
                        TrailTextButton(onClick = { onOpen(trail) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Details") }
                    }
                }
            }
        }
    } else {
        val results: @Composable ColumnScope.() -> Unit = {
            if (visible.isEmpty()) EmptyState(
                title = when { model.loading -> "Looking for trails…"; model.error != null -> "Try again"; model.searchCenter == null -> "Find your next trail"; else -> "No matching trails" },
                body = when {
                    model.loading -> "Finding trails nearby."
                    model.error != null -> "Retry the search or explore the map."
                    model.filters.downloadedOnly -> "Change filters to explore more trails."
                    model.filters.distance > 0 && model.location == null -> "Center the map on your location."
                    model.filters.count > 0 -> "Try a different filter."
                    model.searchCenter == null -> "Search a place or center the map on you."
                    else -> "Move the map to explore another area."
                }, modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                action = if (model.loading) null else if (model.filters.count > 0) "Reset filters" else "Explore map",
                onAction = { if (model.filters.count > 0) model.applyFilters(TrailFilters()) else model.showMap = true }
            ) else TrailList(visible, model, onOpen, Modifier.weight(1f))
            Attribution()
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 600.dp && maxHeight < 500.dp) Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState())) { controls(true) }
                Column(Modifier.weight(1f).fillMaxHeight(), content = results)
            } else Column(Modifier.fillMaxSize()) { controls(false); results() }
        }
    }
    if (filtersOpen) FilterSheet(model.filters, model.metric, onApply = { model.applyFilters(it); preview = null; filtersOpen = false }, onDismiss = { filtersOpen = false })
}
@Composable
fun TrailList(trails: List<Trail>, model: TrailboundViewModel, onOpen: (Trail) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        items(trails, key = { it.id }) { trail ->
            TrailCard(trail, model.location, model.metric, model.saved.any { it.id == trail.id }, { onOpen(trail) }, { model.save(trail) }, model.offline.state(trail))
        }
    }
}

@Composable
fun SavedScreen(model: TrailboundViewModel, onOpen: (Trail) -> Unit, onExplore: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Saved trails", style = MaterialTheme.typography.headlineLarge)
                if (model.saved.isNotEmpty()) Text("${model.saved.size} saved", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (model.saved.isEmpty()) item { EmptyState("Keep a trail for later", "Tap a heart while exploring to find it here.", action = "Explore trails", onAction = onExplore) }
        items(model.saved, key = { it.id }) { trail ->
            TrailCard(trail, model.location, model.metric, true, { onOpen(trail) }, { model.save(trail) }, model.offline.state(trail))
        }
        item { Attribution() }
    }
}

@Composable
fun TrailDetails(trail: Trail, model: TrailboundViewModel, onLocation: () -> Unit, onStart: () -> Unit) {
    val uri = LocalUriHandler.current
    val current = model.active
    var downloads by remember(trail.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(250.dp)) {
                    TrailMap(route = trail, mapType = model.mapType, location = model.location, onLocate = onLocation, locating = model.locating,
                        locationError = model.locationError, recenterRequest = model.recenterRequest, modifier = Modifier.fillMaxSize())
                    Button(onClick = { downloads = true }, modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 40.dp).heightIn(min = 48.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp)) {
                        Icon(painterResource(R.drawable.ic_download), null, Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (model.offline.isReady(trail)) "Downloaded maps" else "Download maps")
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(trail.name, style = MaterialTheme.typography.headlineLarge)
                    Text(trailSummary(trail))
                    Surface(shape = MaterialTheme.shapes.large) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            TrailMetrics(trail, model.location, model.metric)
                            if (trail.estimatedMinutes != null) Text(
                                "Estimated at ${if (model.metric) "3.2 km/h" else "2 mph"}${if (trail.gain != null) " + 1 hour per 600 m of climbing" else " · climbing not included"}. Stops excluded.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text("${trail.kind} · ${trail.sourceName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (trail.hasGaps) InfoNotice("Mapped sections contain gaps. Distance and elevation cover the mapped sections only.")
                    trail.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    if (trail.surface != null || trail.operator != null) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        trail.surface?.let { Metric("Surface", it, Modifier.weight(1f)) }
                        trail.operator?.let { Metric("Maintained by", it, Modifier.weight(1f)) }
                    }
                }
            }
            if (trail.canNavigate) item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Elevation", style = MaterialTheme.typography.titleLarge)
                    if (model.elevationLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    trail.elevation?.let { ElevationBreakdown(it, model.metric) }
                    model.elevationError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                        TrailTextButton(onClick = model::loadElevation) { Text("Retry elevation") }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Trailhead & waypoints", style = MaterialTheme.typography.titleLarge)
                    Text(trail.trailhead?.let { "%.5f, %.5f".format(Locale.US, it.latitude, it.longitude) } ?: "—")
                    trail.waypoints.forEach { waypoint ->
                        Text(if (waypoint.name == waypoint.kind) waypoint.name else "${waypoint.name} · ${waypoint.kind}", style = MaterialTheme.typography.bodyMedium)
                    }
                    TrailTextButton(onClick = { uri.openUri(trail.sourceUrl) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("View source on ${trail.sourceName}") }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (current != null && current.trail?.id != trail.id) Text("Finish your current hike first.", style = MaterialTheme.typography.bodySmall)
                    else if (trail.canNavigate) Text("Recording continues with the screen locked or the app in the background.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Surface {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = { model.save(trail) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text(if (model.saved.any { it.id == trail.id }) "Unsave" else "Save")
                }
                Button(onClick = onStart, enabled = trail.canNavigate && (current == null || current.trail?.id == trail.id),
                    modifier = Modifier.weight(2f).heightIn(min = 52.dp)) {
                    Text(if (current?.trail?.id == trail.id) "Open current hike" else "Start Hike")
                }
            }
        }
    }
    if (downloads) TrailBottomSheet(onDismiss = { downloads = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) { DownloadControls(trail, model) }
    }
}

@Composable
fun TripsScreen(model: TrailboundViewModel, onResume: () -> Unit, onLocation: () -> Unit, onExplore: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("Your trips", style = MaterialTheme.typography.headlineLarge) }
        model.active?.let { active ->
            item {
                Card(onClick = onResume, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (active.paused) "Current hike · Paused" else "Current hike · Recording", style = MaterialTheme.typography.labelMedium)
                        Text(active.name, style = MaterialTheme.typography.titleLarge)
                        Text("${formatDuration(model.elapsed)} · ${active.distanceMeters?.let { formatDistance(it, model.metric) } ?: "—"}")
                        Text("Open hike →", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (model.trips.isEmpty()) {
            item { EmptyState("Your hiking history", "Your finished recordings will appear here.", action = "Explore trails", onAction = onExplore) }
        } else {
            item { Text("Completed recordings", style = MaterialTheme.typography.titleLarge) }
            items(model.trips, key = { it.startedAt }) { trip ->
                Card(onClick = { selected = trip.startedAt }, shape = MaterialTheme.shapes.large, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(trip.name, style = MaterialTheme.typography.titleLarge)
                        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(trip.startedAt)), style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Metric("Duration", formatDuration(trip.elapsedMillis), Modifier.weight(1f))
                            Metric("Recorded distance", trip.distanceMeters?.let { formatDistance(it, model.metric) } ?: "—", Modifier.weight(1f))
                        }
                        Text("View recording →", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    model.trips.firstOrNull { it.startedAt == selected }?.let { trip -> TrailBottomSheet(onDismiss = { selected = null }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(trip.name, style = MaterialTheme.typography.headlineMedium)
            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(trip.startedAt)), style = MaterialTheme.typography.bodySmall)
            TrailMap(route = trip.trail, center = trip.track.firstOrNull()?.point, mapType = model.mapType, recorded = trip.recordedSegments, location = model.location,
                onLocate = onLocation, locating = model.locating, locationError = model.locationError, recenterRequest = model.recenterRequest,
                modifier = Modifier.fillMaxWidth().height(220.dp))
            Text(if (trip.trail == null) "Black: recorded path" else "Orange: planned route · Black: recorded path", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HikeStatistics(trip, trip.elapsedMillis, model.metric)
        }
    } }
}

@Composable
fun Attribution() {
    val uri = LocalUriHandler.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        TrailTextButton(onClick = { uri.openUri("https://www.openstreetmap.org/copyright") }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("© OpenStreetMap contributors", style = MaterialTheme.typography.labelSmall)
        }
        TrailTextButton(onClick = { uri.openUri(USGS_TRAILS_URL) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("USGS", style = MaterialTheme.typography.labelSmall)
        }
    }
}
