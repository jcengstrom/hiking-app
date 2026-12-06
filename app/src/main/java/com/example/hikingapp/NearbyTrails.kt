package com.example.hikingapp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.File
import java.util.Locale

class NearbyTrails(context: Context) {
    private data class Cached(val center: Coordinates, val radius: Double, val trails: List<Trail>, val time: Long, val osm: Boolean)
    private val file = File(context.cacheDir, "nearby-trails.json")
    private val cache = mutableListOf<Cached>()
    private var restored = false
    private val mutex = Mutex()
    private val cooldown = mutableMapOf<String, Long>()

    suspend fun load(location: Coordinates, radius: Double = 10_000.0, retry: Boolean = false, onCached: suspend (List<Trail>) -> Unit = {}): List<Trail> = withContext(Dispatchers.IO) { mutex.withLock {
        if (!restored) {
            restored = true
            runCatching {
                val entries = JSONArray(file.readText())
                repeat(entries.length()) { index -> entries.getJSONObject(index).let {
                    cache += Cached(Coordinates(it.getDouble("lat"), it.getDouble("lon")), it.getDouble("radius"),
                        decodeTrails(it.getJSONArray("trails").toString()), it.getLong("time"), it.optBoolean("osm"))
                } }
            }
        }
        val now = System.currentTimeMillis()
        cache.removeAll { now - it.time !in 0..30 * 86_400_000L }
        cache.firstOrNull { it.center.distanceTo(location) + radius <= it.radius }?.let {
            val results = within(it.trails, location, radius)
            if (it.osm && now - it.time <= 15 * 60_000L) return@withLock results
            if (results.isNotEmpty()) onCached(results)
        }
        val center = Coordinates("%.2f".format(Locale.US, location.latitude).toDouble(), "%.2f".format(Locale.US, location.longitude).toDouble())
        val area = String.format(Locale.US, "%.2f,%.2f", center.latitude, center.longitude)
        val searchRadius = (kotlin.math.ceil((radius + center.distanceTo(location) + maxOf(1500.0, radius * 0.25)) / 1000) * 1000).toInt()
        fun rememberArea(trails: List<Trail>, osm: Boolean) {
            cache.removeAll { it.center == center && it.radius == searchRadius.toDouble() }
            cache.add(0, Cached(center, searchRadius.toDouble(), trails, System.currentTimeMillis(), osm))
            if (cache.size > 8) cache.removeAt(cache.lastIndex)
            runCatching {
                file.writeText(JSONArray(cache.map { JSONObject().put("lat", it.center.latitude).put("lon", it.center.longitude)
                    .put("radius", it.radius).put("time", it.time).put("osm", it.osm).put("trails", JSONArray(encodeTrails(it.trails))) }).toString())
            }
        }
        val query = """
            [out:json][timeout:10][maxsize:33554432];
            relation(around:$searchRadius,$area)[type=route][route~"^(hiking|foot)$"][access!~"^(private|no)$"]->.routes;
            .routes out body;
            (
              way(r.routes);
              node(r.routes);
              way(around:$searchRadius,$area)[highway~"^(path|footway|track)$"][name][access!~"^(private|no)$"][foot!~"^(private|no)$"];
              node(around:$searchRadius,$area)[highway=trailhead];
              node(around:$searchRadius,$area)[information=guidepost];
              node(around:$searchRadius,$area)[tourism=viewpoint];
              node(around:$searchRadius,$area)[amenity=drinking_water];
            );
            out geom;
        """.trimIndent()
        var failure: IOException? = null
        val endpoints = if (center.latitude in 5.0..85.0 && center.longitude in -180.0..-50.0)
            listOf("https://ovp.dresel.systems/api-na/interpreter", "https://overpass.private.coffee/api/interpreter")
        else listOf("https://overpass.private.coffee/api/interpreter", "https://overpass-api.de/api/interpreter")
        for (endpoint in endpoints) {
            if (!retry && (cooldown[endpoint] ?: 0) > System.currentTimeMillis()) continue
            try {
                val response = TrailNetwork.search(endpoint, query)
                val trails = parse(response, center, searchRadius.toDouble())
                rememberArea(trails, osm = true)
                return@withLock within(trails, location, radius)
            } catch (exception: IOException) {
                cooldown[endpoint] = System.currentTimeMillis() + 30_000
                failure = exception
            }
        }
        if (center.latitude in 18.0..72.0 && center.longitude in -180.0..-60.0 &&
            (retry || (cooldown[USGS_TRAILS_URL] ?: 0) <= now)) {
            try {
                val trails = usgsTrails(center, searchRadius.toDouble())
                val nearby = within(trails, location, radius)
                if (nearby.isNotEmpty()) {
                    rememberArea(trails, osm = false)
                    return@withLock nearby
                }
            } catch (exception: IOException) { cooldown[USGS_TRAILS_URL] = System.currentTimeMillis() + 30_000 }
        }
        throw failure ?: IOException("Couldn't load trails. Try again.")
    } }

