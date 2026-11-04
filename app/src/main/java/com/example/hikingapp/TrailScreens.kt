package com.example.hikingapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(model: TrailboundViewModel, locate: () -> Unit, onOpen: (Trail) -> Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissKeyboard = { focus.clearFocus(); keyboard?.hide(); Unit }
    val searchPlace = { dismissKeyboard(); model.searchPlace() }
    var filtersOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Trail?>(null) }
    val visible = model.visibleTrails
    val controls: @Composable (Boolean) -> Unit = { compact ->
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!compact) Text("Explore", style = MaterialTheme.typography.headlineLarge)
            TextField(value = model.query, onValueChange = { model.query = it; preview = null },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
                shape = CircleShape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
                ),
                placeholder = { Text("Search trails or places") },
                trailingIcon = { IconButton(onClick = searchPlace, enabled = !model.loading && model.query.isNotBlank()) {
                    Icon(Icons.Default.Search, "Search for this place")
                } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { searchPlace() }))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    listOf("List", "Map").forEachIndexed { index, label ->
                        SegmentedButton(selected = model.showMap == (index == 1), onClick = { dismissKeyboard(); model.showMap = index == 1 },
                            shape = SegmentedButtonDefaults.itemShape(index, 2), icon = {}, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
                    }
                }
                FilledTonalButton(onClick = { dismissKeyboard(); filtersOpen = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    val count = model.filters.count
                    Text("Filters & sort${if (count > 0) " ($count)" else ""}")
                }
            }
            Text(when {
                    model.error != null -> "Try another search"
                    model.loading -> "Searching this area…"
                    model.searchCenter == null -> "Find a trail near you"
                    else -> "${visible.size} trails · ${model.searchLabel}"
                }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val results: @Composable ColumnScope.() -> Unit = {
        if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        model.error?.let {
            InfoNotice(it, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            model.searchCenter?.let { center ->
                TextButton(onClick = { model.searchArea(center, model.searchLabel) }, modifier = Modifier.padding(horizontal = 20.dp).heightIn(min = 48.dp)) { Text("Retry trail search") }
            }
        }
        if (model.showMap) {
            Box(Modifier.weight(1f)) {
                TrailMap(trails = visible, location = model.location, center = model.searchCenter,
                    onLocate = locate, locating = model.locating, locationError = model.locationError, recenterRequest = model.recenterRequest,
                    onSelect = { preview = it }, onSearchArea = { preview = null; model.searchArea(it) }, modifier = Modifier.fillMaxSize())
                if (visible.isEmpty() && model.searchCenter != null && !model.loading && model.error == null && model.locationError == null) {
                    Surface(Modifier.align(Alignment.TopStart).padding(12.dp).widthIn(max = 180.dp), shape = MaterialTheme.shapes.medium) {
                        Text("No matching trails in this area", Modifier.padding(10.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            preview?.takeIf { candidate -> visible.any { it.id == candidate.id } }?.let { trail ->
                Surface(tonalElevation = 4.dp) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(trail.name, style = MaterialTheme.typography.titleMedium)
                            Text(trail.lengthMeters?.let { "${formatDistance(it, model.metric)} · ${trail.lengthLabel.lowercase()}" } ?: trail.kind,
                                style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = { onOpen(trail) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Details") }
                    }
                }
            }
        } else if (visible.isEmpty()) {
            EmptyState(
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
            )
        } else {
            TrailList(visible, model, onOpen, Modifier.weight(1f))
        }
        Attribution()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 600.dp && maxHeight < 500.dp) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(330.dp).fillMaxHeight().verticalScroll(rememberScrollState())) { controls(true) }
                Column(Modifier.weight(1f).fillMaxHeight(), content = results)
            }
        } else Column(Modifier.fillMaxSize()) { controls(false); results() }
    }
    if (filtersOpen) FilterSheet(model.filters, model.metric, onApply = { model.applyFilters(it); preview = null; filtersOpen = false }, onDismiss = { filtersOpen = false })
}

@Composable
fun TrailList(trails: List<Trail>, model: TrailboundViewModel, onOpen: (Trail) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(modifier, contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        items(trails, key = { it.id }) { trail ->
            TrailCard(trail, model.location, model.metric, model.saved.any { it.id == trail.id }, { onOpen(trail) }, { model.save(trail) })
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
            TrailCard(trail, model.location, model.metric, true, { onOpen(trail) }, { model.save(trail) })
        }
        item { Attribution() }
    }
}

@Composable
fun TrailDetails(trail: Trail, model: TrailboundViewModel, onLocation: () -> Unit, onStart: () -> Unit) {
    val uri = LocalUriHandler.current
    val current = model.active
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            item {
                TrailMap(route = trail, location = model.location, onLocate = onLocation, locating = model.locating,
                    locationError = model.locationError, recenterRequest = model.recenterRequest, modifier = Modifier.fillMaxWidth().height(250.dp))
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(trail.name, style = MaterialTheme.typography.headlineLarge)
                    Text(trailSummary(trail), color = MaterialTheme.colorScheme.primary)
                    Surface(shape = MaterialTheme.shapes.large) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            TrailMetrics(trail, model.location, model.metric)
                            if (trail.estimatedMinutes != null) Text(
                                "Estimated at ${if (model.metric) "3.2 km/h" else "2 mph"} · excludes stops and elevation",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text("${trail.kind} · OpenStreetMap", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Trailhead & waypoints", style = MaterialTheme.typography.titleLarge)
                    Text(trail.trailhead?.let { "%.5f, %.5f".format(Locale.US, it.latitude, it.longitude) } ?: "—")
                    if (trail.path.size >= 2) Text("Start and finish of the mapped path", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { uri.openUri("https://www.openstreetmap.org/${trail.id}") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("View source on OpenStreetMap") }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OfflineStatus()
                    FilledTonalButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Download map") }
                    if (current != null && current.trail.id != trail.id) Text("Finish your current hike first.", style = MaterialTheme.typography.bodySmall)
                    else if (trail.canNavigate) Text("Keep the app open to record.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Surface {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = { model.save(trail) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text(if (model.saved.any { it.id == trail.id }) "Unsave" else "Save")
                }
                Button(onClick = onStart, enabled = trail.canNavigate && (current == null || current.trail.id == trail.id),
                    modifier = Modifier.weight(2f).heightIn(min = 52.dp)) {
                    Text(if (current?.trail?.id == trail.id) "Open current hike" else "Start Hike")
                }
            }
        }
    }
}

@Composable
fun TripsScreen(model: TrailboundViewModel, onResume: () -> Unit, onExplore: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("Your trips", style = MaterialTheme.typography.headlineLarge) }
        model.active?.let { active ->
            item {
                Card(onClick = onResume, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (active.paused) "Current hike · Paused" else "Current hike · Recording", style = MaterialTheme.typography.labelMedium)
                        Text(active.trail.name, style = MaterialTheme.typography.titleLarge)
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
                Card(shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(trip.trail.name, style = MaterialTheme.typography.titleLarge)
                        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(trip.startedAt)), style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Metric("Duration", formatDuration(trip.elapsedMillis), Modifier.weight(1f))
                            Metric("Recorded distance", trip.distanceMeters?.let { formatDistance(it, model.metric) } ?: "—", Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Attribution() {
    val uri = LocalUriHandler.current
    TextButton(onClick = { uri.openUri("https://www.openstreetmap.org/copyright") }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text("© OpenStreetMap contributors", style = MaterialTheme.typography.labelSmall)
    }
}
