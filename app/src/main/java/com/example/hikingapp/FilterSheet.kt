package com.example.hikingapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(current: TrailFilters, metric: Boolean, onApply: (TrailFilters) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(current) }
    var more by remember { mutableStateOf(current.routeType != null) }
    var sortMenu by remember { mutableStateOf(false) }
    val lengths = if (!metric) listOf("Any", "Under 2 mi", "2–5 mi", "5–10 mi", "10+ mi")
        else listOf("Any", "Under 3.2 km", "3.2–8.0 km", "8.0–16.1 km", "16.1+ km")
    val distances = listOf("Any") + listOf(5.0, 10.0, 25.0, 50.0).map { "Within ${formatDistance(it * 1609.344, metric)}" }
    TrailBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxHeight(0.9f).padding(horizontal = 20.dp)) {
            Text("Filters & sort", Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.headlineMedium)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    Text("Sort by", style = MaterialTheme.typography.titleMedium)
                    Box {
                        TrailOutlinedButton(onClick = { sortMenu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(draft.sort.label, Modifier.weight(1f)); Text("▾")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            TrailSort.entries.forEach { sort ->
                                DropdownMenuItem(text = { Text(sort.label) }, onClick = { draft = draft.copy(sort = sort); sortMenu = false })
                            }
                        }
                    }
                }
                Column {
                    Text("Difficulty", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf<Difficulty?>(null) + Difficulty.entries).forEach { value ->
                            FilterChip(draft.difficulty == value, { draft = draft.copy(difficulty = value) },
                                label = { Text(value?.label ?: "Any") }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                FilterSlider("Trail length", draft.length, lengths) { draft = draft.copy(length = it) }
                SettingRow("Show short paths", "Include mapped paths under ${if (metric) "${SHORT_PATH_METERS.toInt()} m" else "¼ mi"}",
                    draft.showShortPaths, { draft = draft.copy(showShortPaths = it) })
                FilterSlider("Distance from me", draft.distance, distances) { draft = draft.copy(distance = it) }
                SettingRow("Downloaded only", "Show trails with a verified offline map", draft.downloadedOnly, { draft = draft.copy(downloadedOnly = it) })
                TrailTextButton(onClick = { more = !more }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (more) "Fewer filters ▴" else "More filters ▾") }
                if (more) {
                    Column {
                        Text("Route type", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf<RouteType?>(null) + RouteType.entries).forEach { value ->
                                FilterChip(draft.routeType == value, { draft = draft.copy(routeType = value) },
                                    label = { Text(value?.label ?: "Any") }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TrailOutlinedButton(onClick = { draft = TrailFilters() }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Reset all") }
                Button(onClick = { onApply(draft) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Apply") }
            }
        }
    }
}

@Composable
private fun FilterSlider(title: String, selected: Int, choices: List<String>, onSelect: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(choices[selected], style = MaterialTheme.typography.labelLarge)
        }
        Slider(value = selected.toFloat(), onValueChange = { onSelect(it.roundToInt()) }, valueRange = 0f..4f, steps = 3,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.onSurface, inactiveTickColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = title; stateDescription = choices[selected] })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(choices.first(), style = MaterialTheme.typography.labelSmall)
            Text(choices.last(), style = MaterialTheme.typography.labelSmall)
        }
    }
}
