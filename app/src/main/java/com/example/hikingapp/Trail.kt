package com.example.hikingapp

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.*

data class Coordinates(val latitude: Double, val longitude: Double) {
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
    val path: List<Coordinates> = emptyList(),
    val difficulty: Difficulty? = null,
    val routeType: RouteType? = null,
    val elevationGain: Double? = null,
    val trailhead: Coordinates? = null
) {
    val coordinates get() = Coordinates(latitude, longitude)
    val lengthMeters get() = path.takeIf { it.size >= 2 }?.zipWithNext()?.sumOf { (a, b) -> a.distanceTo(b) }
    val canNavigate get() = path.size >= 2 && (lengthMeters ?: 0.0) > 0
    val estimatedMinutes get() = lengthMeters?.let { (it / 3200 * 60).roundToInt().coerceAtLeast(1) }
    val lengthLabel get() = if (kind == "Mapped trail segment") "Mapped length" else "Trail length"
}

fun Trail.toJson(): JSONObject = JSONObject().put("id", id).put("name", name)
    .put("latitude", latitude).put("longitude", longitude).put("kind", kind)
    .put("path", JSONArray(path.map { JSONArray(listOf(it.latitude, it.longitude)) }))
    .put("difficulty", difficulty?.name).put("routeType", routeType?.name)
    .put("elevationGain", elevationGain)
    .put("trailhead", trailhead?.let { JSONArray(listOf(it.latitude, it.longitude)) })

fun trailFromJson(value: JSONObject): Trail {
    val path = value.optJSONArray("path") ?: JSONArray()
    val head = value.optJSONArray("trailhead")
    return Trail(value.getString("id"), value.getString("name"), value.getDouble("latitude"),
        value.getDouble("longitude"), value.getString("kind"),
        List(path.length()) { path.getJSONArray(it).let { point -> Coordinates(point.getDouble(0), point.getDouble(1)) } },
        Difficulty.entries.find { it.name == value.optString("difficulty") },
        RouteType.entries.find { it.name == value.optString("routeType") },
        value.optDouble("elevationGain").takeIf { it.isFinite() },
        head?.let { Coordinates(it.getDouble(0), it.getDouble(1)) })
}

fun encodeTrails(trails: List<Trail>): String = JSONArray(trails.map { it.toJson() }).toString()
fun decodeTrails(json: String): List<Trail> = runCatching {
    val values = JSONArray(json)
    List(values.length()) { trailFromJson(values.getJSONObject(it)) }
}.getOrDefault(emptyList())

fun remainingOnRoute(path: List<Coordinates>, location: Coordinates): Double? {
    if (path.size < 2) return null
    var nearest = Double.MAX_VALUE
    var progress = 0.0
    var length = 0.0
    val scale = cos(Math.toRadians(location.latitude))
    path.zipWithNext().forEach { (a, b) ->
        val ax = Math.toRadians(a.longitude - location.longitude) * scale * 6_371_000
        val ay = Math.toRadians(a.latitude - location.latitude) * 6_371_000
        val bx = Math.toRadians(b.longitude - location.longitude) * scale * 6_371_000
        val by = Math.toRadians(b.latitude - location.latitude) * 6_371_000
        val dx = bx - ax
        val dy = by - ay
        val denominator = dx * dx + dy * dy
        val fraction = if (denominator == 0.0) 0.0 else (-(ax * dx + ay * dy) / denominator).coerceIn(0.0, 1.0)
        val distance = hypot(ax + fraction * dx, ay + fraction * dy)
        val segment = a.distanceTo(b)
        if (distance < nearest) {
            nearest = distance
            progress = length + fraction * segment
        }
        length += segment
    }
    return if (nearest <= 60) (length - progress).coerceAtLeast(0.0) else null
}
