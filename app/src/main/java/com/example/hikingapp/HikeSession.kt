package com.example.hikingapp

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class TrackPoint(val point: Coordinates, val elapsed: Long, val altitude: Double?, val segment: Int)

data class HikeSession(
    val trail: Trail?,
    val startedAt: Long,
    val elapsedMillis: Long = 0,
    val runningSince: Long? = null,
    val distanceMeters: Double? = null,
    val movingMillis: Long = 0,
    val minElevation: Double? = null,
    val maxElevation: Double? = null,
    val altitudeReference: String? = null,
    val fastestPace: Double? = null,
    val slowestPace: Double? = null,
    val track: List<TrackPoint> = emptyList(),
    val paceDistance: Double = 0.0,
    val paceMillis: Long = 0,
    val offlineAreaId: String? = trail?.id,
    val navigation: HikeProgress = HikeProgress()
) {
    val name get() = trail?.name ?: "Free hike"
    val paused get() = runningSince == null
    val recordedSegments get() = track.groupBy { it.segment }.values.map { points -> points.map { it.point } }.filter { it.size >= 2 }
    fun averagePace(elapsed: Long) = distanceMeters?.takeIf { it >= 10 }?.let { elapsed / it }
    fun elapsedAt(now: Long) = elapsedMillis + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)
    fun pause(now: Long) = copy(elapsedMillis = elapsedAt(now), runningSince = null, paceDistance = 0.0, paceMillis = 0)
    fun resume(now: Long) = if (paused) copy(runningSince = now) else this

    fun record(fix: LocationFix, previous: LocationFix?, segment: Int): HikeSession {
        val distance = previous?.point?.distanceTo(fix.point) ?: 0.0
        val duration = previous?.let { (fix.timeMillis - it.timeMillis).coerceAtLeast(0) } ?: 0L
        val windowDistance = (if (previous == null) 0.0 else paceDistance) + distance
        val windowTime = (if (previous == null) 0 else paceMillis) + duration
        val pace = if (windowTime >= 60_000 && windowDistance >= 30) windowTime / windowDistance else null
        val altitude = fix.altitude?.takeIf {
            (altitudeReference == null || altitudeReference == fix.altitudeReference) &&
                (previous?.altitude == null || duration == 0L || abs(it - previous.altitude) <= 3 * duration / 1000.0)
        }
        return copy(
            distanceMeters = (distanceMeters ?: 0.0) + distance,
            movingMillis = movingMillis + duration,
            minElevation = altitude?.let { minOf(minElevation ?: it, it) } ?: minElevation,
            maxElevation = altitude?.let { maxOf(maxElevation ?: it, it) } ?: maxElevation,
            altitudeReference = altitudeReference ?: fix.altitudeReference.takeIf { altitude != null },
            fastestPace = pace?.let { minOf(fastestPace ?: it, it) } ?: fastestPace,
            slowestPace = pace?.let { maxOf(slowestPace ?: it, it) } ?: slowestPace,
            paceDistance = if (pace != null) 0.0 else windowDistance,
            paceMillis = if (pace != null) 0 else windowTime,
            track = track + TrackPoint(fix.point, elapsedAt(fix.timeMillis), altitude, segment)
        )
    }

    fun toJson(now: Long): JSONObject = JSONObject().put("trail", trail?.toJson()).put("startedAt", startedAt)
        .put("offlineAreaId", offlineAreaId)
        .put("navigation", JSONObject().put("distanceAtStart", navigation.distanceAtStart)
            .put("furthestMeters", navigation.furthestMeters).put("end", navigation.end.name).put("reversed", navigation.reversed))
        .put("elapsedMillis", elapsedAt(now)).put("distanceMeters", distanceMeters)
        .put("movingMillis", movingMillis).put("minElevation", minElevation).put("maxElevation", maxElevation)
        .put("altitudeReference", altitudeReference).put("fastestPace", fastestPace).put("slowestPace", slowestPace)
        .put("track", JSONArray(track.map { JSONArray().put(it.point.latitude).put(it.point.longitude)
            .put(it.elapsed).put(it.altitude ?: JSONObject.NULL).put(it.segment) }))
}

fun sessionFromJson(json: String): HikeSession? = runCatching {
    JSONObject(json).let {
        val track = it.optJSONArray("track") ?: JSONArray()
        HikeSession(it.optJSONObject("trail")?.let(::trailFromJson), it.getLong("startedAt"),
            it.getLong("elapsedMillis"), distanceMeters = it.numberOrNull("distanceMeters"),
            movingMillis = it.optLong("movingMillis"), minElevation = it.numberOrNull("minElevation"), maxElevation = it.numberOrNull("maxElevation"),
            altitudeReference = it.textOrNull("altitudeReference"), fastestPace = it.numberOrNull("fastestPace"), slowestPace = it.numberOrNull("slowestPace"),
            track = List(track.length()) { index -> track.getJSONArray(index).let { point ->
                TrackPoint(Coordinates(point.getDouble(0), point.getDouble(1)), point.getLong(2),
                    point.optDouble(3).takeIf { value -> value.isFinite() }, point.getInt(4))
            } }, offlineAreaId = it.textOrNull("offlineAreaId") ?: it.optJSONObject("trail")?.optString("id"),
            navigation = it.optJSONObject("navigation")?.let { progress ->
                HikeProgress(progress.numberOrNull("distanceAtStart"), progress.numberOrNull("furthestMeters") ?: 0.0,
                    TrailEnd.entries.find { end -> end.name == progress.optString("end") } ?: TrailEnd.AHEAD,
                    reversed = progress.optBoolean("reversed"))
            } ?: HikeProgress())
    }
}.getOrNull()

fun decodeTrips(json: String): List<HikeSession> = runCatching {
    val values = JSONArray(json)
    (0 until values.length()).mapNotNull { sessionFromJson(values.getJSONObject(it).toString()) }
}.getOrDefault(emptyList())
