package com.example.hikingapp

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.*

data class Coordinates(val latitude: Double, val longitude: Double) {
    fun bearingTo(other: Coordinates): Float {
        val start = Math.toRadians(latitude)
        val end = Math.toRadians(other.latitude)
        val delta = Math.toRadians(other.longitude - longitude)
        return ((Math.toDegrees(atan2(sin(delta) * cos(end), cos(start) * sin(end) - sin(start) * cos(end) * cos(delta))) + 360) % 360).toFloat()
    }

    fun distanceTo(other: Coordinates): Double {
        val a = sin(Math.toRadians(other.latitude - latitude) / 2).pow(2) +
            cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) *
            sin(Math.toRadians(other.longitude - longitude) / 2).pow(2)
        return 6_371_000 * 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

fun formatDistance(meters: Double, metric: Boolean): String = String.format(
    Locale.getDefault(), "%.1f %s", meters / if (metric) 1000.0 else 1609.344,
    if (metric) "km" else "mi"
)

fun formatDuration(milliseconds: Long): String {
    val minutes = milliseconds.coerceAtLeast(0) / 60_000
    return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"
}

fun formatElevation(meters: Double?, metric: Boolean): String = meters?.let {
    "${(if (metric) it else it * 3.28084).roundToInt()} ${if (metric) "m" else "ft"}"
} ?: "—"

fun formatPace(secondsPerKm: Double?, metric: Boolean): String {
    val seconds = secondsPerKm?.takeIf { it.isFinite() && it > 0 }
        ?.times(if (metric) 1.0 else 1.609344)?.roundToInt() ?: return "—"
    return "%d:%02d /%s".format(seconds / 60, seconds % 60, if (metric) "km" else "mi")
}

data class Waypoint(val name: String, val kind: String, val point: Coordinates)

enum class Difficulty(val label: String) { EASY("Easy"), MODERATE("Moderate"), HARD("Hard") }
enum class RouteType(val label: String) { LOOP("Loop"), OUT_AND_BACK("Out-and-back"), POINT_TO_POINT("Point-to-point") }
enum class MapType(val label: String) { STANDARD("Standard"), TOPOGRAPHIC("Topographic"), SATELLITE("Satellite") }
enum class StatisticsDisplay(val label: String) { TOP_BAR("Top bar"), OVERLAY("Map overlay"), HIDDEN("Hidden") }

data class Trail(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val kind: String,
    val segments: List<List<Coordinates>> = emptyList(),
    val difficulty: Difficulty? = null,
    val routeType: RouteType? = null,
    val elevationGain: Double? = null,
    val trailhead: Coordinates? = null,
    val elevationLoss: Double? = null,
    val surface: String? = null,
    val description: String? = null,
    val operator: String? = null,
    val waypoints: List<Waypoint> = emptyList(),
    val hasGaps: Boolean = false,
    val elevation: ElevationProfile? = null
) {
    val sourceName get() = if (id.startsWith("usgs/")) "USGS The National Map" else "OpenStreetMap"
    val sourceUrl get() = if (id.startsWith("usgs/")) USGS_TRAILS_URL else "https://www.openstreetmap.org/$id"
    val coordinates get() = Coordinates(latitude, longitude)
    val path get() = segments.singleOrNull().orEmpty()
    val points = segments.flatten()
    val lengthMeters = segments.takeIf { it.isNotEmpty() }?.sumOf { pathLength(it) }
    val resolvedRouteType: RouteType? by lazy {
        if (hasGaps || routeType == RouteType.OUT_AND_BACK || routeType == RouteType.POINT_TO_POINT) routeType
        else inferRouteType(path, lengthMeters ?: 0.0) ?: routeType
    }
    internal val navigationRoute by lazy { HikeRoute.from(this) }
    val canNavigate get() = (lengthMeters ?: 0.0) > 0
    val gain get() = elevation?.gain ?: elevationGain
    val loss get() = elevation?.loss ?: elevationLoss
    val estimatedMinutes get() = lengthMeters?.let { (it / 3200 * 60 + (gain ?: 0.0) / 600 * 60).roundToInt().coerceAtLeast(1) }
    val lengthLabel get() = if (kind == "Hiking route" && !hasGaps) "Route length" else "Mapped length"
    fun distanceFrom(point: Coordinates) = trailhead?.distanceTo(point)
        ?: segments.mapNotNull { routeProgress(it, point)?.first }.minOrNull() ?: coordinates.distanceTo(point)
}

fun Trail.toJson(): JSONObject = JSONObject().put("id", id).put("name", name)
    .put("latitude", latitude).put("longitude", longitude).put("kind", kind)
    .put("segments", JSONArray(segments.map { pointsJson(it) }))
    .put("difficulty", difficulty?.name).put("routeType", routeType?.name)
    .put("elevationGain", elevationGain).put("elevationLoss", elevationLoss)
    .put("surface", surface).put("description", description).put("operator", operator)
    .put("hasGaps", hasGaps).put("elevation", elevation?.toJson())
    .put("waypoints", JSONArray(waypoints.map { JSONObject().put("name", it.name).put("kind", it.kind)
        .put("lat", it.point.latitude).put("lon", it.point.longitude) }))
    .put("trailhead", trailhead?.let { JSONArray(listOf(it.latitude, it.longitude)) })

fun trailFromJson(value: JSONObject): Trail {
    val head = value.optJSONArray("trailhead")
    val segments = value.optJSONArray("segments")
    val points = value.optJSONArray("waypoints") ?: JSONArray()
    return Trail(id = value.getString("id"), name = value.getString("name"), latitude = value.getDouble("latitude"),
        longitude = value.getDouble("longitude"), kind = value.getString("kind"),
        segments = if (segments != null) List(segments.length()) { readPoints(segments.getJSONArray(it)) }
            else listOfNotNull(value.optJSONArray("path")?.let(::readPoints)?.takeIf { it.size >= 2 }),
        difficulty = Difficulty.entries.find { it.name == value.optString("difficulty") },
        routeType = RouteType.entries.find { it.name == value.optString("routeType") },
        elevationGain = value.numberOrNull("elevationGain"), elevationLoss = value.numberOrNull("elevationLoss"),
        trailhead = head?.let { Coordinates(it.getDouble(0), it.getDouble(1)) },
        surface = value.textOrNull("surface"), description = value.textOrNull("description"), operator = value.textOrNull("operator"),
        hasGaps = value.optBoolean("hasGaps"), elevation = value.optJSONObject("elevation")?.let(::profileFromJson),
        waypoints = List(points.length()) { points.getJSONObject(it).let { point ->
            Waypoint(point.getString("name"), point.getString("kind"), Coordinates(point.getDouble("lat"), point.getDouble("lon")))
        } })
}

fun JSONObject.numberOrNull(key: String): Double? = optDouble(key).takeIf { it.isFinite() }
fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() }
fun pointsJson(points: List<Coordinates>) = JSONArray(points.map { JSONArray(listOf(it.latitude, it.longitude)) })
fun readPoints(points: JSONArray) = List(points.length()) { points.getJSONArray(it).let { point -> Coordinates(point.getDouble(0), point.getDouble(1)) } }
fun pathLength(path: List<Coordinates>) = path.zipWithNext().sumOf { (a, b) -> a.distanceTo(b) }

