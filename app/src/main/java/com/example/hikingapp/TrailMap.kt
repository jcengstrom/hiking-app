package com.example.hikingapp

import android.graphics.RectF
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

@Composable
fun TrailMap(
    modifier: Modifier = Modifier,
    trails: List<Trail> = emptyList(),
    location: Coordinates? = null,
    center: Coordinates? = null,
    onLocate: () -> Unit = {},
    locating: Boolean = false,
    locationError: String? = null,
    recenterRequest: Int = 0,
    route: Trail? = null,
    onSelect: (Trail) -> Unit = {},
    onSearchArea: ((Coordinates) -> Unit)? = null,
    mapType: MapType = MapType.STANDARD,
    downloadedOnly: Boolean = false,
    showWaypoints: Boolean = true,
    onUseStandardMap: () -> Unit = {}
) {
    if (downloadedOnly || mapType != MapType.STANDARD) {
        Box(modifier) {
            RouteThumbnail(route, Modifier.fillMaxSize())
            Surface(Modifier.align(Alignment.TopCenter).padding(16.dp), shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Route outline", style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton(onClick = onUseStandardMap, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (downloadedOnly) "Use online map" else "Use Standard map")
                    }
                }
            }
        }
        return
    }
    var retry by remember { mutableIntStateOf(0) }
    key(retry) {
        val context = LocalContext.current
        val pinRadius = with(LocalDensity.current) { 24.dp.toPx() }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val currentTrails by rememberUpdatedState(trails)
        val select by rememberUpdatedState(onSelect)
        val search by rememberUpdatedState(onSearchArea)
        var map by remember { mutableStateOf<MapLibreMap?>(null) }
        var failed by remember { mutableStateOf(false) }
        var handledRecenter by remember { mutableIntStateOf(recenterRequest) }
        var moved by remember { mutableStateOf(false) }
        val mapView = remember {
            MapLibre.getInstance(context)
            MapView(context).apply {
                onCreate(null)
                addOnDidFailLoadingMapListener { failed = true }
                getMapAsync { controller ->
                    val focus = route?.coordinates ?: center ?: location
                    controller.moveCamera(CameraUpdateFactory.newLatLngZoom(
                        LatLng(focus?.latitude ?: 20.0, focus?.longitude ?: 0.0), if (focus == null) 1.5 else 12.0
                    ))
                    controller.setStyle("https://tiles.openfreemap.org/styles/liberty") { style ->
                        listOf("trails", "my-location", "route", "waypoints").forEach { style.addSource(GeoJsonSource(it)) }
                        style.addLayer(LineLayer("route-line", "route").withProperties(
                            lineColor("#165C3B"), lineWidth(6f), lineCap("round"), lineJoin("round")
                        ))
                        style.addLayer(CircleLayer("trail-pins", "trails").withProperties(
                            circleColor("#165C3B"), circleRadius(8f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)
                        ))
                        style.addLayer(CircleLayer("route-waypoints", "waypoints").withProperties(
                            circleColor("#FFFFFF"), circleRadius(6f), circleStrokeColor("#165C3B"), circleStrokeWidth(3f)
                        ))
                        style.addLayer(CircleLayer("location-dot", "my-location").withProperties(
                            circleColor("#151D18"), circleRadius(8f), circleStrokeColor("#FFFFFF"), circleStrokeWidth(3f)
                        ))
                        controller.addOnMapClickListener { point ->
                            val tap = controller.projection.toScreenLocation(point)
                            val ids = controller.queryRenderedFeatures(RectF(tap.x - pinRadius, tap.y - pinRadius, tap.x + pinRadius, tap.y + pinRadius), "trail-pins")
                                .map { it.getStringProperty("id") }
                            val trail = currentTrails.filter { it.id in ids }.minByOrNull { it.coordinates.distanceTo(Coordinates(point.latitude, point.longitude)) }
                            if (trail != null) select(trail)
                            trail != null
                        }
                        controller.addOnCameraMoveStartedListener { reason ->
                            if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) moved = true
                        }
                        failed = false
                        map = controller
                    }
                }
            }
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
            onDispose {
                lifecycle.removeObserver(observer)
                mapView.onPause()
                mapView.onStop()
                mapView.onDestroy()
            }
        }
        LaunchedEffect(map, trails, location, route, showWaypoints) {
            val controller = map ?: return@LaunchedEffect
            fun update(id: String, features: List<Feature>) {
                controller.style?.getSourceAs<GeoJsonSource>(id)?.setGeoJson(FeatureCollection.fromFeatures(features))
            }
            update("trails", trails.map { trail ->
                Feature.fromGeometry(Point.fromLngLat(trail.longitude, trail.latitude)).apply { addStringProperty("id", trail.id) }
            })
            update("my-location", listOfNotNull(location?.let { Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude)) }))
            val path = route?.path.orEmpty()
            update("route", if (path.size < 2) emptyList() else listOf(Feature.fromGeometry(LineString.fromLngLats(path.map { Point.fromLngLat(it.longitude, it.latitude) }))))
            update("waypoints", if (showWaypoints && path.size >= 2) listOf(path.first(), path.last()).map {
                Feature.fromGeometry(Point.fromLngLat(it.longitude, it.latitude))
            } else emptyList())
        }
        LaunchedEffect(map, center, route?.id, recenterRequest) {
            val controller = map ?: return@LaunchedEffect
            val path = route?.path.orEmpty()
            if (recenterRequest != handledRecenter && location != null) {
                val target = LatLng(location.latitude, location.longitude)
                val update = if (controller.cameraPosition.zoom < 3.0) CameraUpdateFactory.newLatLngZoom(target, 14.0)
                    else CameraUpdateFactory.newLatLng(target)
                controller.animateCamera(update, 500)
                handledRecenter = recenterRequest
            } else if (route?.canNavigate == true) {
                val bounds = LatLngBounds.Builder().includes(path.map { LatLng(it.latitude, it.longitude) }).build()
                controller.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, 90))
            } else {
                val focus = route?.coordinates ?: center ?: location
                focus?.let { controller.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.latitude, it.longitude), 12.5)) }
            }
            moved = false
        }
        Box(modifier) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
            CenterLocationButton(onLocate, locating,
                Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 40.dp))
            if (moved && search != null) {
                FilledTonalButton(onClick = {
                    map?.cameraPosition?.target?.let { search?.invoke(Coordinates(it.latitude, it.longitude)) }
                    moved = false
                }, modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 84.dp, bottom = 40.dp).heightIn(min = 48.dp)) {
                    Text("Search this area")
                }
            }
            if (map == null || failed) {
                Surface(Modifier.align(Alignment.Center).padding(20.dp), shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (failed) {
                            Text("Check your connection", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { retry++ }) { Text("Retry map") }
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
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
        TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text("Center on my location") } }, state = rememberTooltipState()) {
            IconButton(onClick = onClick, enabled = !loading, modifier = Modifier.size(56.dp).semantics {
                contentDescription = if (loading) "Finding your location" else "Center on my location"
            }) {
                if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else Icon(painterResource(R.drawable.ic_my_location), contentDescription = null,
                    modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
