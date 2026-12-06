package com.example.hikingapp

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.offline.*
import kotlin.math.*

data class OfflineMapState(
    val ready: Boolean = false,
    val progress: Int? = null,
    val bytes: Long = 0,
    val message: String? = null,
    val pending: Boolean = false
) {
    val canDownload get() = !ready && progress == null && !pending
    val label get() = when {
        message != null -> message
        ready -> "Ready offline"
        progress != null -> "Downloading $progress%"
        else -> "Not downloaded"
    }
}

class OfflineMaps(context: Context) {
    val states = mutableStateMapOf<String, OfflineMapState>()
    val trails = mutableStateMapOf<String, Trail>()
    var loading by mutableStateOf(true); private set
    var error by mutableStateOf<String?>(null); private set
    private val regions = mutableMapOf<String, OfflineRegion>()
    private val manager: OfflineManager

    init {
        MapLibre.getInstance(context)
        HttpRequestUtil.setOkHttpClient(mapHttpClient(context.applicationContext))
        manager = OfflineManager.getInstance(context)
        manager.listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                offlineRegions.orEmpty().forEach { region ->
                    val metadata = runCatching { JSONObject(String(region.metadata)) }.getOrNull() ?: return@forEach
                    val trail = runCatching { trailFromJson(metadata) }.getOrNull() ?: return@forEach
                    val type = MapType.entries.find { it.name == metadata.optString("mapType") } ?: MapType.STANDARD
                    val id = key(trail.id, type)
                    regions[id] = region
                    trails[trail.id] = trail
                    states[id] = OfflineMapState(message = "Checking download…", pending = true)
                    region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) {
                            if (status != null) update(id, region, status, false)
                            else states[id] = OfflineMapState(message = "Couldn't verify download. Retry.")
                        }
                        override fun onError(error: String?) { states[id] = OfflineMapState(message = "Couldn't verify download. Retry.") }
                    })
                }
                loading = false
            }
            override fun onError(error: String) {
                this@OfflineMaps.error = "Couldn't read downloaded maps. Reopen the app to retry."
                loading = false
            }
        })
    }

    private fun key(id: String, type: MapType) = "$id:${type.name}"
    fun definition(id: String, type: MapType = MapType.STANDARD) = regions[key(id, type)]?.definition as? OfflineTilePyramidRegionDefinition
    private fun covers(trail: Trail, type: MapType): Boolean = definition(trail.id, type)?.bounds?.let { bounds ->
        trail.points.ifEmpty { listOf(trail.coordinates) }.all { bounds.contains(LatLng(it.latitude, it.longitude)) }
    } == true
    fun state(trail: Trail, type: MapType? = null): OfflineMapState? {
        if (type == null) {
            val maps = MapType.entries.mapNotNull { state(trail, it) }
            return maps.firstOrNull { it.ready } ?: maps.firstOrNull { it.progress != null } ?: maps.firstOrNull()
        }
        return states[key(trail.id, type)]?.let {
            if (it.ready && !covers(trail, type)) it.copy(ready = false, message = "Route changed. Update this map.") else it
        }
    }
    fun isReady(trail: Trail, type: MapType? = null) = state(trail, type)?.ready == true
    fun availableTypes(trail: Trail?) = MapType.entries.filter { trail != null && isReady(trail, it) }.toSet()
    fun areaAt(location: Coordinates?): Trail? = trails.values.firstOrNull { trail ->
        availableTypes(trail).any { type -> location != null && definition(trail.id, type)?.bounds?.contains(LatLng(location.latitude, location.longitude)) == true }
    }

    fun download(trail: Trail, type: MapType) {
        val id = key(trail.id, type)
        if (loading || error != null || state(trail, type)?.canDownload == false) return
        regions[id]?.let {
            if (covers(trail, type) && definition(trail.id, type)?.styleURL == type.styleUrl) observe(id, it)
            else remove(trail.id, type) { download(trail, type) }
            return
        }
        val points = trail.points.ifEmpty { listOf(trail.coordinates) }
        if (points.any { abs(it.latitude) >= 85 }) {
            states[id] = OfflineMapState(message = "Choose a trail within the map's supported area.")
            return
        }
        val latitude = points.map { it.latitude }.average()
        val marginLat = 1000.0 / 111_320
        val marginLon = marginLat / cos(Math.toRadians(latitude)).coerceAtLeast(0.1)
        val bounds = LatLngBounds.from(
            (points.maxOf { it.latitude } + marginLat).coerceAtMost(85.0),
            (points.maxOf { it.longitude } + marginLon).coerceAtMost(180.0),
            (points.minOf { it.latitude } - marginLat).coerceAtLeast(-85.0),
            (points.minOf { it.longitude } - marginLon).coerceAtLeast(-180.0))
        if (type == MapType.SATELLITE && !(bounds.latitudeSouth >= 24 && bounds.latitudeNorth <= 50 && bounds.longitudeWest >= -125 && bounds.longitudeEast <= -66 ||
                bounds.latitudeSouth >= 18 && bounds.latitudeNorth <= 23 && bounds.longitudeWest >= -161 && bounds.longitudeEast <= -154 ||
                bounds.latitudeSouth >= 17 && bounds.latitudeNorth <= 19 && bounds.longitudeWest >= -68 && bounds.longitudeEast <= -65)) {
            states[id] = OfflineMapState(message = "Satellite downloads cover the contiguous U.S., Hawaii and Puerto Rico.")
            return
        }
        var maxZoom = if (type == MapType.STANDARD) 14 else 16
        while (maxZoom > 10 && tileCount(bounds, maxZoom) > 2400) maxZoom--
        if (tileCount(bounds, maxZoom) > 2400 || bounds.longitudeSpan > 180) {
            states[id] = OfflineMapState(message = "Choose a shorter trail for an offline map.")
            return
        }
        states[id] = OfflineMapState(progress = 0)
        val definition = OfflineTilePyramidRegionDefinition(type.styleUrl, bounds, 6.0, maxZoom.toDouble(), 1f)
        manager.createOfflineRegion(definition, trail.toJson().put("mapType", type.name).toString().toByteArray(), object : OfflineManager.CreateOfflineRegionCallback {
            override fun onCreate(offlineRegion: OfflineRegion) {
                regions[id] = offlineRegion
                trails[trail.id] = trail
                observe(id, offlineRegion)
            }
            override fun onError(error: String) { states[id] = OfflineMapState(message = "Download failed. Try again.") }
        })
    }

    private fun observe(id: String, region: OfflineRegion) {
        states[id] = OfflineMapState(progress = 0, bytes = states[id]?.bytes ?: 0)
        region.setObserver(object : OfflineRegion.OfflineRegionObserver {
            private fun downloading() = regions[id] === region && states[id]?.progress != null
            override fun onStatusChanged(status: OfflineRegionStatus) {
                if (downloading()) update(id, region, status, true)
            }
            override fun onError(error: OfflineRegionError) {
                if (!downloading()) return
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                states[id] = OfflineMapState(bytes = states[id]?.bytes ?: 0, message = "Download interrupted. Retry.")
            }
            override fun mapboxTileCountLimitExceeded(limit: Long) {
                if (!downloading()) return
                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                states[id] = OfflineMapState(message = "Map storage limit reached. Remove a download.")
            }
        })
        region.setDownloadState(OfflineRegion.STATE_ACTIVE)
    }

    private fun update(id: String, region: OfflineRegion, status: OfflineRegionStatus, downloading: Boolean) {
        if (status.completedResourceSize >= 45_000_000 || status.completedTileCount >= 2800) {
            region.setDownloadState(OfflineRegion.STATE_INACTIVE)
            states[id] = OfflineMapState(bytes = status.completedResourceSize, message = "Download limit reached. Choose a shorter trail.")
        } else if (status.isComplete && status.isRequiredResourceCountPrecise && status.completedResourceCount > 0) {
            region.setDownloadState(OfflineRegion.STATE_INACTIVE)
            states[id] = OfflineMapState(ready = true, bytes = status.completedResourceSize)
        } else if (downloading && states[id]?.progress != null) {
            val progress = (status.completedResourceCount * 100 / status.requiredResourceCount.coerceAtLeast(1)).toInt().coerceIn(0, 99)
            states[id] = OfflineMapState(progress = progress, bytes = status.completedResourceSize)
        } else if (!downloading) states[id] = OfflineMapState(bytes = status.completedResourceSize, message = "Download paused")
    }

    fun remove(trailId: String, type: MapType, onRemoved: () -> Unit = {}) {
        val id = key(trailId, type)
        val region = regions[id] ?: return
        val previous = states[id] ?: OfflineMapState()
        if (previous.pending) return
        states[id] = OfflineMapState(bytes = previous.bytes, message = "Removing download…", pending = true)
        region.setDownloadState(OfflineRegion.STATE_INACTIVE)
        region.setObserver(null)
        region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
            override fun onDelete() {
                regions.remove(id); states.remove(id)
                if (MapType.entries.none { regions.containsKey(key(trailId, it)) }) trails.remove(trailId)
                onRemoved()
            }
            override fun onError(error: String) {
                states[id] = previous.copy(progress = null, message = "Couldn't remove download. Try again.")
            }
        })
    }

    fun close() {
        regions.values.forEach { it.setDownloadState(OfflineRegion.STATE_INACTIVE); it.setObserver(null) }
    }
}

private fun tileCount(bounds: LatLngBounds, maxZoom: Int): Long = (6..maxZoom).sumOf { zoom ->
    val scale = 2.0.pow(zoom)
    fun x(lon: Double) = floor((lon + 180) / 360 * scale).toLong()
    fun y(lat: Double): Long {
        val radians = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        return floor((1 - ln(tan(radians) + 1 / cos(radians)) / PI) / 2 * scale).toLong()
    }
    (x(bounds.longitudeEast) - x(bounds.longitudeWest) + 1) * (y(bounds.latitudeSouth) - y(bounds.latitudeNorth) + 1)
}