    private fun within(trails: List<Trail>, location: Coordinates, radius: Double) = trails.filter { trail ->
        trail.segments.any { (routeProgress(it, location)?.first ?: Double.MAX_VALUE) <= radius } ||
            trail.coordinates.distanceTo(location) <= radius
    }.map { it to it.distanceFrom(location) }.sortedBy { it.second }.take(200).map { it.first }

    fun parse(json: String, location: Coordinates, radius: Double = 10_000.0): List<Trail> {
        val response = JSONObject(json)
        if (response.has("remark")) throw IOException("Trail search timed out.")
        val array = response.getJSONArray("elements")
        val elements = List(array.length()) { array.getJSONObject(it) }
        fun allowed(tags: JSONObject) = tags.optString("access") !in listOf("private", "no") && tags.optString("foot") !in listOf("private", "no")
        val ways = elements.filter { it.optString("type") == "way" }.associateBy { it.getLong("id") }
        val points = elements.filter { it.optString("type") == "node" }.mapNotNull { node ->
            val tags = node.optJSONObject("tags") ?: return@mapNotNull null
            if (!allowed(tags)) return@mapNotNull null
            val kind = when {
                tags.optString("highway") == "trailhead" -> "Trailhead"
                tags.optString("information") == "guidepost" -> "Guidepost"
                tags.optString("tourism") == "viewpoint" -> "Viewpoint"
                tags.optString("amenity") == "drinking_water" -> "Drinking water"
                else -> return@mapNotNull null
            }
            val point = coordinate(node) ?: return@mapNotNull null
            node.getLong("id") to Waypoint(tags.textOrNull("name") ?: kind, kind, point)
        }
        fun makeTrail(id: String, tags: JSONObject, segments: List<List<Coordinates>>, route: Boolean, missing: Boolean = false): Trail? {
            val name = tags.textOrNull("name") ?: tags.textOrNull("ref") ?: return null
            val nearest = segments.flatten().minByOrNull { location.distanceTo(it) } ?: return null
            if (segments.none { (routeProgress(it, location)?.first ?: Double.MAX_VALUE) <= radius }) return null
            val nearby = points.map { it.second }.filter { point ->
                segments.any { (routeProgress(it, point.point)?.first ?: Double.MAX_VALUE) <= 40 }
            }.distinctBy { it.point }
            val gaps = missing || segments.size > 1
            val difficulty = when (tags.optString("sac_scale")) {
                "hiking" -> Difficulty.EASY
                "mountain_hiking" -> Difficulty.MODERATE
                "demanding_mountain_hiking", "alpine_hiking", "demanding_alpine_hiking", "difficult_alpine_hiking" -> Difficulty.HARD
                else -> null
            }
            return Trail(id, name, nearest.latitude, nearest.longitude, if (route) "Hiking route" else "Mapped trail segment",
                segments = segments, difficulty = difficulty,
                elevationGain = tagMeters(tags.textOrNull("ascent")), elevationLoss = tagMeters(tags.textOrNull("descent")),
                trailhead = nearby.firstOrNull { it.kind == "Trailhead" }?.point,
                surface = tags.textOrNull("surface")?.replace('_', ' '), description = tags.textOrNull("description"),
                operator = tags.textOrNull("operator"), waypoints = nearby, hasGaps = gaps)
        }
        val usedWays = mutableSetOf<Long>()
        val routes = elements.filter { it.optString("type") == "relation" }.mapNotNull { relation ->
            val tags = relation.optJSONObject("tags") ?: return@mapNotNull null
            if (!allowed(tags) || tags.optString("route") !in listOf("hiking", "foot")) return@mapNotNull null
            val members = relation.optJSONArray("members") ?: JSONArray()
            var missing = false
            val ids = mutableSetOf<Long>()
            val segments = (0 until members.length()).mapNotNull memberLoop@ { index ->
                val member = members.getJSONObject(index)
                if (member.optString("role") in listOf("alternative", "excursion")) return@memberLoop null
                if (member.optString("type") == "relation") { missing = true; return@memberLoop null }
                if (member.optString("type") != "way") return@memberLoop null
                val way = ways[member.getLong("ref")]
                val wayTags = way?.optJSONObject("tags") ?: JSONObject()
                if (!allowed(wayTags)) { missing = true; return@memberLoop null }
                val geometry = geometry(way ?: member)
                if (geometry.size < 2) { missing = true; return@memberLoop null }
                ids += member.getLong("ref")
                if (member.optString("role") == "backward") geometry.reversed() else geometry
            }
            val paths = if (segments.size > ids.size) joinRouteSegments(segments) else joinSegments(segments)
            val trail = makeTrail("relation/${relation.getLong("id")}", tags, paths, true, missing)
            if (trail != null) usedWays += ids
            trail
        }
        val paths = ways.values.filter { way ->
            val tags = way.optJSONObject("tags") ?: JSONObject()
            way.getLong("id") !in usedWays && allowed(tags) && tags.textOrNull("name") != null &&
                tags.optString("highway") in listOf("path", "footway", "track")
        }.groupBy { it.getJSONObject("tags").getString("name").lowercase(Locale.ROOT) }.values.flatMap { group ->
            val geometries = group.associate { it.getLong("id") to geometry(it) }.filterValues { it.size >= 2 }
            joinSegments(geometries.values.toList()).mapNotNull { segment ->
                val edges = segment.zipWithNext().flatMap { listOf(it, it.second to it.first) }.toHashSet()
                val source = group.first { way -> geometries[way.getLong("id")]?.zipWithNext()?.any { it in edges } == true }
                makeTrail("way/${source.getLong("id")}", source.getJSONObject("tags"), listOf(segment), false)
            }
        }
        val heads = points.filter { it.second.kind == "Trailhead" && it.second.point.distanceTo(location) <= radius }.map { (id, waypoint) ->
            Trail("node/$id", waypoint.name, waypoint.point.latitude, waypoint.point.longitude, "Trailhead", trailhead = waypoint.point, waypoints = listOf(waypoint))
        }
        return (routes + paths + heads).distinctBy { it.id }.sortedBy { location.distanceTo(it.coordinates) }
    }

