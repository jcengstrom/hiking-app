package com.example.hikingapp

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

data class ElevationSample(val distance: Double, val meters: Double?, val segment: Int)

data class ElevationProfile(val samples: List<ElevationSample>, val source: String) {
    val minimum get() = samples.mapNotNull { it.meters }.minOrNull()
    val maximum get() = samples.mapNotNull { it.meters }.maxOrNull()
    val complete get() = samples.size >= 2 && samples.all { it.meters != null }
    private fun changes(): List<Double> = samples.groupBy { it.segment }.values.flatMap { points ->
        var anchor = points.first().meters!!
        buildList {
            points.drop(1).forEachIndexed { index, point ->
                val delta = point.meters!! - anchor
                if (abs(delta) >= 3 || index == points.size - 2) { add(delta); anchor = point.meters }
            }
        }
    }
    val gain get() = if (complete) changes().sumOf { max(0.0, it) } else null
    val loss get() = if (complete) changes().sumOf { max(0.0, -it) } else null
    fun toJson() = JSONObject().put("source", source).put("samples", JSONArray(samples.map {
        JSONArray().put(it.distance).put(it.meters ?: JSONObject.NULL).put(it.segment)
    }))
}

fun profileFromJson(json: JSONObject): ElevationProfile {
    val samples = json.getJSONArray("samples")
    return ElevationProfile(List(samples.length()) { samples.getJSONArray(it).let { sample ->
        ElevationSample(sample.getDouble(0), sample.optDouble(1).takeIf { it.isFinite() }, sample.getInt(2))
    } }, json.getString("source"))
}

class ElevationRepository(context: Context) {
    private val directory = File(context.filesDir, "elevation").apply { mkdirs() }
    private val lock = Mutex()
    private var lastRequest = 0L

    private fun file(trail: Trail): File {
        val key = MessageDigest.getInstance("SHA-256").digest(trail.segments.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$key.json")
    }

    fun cached(trail: Trail): ElevationProfile? = trail.elevation ?: runCatching {
        profileFromJson(JSONObject(file(trail).readText()))
    }.getOrNull()

    suspend fun load(trail: Trail): ElevationProfile = withContext(Dispatchers.IO) {
        lock.withLock {
            cached(trail)?.let { return@withLock it }
            if (!trail.canNavigate || trail.segments.size > 40) throw IOException("Choose a shorter mapped route for an elevation profile.")
            val total = trail.lengthMeters!!
            val budget = 100 - trail.segments.size * 2
            val samples = mutableListOf<ElevationSample>()
            val locations = mutableListOf<Coordinates>()
            var offset = 0.0
            trail.segments.forEachIndexed { segment, path ->
                val length = pathLength(path)
                val count = minOf(ceil(length / 60).toInt() + 1, 2 + (budget * length / total).toInt()).coerceAtLeast(2)
                val cumulative = path.zipWithNext().runningFold(0.0) { sum, (a, b) -> sum + a.distanceTo(b) }
                repeat(count) { index ->
                    val distance = length * index / (count - 1)
                    val end = cumulative.indexOfFirst { it >= distance }.coerceAtLeast(1)
                    val a = path[end - 1]
                    val b = path[end]
                    val fraction = ((distance - cumulative[end - 1]) / (cumulative[end] - cumulative[end - 1]).coerceAtLeast(0.001)).coerceIn(0.0, 1.0)
                    locations += Coordinates(a.latitude + (b.latitude - a.latitude) * fraction, a.longitude + (b.longitude - a.longitude) * fraction)
                    samples += ElevationSample(offset + distance, null, segment)
                }
                offset += length
            }
            delay((1100 - (android.os.SystemClock.elapsedRealtime() - lastRequest)).coerceAtLeast(0))
            lastRequest = android.os.SystemClock.elapsedRealtime()
            val coordinates = locations.joinToString("|") { "${it.latitude},${it.longitude}" }
            val json = JSONObject(TrailNetwork.get("https://api.opentopodata.org/v1/ned10m,mapzen?locations=" + URLEncoder.encode(coordinates, "UTF-8")))
            if (json.optString("status") != "OK") throw IOException("Couldn't load elevation. Try again.")
            val values = json.getJSONArray("results")
            if (values.length() != samples.size) throw IOException("Incomplete elevation response.")
            val raw = samples.mapIndexed { index, sample -> sample.copy(meters = values.getJSONObject(index).numberOrNull("elevation")) }
            val smoothed = raw.mapIndexed { index, sample ->
                if (sample.meters == null || index == 0 || index == raw.lastIndex || raw[index - 1].segment != sample.segment || raw[index + 1].segment != sample.segment) sample
                else sample.copy(meters = raw.subList(index - 1, index + 2).mapNotNull { it.meters }.sorted().let { it[it.size / 2] })
            }
            val datasets = (0 until values.length()).mapNotNull { values.getJSONObject(it).textOrNull("dataset") }.distinct()
            val source = datasets.joinToString(" + ") { if (it == "ned10m") "USGS NED 10 m" else if (it == "mapzen") "Mapzen terrain" else it }
            val profile = ElevationProfile(smoothed, source)
            if (profile.minimum == null) throw IOException("No elevation samples for this route.")
            file(trail).writeText(profile.toJson().toString())
            profile
        }
    }
}
