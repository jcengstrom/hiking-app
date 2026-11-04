package com.example.hikingapp

import android.app.Application
import android.content.Context
import android.location.Geocoder
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import org.json.JSONArray

class TrailboundViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("trailbound", Context.MODE_PRIVATE)
    var saved by mutableStateOf(decodeTrails(preferences.getString("saved_trails", "[]") ?: "[]")); private set
    var trips by mutableStateOf(decodeTrips(preferences.getString("trips", "[]") ?: "[]")); private set
    var active by mutableStateOf(sessionFromJson(preferences.getString("active_hike", "") ?: "")); private set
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
    var location by mutableStateOf<Coordinates?>(null); private set
    var locating by mutableStateOf(false); private set
    var locationError by mutableStateOf<String?>(null); private set
    var recenterRequest by mutableIntStateOf(0); private set
    var searchCenter by mutableStateOf<Coordinates?>(null); private set
    var searchLabel by mutableStateOf("Choose your starting point"); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var detailTrail by mutableStateOf<Trail?>(null)
    var elapsed by mutableLongStateOf(active?.elapsedMillis ?: 0); private set
    var remaining by mutableStateOf<Double?>(null); private set
    var trackingMessage by mutableStateOf("Waiting for GPS"); private set
    private var searchJob: Job? = null
    private var searchVersion = 0
    private var trackingJob: Job? = null
    private var timerJob: Job? = null
    private var lastFix: LocationFix? = null
    val visibleTrails get() = filterTrails(trails, filters, query, location)
    val searchRadius get() = filters.radiusMeters ?: 10_000.0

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
                location = currentFix(getApplication()).point
                recenterRequest++
                if (searchNearby) searchArea(location!!, "Near your location")
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (exception: SecurityException) { permissionDenied() }
            catch (exception: IllegalStateException) { locationError = exception.message }
            catch (exception: Exception) { locationError = "Couldn't get your location. Try again." }
            finally { locating = false }
        }
    }
    fun searchArea(center: Coordinates, label: String = "Map area") = search {
        searchCenter = center
        searchLabel = label
        NearbyTrails.load(center, searchRadius)
    }
    @Suppress("DEPRECATION")
    fun searchPlace() {
        val place = query.trim()
        if (place.isEmpty()) return
        search {
            if (!Geocoder.isPresent()) throw IllegalStateException("Use the map to search an area.")
            val match = withContext(Dispatchers.IO) { Geocoder(getApplication()).getFromLocationName(place, 1)?.firstOrNull() }
                ?: throw IllegalStateException("No matching place. Try a city or search the map.")
            val center = Coordinates(match.latitude, match.longitude)
            searchCenter = center
            searchLabel = match.locality ?: match.featureName ?: place
            query = ""
            NearbyTrails.load(center, searchRadius)
        }
    }
    private fun search(block: suspend () -> List<Trail>) {
        searchJob?.cancel()
        val version = ++searchVersion
        searchJob = viewModelScope.launch {
            loading = true
            error = null
            trails = emptyList()
            try { trails = block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (exception: IllegalStateException) { error = exception.message }
            catch (exception: SecurityException) { permissionDenied() }
            catch (exception: Exception) { error = "Couldn't load trails. Try again." }
            finally { if (version == searchVersion) loading = false }
        }
    }
    fun startHike(trail: Trail) {
        if (active != null || !trail.canNavigate) return
        active = HikeSession(trail, System.currentTimeMillis(), runningSince = SystemClock.elapsedRealtime())
        elapsed = 0
        remaining = null
        beginTracking()
    }
    fun pauseHike() {
        active = active?.pause(SystemClock.elapsedRealtime())
        elapsed = active?.elapsedMillis ?: 0
        trackingJob?.cancel()
        timerJob?.cancel()
        lastFix = null
        persistActive()
    }
    fun resumeHike() {
        active = active?.resume(SystemClock.elapsedRealtime()) ?: return
        beginTracking()
    }
    fun endHike() {
        pauseHike()
        val finished = active ?: return
        trips = listOf(finished) + trips
        active = null
        remaining = null
        preferences.edit {
            remove("active_hike")
            putString("trips", JSONArray(trips.map { it.toJson(0) }).toString())
        }
    }
    private fun beginTracking() {
        trackingJob?.cancel()
        timerJob?.cancel()
        lastFix = null
        trackingMessage = "Waiting for GPS · timer running"
        persistActive()
        timerJob = viewModelScope.launch {
            while (isActive) {
                elapsed = active?.elapsedAt(SystemClock.elapsedRealtime()) ?: 0
                delay(1000)
            }
        }
        trackingJob = viewModelScope.launch {
            while (isActive) {
                try {
                    val fix = currentFix(getApplication())
                    location = fix.point
                    if (fix.accuracy > 50 || fix.accuracy <= 0) {
                        lastFix = null
                        remaining = null
                        trackingMessage = "Approximate location · timer running"
                    } else {
                        val previous = lastFix
                        val distance = previous?.point?.distanceTo(fix.point)
                        val seconds = previous?.let { (fix.timeMillis - it.timeMillis) / 1000.0 }
                        if (distance != null && seconds != null && seconds > 0 && seconds <= 30 && distance / seconds <= 4 && distance >= 5) {
                            active = active?.copy(distanceMeters = (active?.distanceMeters ?: 0.0) + distance)
                        } else if (active?.distanceMeters == null) active = active?.copy(distanceMeters = 0.0)
                        if (previous == null || distance == null || distance >= 5 || seconds == null || seconds !in 0.0..30.0) lastFix = fix
                        remaining = active?.let { remainingOnRoute(it.trail.path, fix.point) }
                        trackingMessage = if (remaining == null) "Off route · timer running"
                            else "Recording · GPS ±${fix.accuracy.toInt()} m"
                    }
                    persistActive()
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (exception: Exception) {
                    lastFix = null
                    remaining = null
                    trackingMessage = "Waiting for GPS · timer running"
                }
                delay(5000)
            }
        }
    }
    private fun persistActive() {
        preferences.edit { putString("active_hike", active?.toJson(SystemClock.elapsedRealtime())?.toString() ?: "") }
    }
}