private fun inferRouteType(path: List<Coordinates>, length: Double): RouteType? {
    if (path.size < 2 || length <= 0 || !length.isFinite()) return null
    val tolerance = minOf(10.0, length * 0.02)
    if (path.first().distanceTo(path.last()) > tolerance) return RouteType.POINT_TO_POINT

    val distances = DoubleArray(path.size)
    for (index in 1..path.lastIndex) {
        distances[index] = distances[index - 1] + path[index - 1].distanceTo(path[index])
    }
    val retraces = path.indices.all { index ->
        val returnDistance = distances.last() - distances[index]
        val match = distances.binarySearch(returnDistance)
        val returnPoint = if (match >= 0) path[match] else {
            val next = -match - 1
            val fraction = (returnDistance - distances[next - 1]) / (distances[next] - distances[next - 1])
            path[next - 1].interpolateTo(path[next], fraction)
        }
        path[index].distanceTo(returnPoint) <= tolerance
    }
    return if (retraces) RouteType.OUT_AND_BACK else RouteType.LOOP
}

fun encodeTrails(trails: List<Trail>): String = JSONArray(trails.map { it.toJson() }).toString()
fun decodeTrails(json: String): List<Trail> = runCatching {
    val values = JSONArray(json)
    List(values.length()) { trailFromJson(values.getJSONObject(it)) }
}.getOrDefault(emptyList())

fun remainingOnRoute(path: List<Coordinates>, location: Coordinates, near: Double? = null): Double? {
    val progress = routeProgress(path, location, near) ?: return null
    return if (progress.first <= 60) progress.second else null
}

fun routeProgress(path: List<Coordinates>, location: Coordinates, near: Double? = null): Pair<Double, Double>? {
    if (path.size < 2) return null
    var nearest = Double.MAX_VALUE
    var progress = 0.0
    var length = 0.0
    val scale = cos(Math.toRadians(location.latitude))
    val from = near?.let { (it - 65).coerceAtLeast(0.0) } ?: 0.0
    val to = near?.plus(65) ?: Double.POSITIVE_INFINITY
    val tolerance = if (near == null) 0.0 else 0.01
    for (index in 1 until path.size) {
        val a = path[index - 1]
        val b = path[index]
        val start = length
        val segment = a.distanceTo(b)
        length += segment
        if (length < from || start > to) continue
        val ax = Math.toRadians(shortestTurn(location.longitude, a.longitude)) * scale * 6_371_000
        val ay = Math.toRadians(a.latitude - location.latitude) * 6_371_000
        val bx = ax + Math.toRadians(shortestTurn(a.longitude, b.longitude)) * scale * 6_371_000
        val by = Math.toRadians(b.latitude - location.latitude) * 6_371_000
        val dx = bx - ax
        val dy = by - ay
        val denominator = dx * dx + dy * dy
        val fraction = if (denominator == 0.0 || segment == 0.0) 0.0 else {
            val minFraction = ((from - start) / segment).coerceAtLeast(0.0)
            val maxFraction = ((to - start) / segment).coerceAtMost(1.0)
            (-(ax * dx + ay * dy) / denominator).coerceIn(minFraction, maxFraction)
        }
        val distance = hypot(ax + fraction * dx, ay + fraction * dy)
        val candidate = start + fraction * segment
        val forward = near != null && abs(distance - nearest) <= tolerance && progress < near && candidate >= near
        if (distance < nearest - tolerance || forward) {
            nearest = distance
            progress = candidate
        }
    }
    return if (nearest == Double.MAX_VALUE) null else nearest to (length - progress).coerceAtLeast(0.0)
}
