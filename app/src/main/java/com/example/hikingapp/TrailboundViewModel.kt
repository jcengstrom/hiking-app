package com.example.hikingapp

import android.app.Application
import android.content.Context
import android.location.Geocoder
import android.content.Intent
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import androidx.core.content.ContextCompat

class TrailboundViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("trailbound", Context.MODE_PRIVATE)
    private val recorder = HikeRecorder.get(application)
    val offline = OfflineMaps(application)
    private val elevations = ElevationRepository(application)
    private val nearby = NearbyTrails(application)
    var saved by mutableStateOf(decodeTrails(preferences.getString("saved_trails", "[]") ?: "[]")); private set
    val trips get() = recorder.trips
    val active get() = recorder.active
    var dark by mutableStateOf(preferences.getBoolean("dark", false)); private set
    var metric by mutableStateOf(preferences.getBoolean("metric", false)); private set
    var mapType by mutableStateOf(MapType.entries.find { it.name == preferences.getString("map_type", "") } ?: MapType.STANDARD); private set
    var statistics by mutableStateOf(StatisticsDisplay.entries.find { it.name == preferences.getString("statistics", "") } ?: StatisticsDisplay.TOP_BAR); private set
    var showWaypoints by mutableStateOf(preferences.getBoolean("waypoints", true)); private set
    var downloadedMapsOnly by mutableStateOf(preferences.getBoolean("offline_only", false)); private set
    var filters by mutableStateOf(TrailFilters()); private set
    var query by mutableStateOf("")
    var showMap by mutableStateOf(false)
    var trails by mutableStateOf(emptyList<Trail>()); private set
    val location get() = recorder.location
    var locating by mutableStateOf(false); private set
    var locationError by mutableStateOf<String?>(null); private set
    var recenterRequest by mutableIntStateOf(0); private set
    var searchCenter by mutableStateOf<Coordinates?>(null); private set
    var mapCenter by mutableStateOf<Coordinates?>(null); private set
    var mapZoom by mutableDoubleStateOf(12.5); private set
    var mapFocusRequest by mutableIntStateOf(0); private set
    var searchLabel by mutableStateOf("Choose your starting point"); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var detailTrail by mutableStateOf<Trail?>(null)
    var elevationLoading by mutableStateOf(false); private set
    var elevationError by mutableStateOf<String?>(null); private set
    val elapsed get() = recorder.elapsed
    val remaining get() = recorder.remaining
    val heading get() = recorder.heading
    val trackingMessage get() = recorder.message
    private var searchJob: Job? = null
    private var lastSearch: (suspend (Boolean) -> List<Trail>)? = null
    private var searchVersion = 0
    private var elevationJob: Job? = null
    private var lastSearchRadius = 10_000.0
    private var viewportRadius = 10_000.0
    val visibleTrails: List<Trail> by derivedStateOf {
        val candidates = if (filters.downloadedOnly) (saved + offline.trails.values).distinctBy { it.id } else trails
        val ready = candidates.filter { offline.isReady(it) }.map { it.id }.toSet()
        filterTrails(candidates, filters, if (showMap) "" else query, location, ready, saved.map { it.id }.toSet())
    }
    val searchRadius get() = filters.radiusMeters ?: if (showMap) viewportRadius else 10_000.0

    fun updateDark(value: Boolean) { dark = value; preferences.edit { putBoolean("dark", value) } }
    fun updateMetric(value: Boolean) { metric = value; preferences.edit { putBoolean("metric", value) } }
    fun updateMapType(value: MapType) { mapType = value; preferences.edit { putString("map_type", value.name) } }
    fun updateStatistics(value: StatisticsDisplay) { statistics = value; preferences.edit { putString("statistics", value.name) } }
    fun setWaypoints(value: Boolean) { showWaypoints = value; preferences.edit { putBoolean("waypoints", value) } }
    fun setOfflineOnly(value: Boolean) { downloadedMapsOnly = value; preferences.edit { putBoolean("offline_only", value) } }
    fun permissionDenied() { locationError = "Location access is off. Allow it in Settings to center the map on you." }
    fun save(trail: Trail) {
        saved = if (saved.any { it.id == trail.id }) saved.filterNot { it.id == trail.id } else saved + trail
        preferences.edit { putString("saved_trails", encodeTrails(saved)) }
    }
    fun download(trail: Trail, types: Set<MapType>) {
        if (types.isEmpty()) return
        if (saved.none { it.id == trail.id }) {
            saved = saved + trail
            preferences.edit { putString("saved_trails", encodeTrails(saved)) }
        }
        types.forEach { offline.download(trail, it) }
    }
    fun openTrail(trail: Trail) {
        elevationJob?.cancel()
        detailTrail = trail.copy(elevation = elevations.cached(trail))
        elevationError = null
        elevationLoading = false
        if (trail.canNavigate && detailTrail?.elevation == null) loadElevation()
    }
    fun loadElevation() {
        val trail = detailTrail ?: return
        elevationJob?.cancel()
        elevationJob = viewModelScope.launch {
            elevationLoading = true
            elevationError = null
            try {
                val profile = elevations.load(trail)
                if (detailTrail?.id == trail.id) detailTrail = trail.copy(elevation = profile)
                trails = trails.map { if (it.id == trail.id) it.copy(elevation = profile) else it }
                saved = saved.map { if (it.id == trail.id) it.copy(elevation = profile) else it }
                preferences.edit { putString("saved_trails", encodeTrails(saved)) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (exception: Exception) { elevationError = "Couldn't load elevation. Try again." }
            finally { if (detailTrail?.id == trail.id) elevationLoading = false }
        }
    }
    fun applyFilters(value: TrailFilters) {
        val changedArea = filters.distance != value.distance
        filters = value
        if (changedArea && searchCenter != null) searchArea(searchCenter!!, searchLabel)
    }
    fun locate(searchNearby: Boolean = true) {
        if (locating) return
        viewModelScope.launch {
            locating = true
            locationError = null
            try {
                recorder.location = currentFix(getApplication()).point
                recenterRequest++
                if (searchNearby) searchArea(location!!, "Near your location")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (exception: SecurityException) { permissionDenied() }
            catch (exception: IllegalStateException) { locationError = exception.message }
            catch (exception: Exception) { locationError = "Couldn't get your location. Try again." }
            finally { locating = false }
        }
    }
    fun viewportChanged(center: Coordinates, radius: Double, zoom: Double) {
        mapCenter = center
        mapZoom = zoom
        viewportRadius = radius.coerceIn(1500.0, 25_000.0)
        val requestedRadius = searchRadius
        if (searchCenter?.distanceTo(center)?.let { it < maxOf(250.0, requestedRadius * 0.15) } == true &&
            kotlin.math.abs(lastSearchRadius - requestedRadius) < lastSearchRadius * 0.25) return
        val label = if (radius > 25_000 && filters.radiusMeters == null) "Within ${formatDistance(viewportRadius, metric)} of map center" else "Map area"
        searchArea(center, label, moveCamera = false)
    }
    fun searchArea(center: Coordinates, label: String = "Map area", moveCamera: Boolean = true) {
        if (moveCamera) { mapCenter = center; mapZoom = 12.5; mapFocusRequest++ }
        val radius = searchRadius
        searchCenter = center
        searchLabel = label
        lastSearchRadius = radius
        search { retry -> loadTrails(center, radius, retry) }
    }
    @Suppress("DEPRECATION")
    fun searchPlace() {
        val place = query.trim()
        if (place.isEmpty()) return
        search { retry ->
            if (!Geocoder.isPresent()) throw IllegalStateException("Use the map to search an area.")
            val match = withContext(Dispatchers.IO) { Geocoder(getApplication()).getFromLocationName(place, 1)?.firstOrNull() }
                ?: throw IllegalStateException("No matching place. Try a city or search the map.")
            val center = Coordinates(match.latitude, match.longitude)
            searchCenter = center
            mapCenter = center
            mapZoom = 12.5
            mapFocusRequest++
            searchLabel = match.locality ?: match.featureName ?: place
            if (query.trim() == place) query = ""
            val radius = searchRadius
            lastSearchRadius = radius
            loadTrails(center, radius, retry)
        }
    }
    fun retrySearch() {
        if (!loading && error != null) lastSearch?.let { search(retry = true, block = it) }
    }
    private suspend fun loadTrails(center: Coordinates, radius: Double, retry: Boolean): List<Trail> {
        val local = (saved + offline.trails.values).distinctBy { it.id }.filter { it.distanceFrom(center) <= radius }
        fun includeSaved(results: List<Trail>) = (results + local).distinctBy { it.id }
        trails = includeSaved(trails).filter { it.distanceFrom(center) <= radius }
        val results = nearby.load(center, radius, retry) { cached ->
            val results = cached.map { it.copy(elevation = elevations.cached(it)) }
            withContext(Dispatchers.Main) { trails = includeSaved(results) }
        }
        return includeSaved(results)
    }
    private fun search(retry: Boolean = false, block: suspend (Boolean) -> List<Trail>) {
        lastSearch = block
        searchJob?.cancel()
        val version = ++searchVersion
        searchJob = viewModelScope.launch {
            loading = true
            error = null
            try {
                val results = block(retry)
                trails = withContext(Dispatchers.IO) { results.map { it.copy(elevation = elevations.cached(it)) } }
            }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (exception: IllegalStateException) { error = exception.message }
            catch (exception: SecurityException) { permissionDenied() }
            catch (exception: Exception) { error = if (trails.isEmpty()) "Trail search is busy. Try again shortly." else "Trail search is busy. Showing previously loaded trails." }
            finally { if (version == searchVersion) loading = false }
        }
    }
    fun startHike(trail: Trail?, offlineAreaId: String?): Boolean {
        if (active != null || trail?.canNavigate == false) return false
        if (!hasLocationPermission(getApplication())) { permissionDenied(); return false }
        recorder.start(trail, offlineAreaId)
        return resumeHike()
    }
    fun resumeHike(): Boolean {
        if (active == null) return false
        return try {
            ContextCompat.startForegroundService(getApplication(), Intent(getApplication(), HikeRecordingService::class.java)
                .setAction(HikeRecordingService.RESUME))
            true
        } catch (exception: RuntimeException) {
            recorder.pause("Allow location access and resume from the app")
            false
        }
    }
    fun pauseHike() {
        if (recorder.serviceRunning) getApplication<Application>().startService(
            Intent(getApplication(), HikeRecordingService::class.java).setAction(HikeRecordingService.PAUSE))
        else recorder.pause()
    }
    fun acknowledgeTrailEnd() = recorder.acknowledgeTrailEnd()

    fun endHike() {
        if (recorder.serviceRunning) getApplication<Application>().startService(
            Intent(getApplication(), HikeRecordingService::class.java).setAction(HikeRecordingService.END))
        else recorder.finish()
    }
    override fun onCleared() { offline.close(); super.onCleared() }
}