    private fun coordinate(json: JSONObject): Coordinates? {
        val lat = json.optDouble("lat")
        val lon = json.optDouble("lon")
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) Coordinates(lat, lon) else null
    }
    private fun geometry(json: JSONObject): List<Coordinates> {
        val points = json.optJSONArray("geometry") ?: return emptyList()
        return (0 until points.length()).map { index ->
            val point = points.optJSONObject(index)?.let(::coordinate) ?: return emptyList()
            point
        }
    }
    private fun tagMeters(value: String?): Double? {
        val parts = value?.trim()?.split(Regex("\\s+")) ?: return null
        val number = parts.firstOrNull()?.toDoubleOrNull()?.takeIf { it >= 0 } ?: return null
        return when (parts.getOrNull(1)) { null, "m" -> number; "ft" -> number * 0.3048; else -> null }
    }
}

internal fun joinRouteSegments(segments: List<List<Coordinates>>): List<List<Coordinates>> {
    val first = segments.firstOrNull() ?: return emptyList()
    fun join(initial: List<Coordinates>): List<Coordinates>? {
        val path = initial.toMutableList()
        for (segment in segments.drop(1)) {
            val next = when (path.last()) {
                segment.first() -> segment
                segment.last() -> segment.asReversed()
                else -> return null
            }
            path.addAll(next.drop(1))
        }
        return path
    }
    val ordered = join(first) ?: join(first.asReversed())
    return if (ordered == null) joinSegments(segments) else listOf(ordered)
}

fun joinSegments(segments: List<List<Coordinates>>): List<List<Coordinates>> {
    val remaining = segments.filter { it.size >= 2 }.toMutableList()
    val connections = remaining.flatMap { listOf(it.first(), it.last()) }.groupingBy { it }.eachCount()
    val joined = mutableListOf<List<Coordinates>>()
    while (remaining.isNotEmpty()) {
        var path = remaining.removeAt(0)
        var changed = true
        while (changed && path.first() != path.last()) {
            changed = false
            for (atStart in listOf(false, true)) {
                val end = if (atStart) path.first() else path.last()
                if (connections[end] != 2) continue
                val matches = remaining.filter { it.first() == end || it.last() == end }
                if (matches.size != 1) continue
                val next = matches.single()
                val oriented = if (next.first() == end) next else next.reversed()
                path = if (atStart) oriented.reversed().dropLast(1) + path else path + oriented.drop(1)
                remaining.remove(next)
                changed = true
                break
            }
        }
        joined += path
    }
    return joined
}
