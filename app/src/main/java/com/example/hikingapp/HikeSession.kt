package com.example.hikingapp

import org.json.JSONArray
import org.json.JSONObject

data class HikeSession(
    val trail: Trail,
    val startedAt: Long,
    val elapsedMillis: Long = 0,
    val runningSince: Long? = null,
    val distanceMeters: Double? = null
) {
    val paused get() = runningSince == null
    fun elapsedAt(now: Long) = elapsedMillis + (runningSince?.let { (now - it).coerceAtLeast(0) } ?: 0)
    fun pause(now: Long) = copy(elapsedMillis = elapsedAt(now), runningSince = null)
    fun resume(now: Long) = if (paused) copy(runningSince = now) else this
    fun toJson(now: Long) = JSONObject().put("trail", trail.toJson()).put("startedAt", startedAt)
        .put("elapsedMillis", elapsedAt(now)).put("distanceMeters", distanceMeters)
}

fun sessionFromJson(json: String): HikeSession? = runCatching {
    JSONObject(json).let {
        HikeSession(trailFromJson(it.getJSONObject("trail")), it.getLong("startedAt"),
            it.getLong("elapsedMillis"), distanceMeters = it.optDouble("distanceMeters").takeIf { value -> value.isFinite() })
    }
}.getOrNull()

fun decodeTrips(json: String): List<HikeSession> = runCatching {
    val values = JSONArray(json)
    (0 until values.length()).mapNotNull { sessionFromJson(values.getJSONObject(it).toString()) }
}.getOrDefault(emptyList())
