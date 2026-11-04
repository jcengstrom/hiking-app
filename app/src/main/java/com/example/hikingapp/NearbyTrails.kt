package com.example.hikingapp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object NearbyTrails {
    private val lock = Mutex()
    private var cachedArea: String? = null
    private var cachedResponse = ""
    private var cachedAt = 0L

    suspend fun load(location: Coordinates, radius: Double = 10_000.0): List<Trail> = withContext(Dispatchers.IO) {
        lock.withLock {
            val area = String.format(Locale.US, "%.2f,%.2f", location.latitude, location.longitude)
            val cacheKey = "$area:${radius.toInt()}"
            val searchRadius = radius.toInt() + 1000
            if (cachedArea == cacheKey && System.currentTimeMillis() - cachedAt < 15 * 60_000) {
                return@withLock parse(cachedResponse, location, radius)
            }
            val query = """
                [out:json][timeout:15][maxsize:67108864];
                (
                  way(around:$searchRadius,$area)[highway=path][name][access!~"^(private|no)$"][foot!~"^(private|no)$"];
                  node(around:$searchRadius,$area)[highway=trailhead][access!~"^(private|no)$"][foot!~"^(private|no)$"];
                );
                out geom;
            """.trimIndent()
            var failure: IOException? = null
            for (endpoint in listOf(
                "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
                "https://overpass-api.de/api/interpreter"
            )) {
                currentCoroutineContext().ensureActive()
                val connection = URL("$endpoint?data=" + URLEncoder.encode(query, "UTF-8"))
                    .openConnection() as HttpURLConnection
                try {
                    connection.connectTimeout = 10_000
                    connection.readTimeout = 45_000
                    connection.setRequestProperty("User-Agent", "Trailbound/1.0 (Android hiking prototype)")
                    connection.setRequestProperty("Accept", "application/json")
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                        throw IOException("Trail service returned HTTP ${connection.responseCode}.")
                    }
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    currentCoroutineContext().ensureActive()
                    val trails = parse(response, location, radius)
                    cachedResponse = response
                    cachedArea = cacheKey
                    cachedAt = System.currentTimeMillis()
                    return@withLock trails
                } catch (exception: IOException) {
                    failure = exception
                } finally {
                    connection.disconnect()
                }
            }
            throw failure ?: IOException("Couldn't load trails. Try again.")
        }
    }

    fun parse(json: String, location: Coordinates, radius: Double = 10_000.0): List<Trail> {
        val response = JSONObject(json)
        if (response.has("remark")) throw IOException("The trail search timed out. Please try again.")
        val elements = response.getJSONArray("elements")
        return (0 until elements.length()).mapNotNull { index ->
            val element = elements.getJSONObject(index)
            val tags = element.optJSONObject("tags") ?: return@mapNotNull null
            if (tags.optString("access") in listOf("private", "no") ||
                tags.optString("foot") in listOf("private", "no")) return@mapNotNull null
            val trailhead = element.optString("type") == "node" && tags.optString("highway") == "trailhead"
            if (!trailhead && (element.optString("type") != "way" || tags.optString("highway") != "path")) {
                return@mapNotNull null
            }
            val name = tags.optString("name").trim().ifEmpty {
                if (trailhead) "Trailhead" else return@mapNotNull null
            }
            val geometry = element.optJSONArray("geometry")
            val points = if (trailhead) listOf(element) else {
                List(geometry?.length() ?: 0) { geometry!!.getJSONObject(it) }
            }
            val path = points.mapNotNull {
                val latitude = it.optDouble("lat")
                val longitude = it.optDouble("lon")
                if (latitude in -90.0..90.0 && longitude in -180.0..180.0) Coordinates(latitude, longitude) else null
            }
            val point = path.minByOrNull { location.distanceTo(it) } ?: return@mapNotNull null
            if (location.distanceTo(point) > radius) return@mapNotNull null
            val difficulty = when (tags.optString("sac_scale")) {
                "hiking" -> Difficulty.EASY
                "mountain_hiking" -> Difficulty.MODERATE
                "demanding_mountain_hiking", "alpine_hiking", "demanding_alpine_hiking", "difficult_alpine_hiking" -> Difficulty.HARD
                else -> null
            }
            Trail("${element.getString("type")}/${element.getLong("id")}", name, point.latitude,
                point.longitude, if (trailhead) "Trailhead" else "Mapped trail segment",
                path = if (trailhead) emptyList() else path,
                difficulty = difficulty,
                routeType = if (!trailhead && path.size > 2 && path.first() == path.last()) RouteType.LOOP else null,
                elevationGain = tags.optString("ascent").toDoubleOrNull()?.takeIf { it >= 0 },
                trailhead = if (trailhead) point else null)
        }.sortedBy { location.distanceTo(it.coordinates) }
            .distinctBy { if (it.kind == "Trailhead") it.id else it.name.lowercase(Locale.ROOT) }
            .take(200)
    }
}
