package com.example.hikingapp

import android.graphics.RectF
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon
import kotlin.math.roundToInt

@Composable
fun TrailMap(
    modifier: Modifier = Modifier,
    mapType: MapType = MapType.STANDARD,
    trails: List<Trail> = emptyList(),
    location: Coordinates? = null,
    heading: Float? = null,
    center: Coordinates? = null,
    zoom: Double = 12.5,
    focusRequest: Int = 0,
    onLocate: () -> Unit = {},
    locating: Boolean = false,
    locationError: String? = null,
    recenterRequest: Int = 0,
    route: Trail? = null,
    onSelect: (Trail) -> Unit = {},
    onViewportChanged: ((Coordinates, Double, Double) -> Unit)? = null,
    downloadedOnly: Boolean = false,
    offlineRegion: OfflineTilePyramidRegionDefinition? = null,
    recorded: List<List<Coordinates>> = emptyList(),
    showWaypoints: Boolean = true,
    navigating: Boolean = false,
    metric: Boolean = false,
) {
    var retry by remember { mutableIntStateOf(0) }
    val selectedType = mapType
    key(retry, downloadedOnly) {
        val context = LocalContext.current
        val pinRadius = with(LocalDensity.current) { 24.dp.toPx() }
        val arrowSize = with(LocalDensity.current) { 40.dp.roundToPx() }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val currentTrails by rememberUpdatedState(trails)
        val select by rememberUpdatedState(onSelect)
        val search by rememberUpdatedState(onViewportChanged)
        var map by remember { mutableStateOf<MapLibreMap?>(null) }
        var loadedStyle by remember { mutableStateOf<Style?>(null) }
        var failed by remember { mutableStateOf(false) }
        var handledRecenter by remember { mutableIntStateOf(recenterRequest) }
        var moved by remember { mutableStateOf(false) }
        var cameraRevision by remember { mutableIntStateOf(0) }
        var viewport by remember { mutableStateOf<Triple<Coordinates, Double, Double>?>(null) }
        val mapView = remember {
            MapLibre.getInstance(context)
            MapView(context).apply {
                onCreate(null)
                addOnDidFailLoadingMapListener { failed = true }
                getMapAsync { controller ->
                    val focus = route?.coordinates ?: center ?: location
                    controller.moveCamera(CameraUpdateFactory.newLatLngZoom(
                        LatLng(focus?.latitude ?: 20.0, focus?.longitude ?: 0.0), if (focus == null) 1.5 else zoom
                    ))
                    MapLibre.setConnected(if (downloadedOnly) false else null)
                    controller.addOnMapClickListener { point ->
                        val tap = controller.projection.toScreenLocation(point)
                        val ids = controller.queryRenderedFeatures(RectF(tap.x - pinRadius, tap.y - pinRadius, tap.x + pinRadius, tap.y + pinRadius), "trail-pins", "trail-lines")
                            .map { it.getStringProperty("id") }
                        val trail = currentTrails.filter { it.id in ids }.minByOrNull { it.coordinates.distanceTo(Coordinates(point.latitude, point.longitude)) }
                        if (trail != null) select(trail)
                        trail != null
                    }
                    controller.addOnCameraMoveStartedListener { reason ->
                        viewport = null
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) moved = true
                    }
                    controller.addOnCameraMoveListener { cameraRevision++ }
                    controller.addOnCameraIdleListener {
                        if (moved) controller.cameraPosition.target?.let { target ->
                            val point = Coordinates(target.latitude, target.longitude)
                            val bounds = controller.projection.visibleRegion.latLngBounds
                            val radius = point.distanceTo(Coordinates(bounds.latitudeNorth, bounds.longitudeEast))
                            viewport = Triple(point, radius, controller.cameraPosition.zoom)
                        }
                        moved = false
                    }
                    map = controller
                }
            }
        }
        DisposableEffect(map, selectedType) {
            var current = true
            loadedStyle = null
            failed = false
            map?.setStyle(selectedType.mapStyle()) { style ->
                if (current) {
                    listOf("trails", "trail-paths", "my-location", "route", "waypoints", "recorded", "coverage", "outside").forEach { style.addSource(GeoJsonSource(it)) }
                    style.addLayer(FillLayer("outside-fill", "outside").withProperties(fillColor("#000000"), fillOpacity(0.65f)))
                    style.addLayer(LineLayer("coverage-outline", "coverage").withProperties(lineColor("#FFFFFF"), lineWidth(5f)))
                    style.addLayer(LineLayer("coverage-border", "coverage").withProperties(
                        lineColor("#FC4F00"), lineWidth(3f)))
                    style.addLayer(LineLayer("trail-lines", "trail-paths").withProperties(
                        lineColor("#FC4F00"), lineWidth(3f)
                    ))
                    style.addLayer(LineLayer("route-line", "route").withProperties(
                        lineColor("#FC4F00"), lineWidth(6f), lineCap("round"), lineJoin("round")
                    ))
                    style.addLayer(LineLayer("recorded-outline", "recorded").withProperties(
                        lineColor("#FFFFFF"), lineWidth(6f), lineCap("round"), lineJoin("round")
                    ))
                    style.addLayer(LineLayer("recorded-line", "recorded").withProperties(
                        lineColor("#000000"), lineWidth(4f), lineCap("round"), lineJoin("round")
                    ))
                    style.addLayer(CircleLayer("trail-pins", "trails").withProperties(
                        circleColor("#FC4F00"), circleRadius(8f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)
                    ))
                    style.addLayer(CircleLayer("route-waypoints", "waypoints").withProperties(
                        circleColor("#FC4F00"), circleRadius(6f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)
                    ))
                    style.addLayer(CircleLayer("location-dot", "my-location").withFilter(Expression.not(Expression.has("bearing"))).withProperties(
                        circleColor("#FC4F00"), circleRadius(8f), circleStrokeColor("#000000"), circleStrokeWidth(3f)
                    ))
                    loadedStyle = style
                    failed = false
                }
            }
            onDispose { current = false }
        }
        DisposableEffect(map, offlineRegion, downloadedOnly) {
            map?.setMinZoomPreference(if (downloadedOnly) offlineRegion?.minZoom ?: 0.0 else 0.0)
            map?.setMaxZoomPreference(if (downloadedOnly) (offlineRegion?.maxZoom ?: 16.0) + 3 else 22.0)
            onDispose { }
        }
        DisposableEffect(mapView, lifecycle) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> mapView.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
            onDispose {
                lifecycle.removeObserver(observer)
                mapView.onPause()
                mapView.onStop()
                mapView.onDestroy()
                MapLibre.setConnected(null)
            }
        }
        LaunchedEffect(viewport) {
            val area = viewport ?: return@LaunchedEffect
            delay(500)
            search?.invoke(area.first, area.second, area.third)
        }
        LaunchedEffect(loadedStyle, trails, location, heading, route, showWaypoints, recorded) {
            val style = loadedStyle ?: return@LaunchedEffect
            fun update(id: String, features: List<Feature>) {
                style.getSourceAs<GeoJsonSource>(id)?.setGeoJson(FeatureCollection.fromFeatures(features))
            }
            update("trails", trails.map { trail ->
                Feature.fromGeometry(Point.fromLngLat(trail.longitude, trail.latitude)).apply { addStringProperty("id", trail.id) }
            })
            update("my-location", listOfNotNull(location?.let {
                Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)).apply { heading?.let { bearing -> addNumberProperty("bearing", bearing) } }
            }))
            fun lines(segments: List<List<Coordinates>>) = segments.filter { it.size >= 2 }.map { path ->
                Feature.fromGeometry(LineString.fromLngLats(path.map { Point.fromLngLat(it.longitude, it.latitude) }))
            }
            update("trail-paths", trails.flatMap { trail -> lines(trail.segments).onEach { it.addStringProperty("id", trail.id) } })
            update("route", lines(route?.segments.orEmpty()))
            update("recorded", lines(recorded))
            val endpoints = route?.segments.orEmpty().flatMap { listOf(it.first(), it.last()) }
            update("waypoints", if (showWaypoints) (endpoints + route?.waypoints.orEmpty().map { it.point }).distinct().map {
                Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude))
            } else emptyList())
        }
        LaunchedEffect(loadedStyle, offlineRegion, downloadedOnly) {
            val style = loadedStyle ?: return@LaunchedEffect
            val bounds = offlineRegion?.bounds
            val border = bounds?.let { listOf(Point.fromLngLat(it.longitudeWest, it.latitudeSouth),
                Point.fromLngLat(it.longitudeEast, it.latitudeSouth), Point.fromLngLat(it.longitudeEast, it.latitudeNorth),
                Point.fromLngLat(it.longitudeWest, it.latitudeNorth), Point.fromLngLat(it.longitudeWest, it.latitudeSouth)) }
            style.getSourceAs<GeoJsonSource>("coverage")?.setGeoJson(FeatureCollection.fromFeatures(
                listOfNotNull(border?.let { Feature.fromGeometry(LineString.fromLngLats(it)) })))
            val world = listOf(Point.fromLngLat(-180.0, -85.0), Point.fromLngLat(180.0, -85.0), Point.fromLngLat(180.0, 85.0),
                Point.fromLngLat(-180.0, 85.0), Point.fromLngLat(-180.0, -85.0))
            style.getSourceAs<GeoJsonSource>("outside")?.setGeoJson(FeatureCollection.fromFeatures(
                if (downloadedOnly && border != null) listOf(Feature.fromGeometry(Polygon.fromLngLats(listOf(world, border.reversed())))) else emptyList()))
        }
        LaunchedEffect(map, focusRequest, route?.id, recenterRequest, location != null) {
            val controller = map ?: return@LaunchedEffect
            val path = route?.points.orEmpty().ifEmpty { if (navigating) emptyList() else recorded.flatten() }
            val savedBounds = offlineRegion?.bounds
            if (recenterRequest != handledRecenter && location != null) {
                val target = LatLng(location.latitude, location.longitude)
                val update = if (controller.cameraPosition.zoom < 3.0) CameraUpdateFactory.newLatLngZoom(target, 14.0)
                    else CameraUpdateFactory.newLatLng(target)
                controller.animateCamera(update, 500)
                handledRecenter = recenterRequest
            } else if (downloadedOnly && savedBounds != null) {
                controller.moveCamera(CameraUpdateFactory.newLatLngBounds(savedBounds, 70))
            } else if (path.distinct().size >= 2) {
                val bounds = LatLngBounds.Builder().includes(path.map { LatLng(it.latitude, it.longitude) }).build()
                controller.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 90))
            } else {
                val focus = route?.coordinates ?: center ?: location
                focus?.let { controller.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), zoom)) }
            }
            moved = false
        }
        val arrowPosition = remember(map, location, cameraRevision) {
            location?.let { map?.projection?.toScreenLocation(LatLng(it.latitude, it.longitude)) }
        }
        Box(modifier.clipToBounds()) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
            if (heading != null && arrowPosition != null && loadedStyle != null) {
                Icon(painterResource(R.drawable.ic_navigation_arrow), "Direction of travel", tint = Color.Unspecified,
                    modifier = Modifier.offset { IntOffset(arrowPosition.x.toInt() - arrowSize / 2, arrowPosition.y.toInt() - arrowSize / 2) }
                        .size(40.dp).graphicsLayer { rotationZ = heading - (map?.cameraPosition?.bearing?.toFloat() ?: 0f) })
            }
            CenterLocationButton(onLocate, locating,
                Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 40.dp))
            if (selectedType != MapType.STANDARD) {
                Surface(Modifier.align(Alignment.BottomEnd).padding(6.dp), color = Color.White.copy(alpha = 0.9f), contentColor = Color.Black,
                    shape = MaterialTheme.shapes.small) {
                    Text(if (selectedType == MapType.TOPOGRAPHIC) "USGS · U.S. topography" else "USGS / USDA · U.S. imagery",
                        Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            if (navigating) {
                Surface(Modifier.align(Alignment.TopStart).padding(12.dp), shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${if (downloadedOnly) "Downloaded" else "Online"} · ${selectedType.label}", style = MaterialTheme.typography.labelMedium)
                        offlineRegion?.bounds?.let { bounds ->
                            val inside = location?.let { bounds.contains(LatLng(it.latitude, it.longitude)) }
                            val edge = location?.let { point -> listOf(Coordinates(bounds.latitudeNorth, point.longitude),
                                Coordinates(bounds.latitudeSouth, point.longitude), Coordinates(point.latitude, bounds.longitudeWest),
                                Coordinates(point.latitude, bounds.longitudeEast)).minOf { point.distanceTo(it) } }
                            Text(when {
                                inside == null -> "Border: saved area"
                                !inside -> "Outside downloaded area"
                                else -> {
                                    val distance = if (edge!! < 1000) "${(edge * if (metric) 1.0 else 3.28084).roundToInt()} ${if (metric) "m" else "ft"}" else formatDistance(edge, metric)
                                    "${if (edge < 150) "Near map edge" else "Inside saved area"} · $distance to edge"
                                }
                            }, style = MaterialTheme.typography.labelSmall)
                            if (inside != null) Text("Border: saved area", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            if (loadedStyle == null || failed) {
                Surface(Modifier.align(Alignment.Center).padding(20.dp), shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (failed) {
                            Text(if (downloadedOnly) "Couldn't open downloaded map" else "Check your connection", style = MaterialTheme.typography.titleMedium)
                            TrailTextButton(onClick = { retry++ }) { Text("Retry map") }
                        } else {
                            CircularProgressIndicator(Modifier.size(28.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("Loading map…")
                        }
                    }
                }
            }
            locationError?.let { InfoNotice(it, Modifier.align(Alignment.TopCenter).padding(12.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CenterLocationButton(onClick: () -> Unit, loading: Boolean, modifier: Modifier = Modifier) {
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shadowElevation = 4.dp) {
        TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text("Center on my location") } }, state = rememberTooltipState()) {
            IconButton(onClick = onClick, enabled = !loading, modifier = Modifier.size(56.dp).semantics {
                contentDescription = if (loading) "Finding your location" else "Center on my location"
            }) {
                if (loading) CircularProgressIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                else Icon(painterResource(R.drawable.ic_my_location), contentDescription = null,
                    modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
