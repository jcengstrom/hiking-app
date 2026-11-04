package com.example.hikingapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.hikingapp.ui.theme.HikingAppTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrailboundApp(model: TrailboundViewModel = viewModel()) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val online = rememberOnline()
    var tab by rememberSaveable { mutableStateOf("Explore") }
    var screen by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocationPermission(context)) model.locate(searchNearby = screen == null && tab == "Explore") else model.permissionDenied()
    }
    val locate: () -> Unit = {
        if (hasLocationPermission(context)) model.locate(searchNearby = screen == null && tab == "Explore")
        else permissions.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }
    val openTrail: (Trail) -> Unit = { model.detailTrail = it; screen = "Details" }
    val openHike: () -> Unit = { screen = "Navigation" }
    val back: () -> Unit = {
        screen = if (screen == "Navigation" && model.detailTrail != null) "Details" else null
    }
    BackHandler(screen != null, back)
    SideEffect {
        WindowCompat.getInsetsController((context as ComponentActivity).window, view).apply {
            isAppearanceLightStatusBars = !model.dark
            isAppearanceLightNavigationBars = !model.dark
        }
    }
    LaunchedEffect(Unit) {
        if (model.searchCenter == null && hasLocationPermission(context)) model.locate()
    }
    LaunchedEffect(screen, model.detailTrail, model.active) {
        if (screen == "Details" && model.detailTrail == null || screen == "Navigation" && model.active == null) screen = null
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !(context as ComponentActivity).isChangingConfigurations) model.pauseHike()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    HikingAppTheme(model.dark) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(title = { Text(when (screen) { "Navigation" -> "On the trail"; "Details" -> "Trail details"; else -> "Trailbound" }, style = MaterialTheme.typography.titleLarge) },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                        navigationIcon = { if (screen != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                        actions = { IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Settings") } })
                    if (!online) InfoNotice("Offline", Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                    model.active?.takeIf { screen != "Navigation" }?.let { hike ->
                        Surface(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer, onClick = openHike) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (hike.paused) "Hike paused" else "Hike in progress", style = MaterialTheme.typography.labelSmall)
                                    Text(hike.trail.name, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                                }
                                Text("Open hike →", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (screen != "Navigation") Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Surface(Modifier.widthIn(max = 560.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, windowInsets = WindowInsets(0, 0, 0, 0)) {
                            listOf("Explore" to Icons.Default.Search, "Saved" to Icons.Default.FavoriteBorder, "Trips" to Icons.Default.DateRange).forEach { (title, icon) ->
                                NavigationBarItem(selected = tab == title, onClick = { tab = title; screen = null },
                                    icon = { Icon(icon, null) }, label = { Text(title) })
                            }
                        }
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = if (screen == "Navigation") 1400.dp else 800.dp).fillMaxSize()) {
                    when {
                        screen == "Navigation" && model.active != null -> ActiveNavigation(model,
                            onEnd = { model.endHike(); screen = null; tab = "Trips" }, onLocation = locate)
                        screen == "Details" && model.detailTrail != null -> TrailDetails(model.detailTrail!!, model, locate) {
                            if (model.active == null) model.startHike(model.detailTrail!!)
                            openHike()
                        }
                        tab == "Saved" -> SavedScreen(model, openTrail) { tab = "Explore"; screen = null }
                        tab == "Trips" -> TripsScreen(model, openHike) { tab = "Explore"; screen = null }
                        else -> ExploreScreen(model, locate, openTrail)
                    }
                }
            }
        }
        if (settings) TrailBottomSheet(onDismiss = { settings = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Settings", style = MaterialTheme.typography.headlineMedium)
                }
                SettingRow("Use kilometers", "Distance and elevation in metric units", model.metric, model::updateMetric)
                SettingRow("Dark appearance", "A softer screen after sunset", model.dark, model::updateDark)
                TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) },
                    modifier = Modifier.padding(horizontal = 20.dp).heightIn(min = 48.dp)) { Text("Manage location permission") }
                Text("Searches share your approximate area with public OpenStreetMap query services. Saved trails and trips stay on this device.",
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
