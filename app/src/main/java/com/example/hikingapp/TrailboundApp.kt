package com.example.hikingapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.hikingapp.ui.theme.HikingAppTheme

private data class HikeStart(val trail: Trail?, val areaId: String?, val downloaded: Boolean, val type: MapType)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailboundApp(model: TrailboundViewModel = viewModel(), recordingRequest: Int = 0) {
    val context = LocalContext.current
    val view = LocalView.current
    val online = rememberOnline()
    var tab by rememberSaveable { mutableStateOf("Explore") }
    var screen by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(false) }
    var pendingStart by remember { mutableStateOf<HikeStart?>(null) }
    var choiceTrail by remember { mutableStateOf<Trail?>(null) }
    var choiceArea by remember { mutableStateOf<Trail?>(null) }
    val mapExplore = screen == null && tab == "Explore" && model.showMap
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val beginHike: (HikeStart) -> Unit = { request ->
        model.setOfflineOnly(request.downloaded)
        model.updateMapType(request.type)
        if (model.startHike(request.trail, request.areaId)) {
            screen = "Navigation"
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val request = pendingStart
        pendingStart = null
        if (hasLocationPermission(context)) {
            if (request != null) beginHike(request) else model.locate(searchNearby = screen == null && tab == "Explore")
        } else model.permissionDenied()
    }
    val locate: () -> Unit = {
        if (hasLocationPermission(context)) model.locate(searchNearby = screen == null && tab == "Explore")
        else permissions.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }
    val openTrail: (Trail) -> Unit = { model.openTrail(it); screen = "Details" }
    val openHike: () -> Unit = { screen = "Navigation" }
    val start: (HikeStart) -> Unit = { request ->
        if (hasLocationPermission(context)) beginHike(request)
        else {
            pendingStart = request
            permissions.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }
    val requestHike: (Trail?) -> Unit = { trail ->
        if (model.active != null) openHike()
        else {
            val area = trail ?: model.offline.areaAt(model.location)
            if (model.offline.availableTypes(area).isNotEmpty()) {
                choiceTrail = trail
                choiceArea = area
            } else start(HikeStart(trail, area?.id, false, model.mapType))
        }
    }
    val back: () -> Unit = {
        screen = if (screen == "Navigation" && model.detailTrail != null) "Details" else null
    }
    BackHandler(screen != null, back)
    SideEffect {
        WindowCompat.getInsetsController((context as ComponentActivity).window, view).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = !model.dark
        }
    }
    LaunchedEffect(Unit) {
        if (model.searchCenter == null && hasLocationPermission(context)) model.locate()
    }
    LaunchedEffect(screen, model.detailTrail, model.active) {
        if (screen == "Details" && model.detailTrail == null || screen == "Navigation" && model.active == null) screen = null
    }
    LaunchedEffect(recordingRequest) {
        if (recordingRequest > 0 && model.active != null) screen = "Navigation"
    }
    HikingAppTheme(model.dark) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(title = { Text(when (screen) { "Navigation" -> "On the trail"; "Details" -> "Trail details"; else -> "Trailbound" }, style = MaterialTheme.typography.titleLarge) },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = if (mapExplore) Color.Transparent else MaterialTheme.colorScheme.primary,
                            titleContentColor = Color.Black, navigationIconContentColor = Color.Black,
                            actionIconContentColor = Color.Black),
                        navigationIcon = { if (screen != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                        actions = { IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") } })
                    if (!online) InfoNotice("Offline", Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                    model.active?.takeIf { screen != "Navigation" }?.let { hike ->
                        Surface(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), shape = MaterialTheme.shapes.medium,
                            color = Color.White, contentColor = Color.Black, onClick = openHike) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (hike.paused) "Hike paused" else "Hike in progress", style = MaterialTheme.typography.labelSmall)
                                    Text(hike.name, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                                }
                                Text("Open hike →", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (screen != "Navigation") Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).navigationBarsPadding(), contentAlignment = Alignment.Center) {
                    Surface(Modifier.widthIn(max = 560.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                        NavigationBar(modifier = Modifier.height(64.dp), containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, windowInsets = WindowInsets(0, 0, 0, 0)) {
                            listOf("Explore" to Icons.Default.Search, "Saved" to Icons.Default.FavoriteBorder, "Trips" to Icons.Default.DateRange).forEach { (title, icon) ->
                                NavigationBarItem(selected = tab == title, onClick = { tab = title; screen = null },
                                    icon = { Icon(icon, null) }, label = { Text(title) })
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(top = if (mapExplore) 0.dp else padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = if (screen == "Navigation" || mapExplore) 1400.dp else 800.dp).fillMaxSize()) {
                    when {
                        screen == "Navigation" && model.active != null -> ActiveNavigation(model,
                            onEnd = { model.endHike(); screen = null; tab = "Trips" }, onLocation = locate, showEndPrompt = !settings)
                        screen == "Details" && model.detailTrail != null -> TrailDetails(model.detailTrail!!, model, locate) {
                            requestHike(model.detailTrail)
                        }
                        tab == "Saved" -> SavedScreen(model, openTrail) { tab = "Explore"; screen = null }
                        tab == "Trips" -> TripsScreen(model, openHike, locate) { tab = "Explore"; screen = null }
                        else -> ExploreScreen(model, locate, openTrail, { requestHike(null) }, if (mapExplore) padding.calculateTopPadding() else 0.dp)
                    }
                }
            }
        }
        choiceArea?.let { area ->
            StartMapChoice(model.mapType, model.offline.availableTypes(area), onDismiss = { choiceArea = null }) { downloaded, type ->
                val request = HikeStart(choiceTrail, area.id, downloaded, type)
                choiceArea = null
                start(request)
            }
        }
        if (settings) TrailBottomSheet(onDismiss = { settings = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Settings", style = MaterialTheme.typography.headlineMedium)
                    Text("Map style", style = MaterialTheme.typography.titleMedium)
                    MapTypeSelector(model.mapType, model::updateMapType)
                    Text("Topographic and Satellite show U.S. maps from USGS. Download map styles from Trail details.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SettingRow("Use kilometers", "Distance and elevation in metric units", model.metric, model::updateMetric)
                SettingRow("Dark appearance", "Pure black background with white text", model.dark, model::updateDark)
                TrailTextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) },
                    modifier = Modifier.padding(horizontal = 20.dp).heightIn(min = 48.dp)) { Text("Manage location permission") }
                Text("Searches share your approximate area with USGS and OpenStreetMap query services. Trail elevation uses OpenTopoData. Downloads and recorded trips stay on this device.",
                    Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Attribution()
            }
        }
    }
}

@Composable
private fun rememberOnline(): Boolean {
    val manager = LocalContext.current.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    fun connected() = manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    var online by remember { mutableStateOf(connected()) }
    DisposableEffect(manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { online = connected() }
            override fun onLost(network: Network) { online = connected() }
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { online = connected() }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return online
}
