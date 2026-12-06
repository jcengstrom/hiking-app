package com.example.hikingapp

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

class HikeRecorder private constructor(context: Context) {
    private val preferences = context.getSharedPreferences("trailbound", Context.MODE_PRIVATE)
    private val bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    var active by mutableStateOf(sessionFromJson(preferences.getString("active_hike", "") ?: "")); private set
    var trips by mutableStateOf(decodeTrips(preferences.getString("trips", "[]") ?: "[]")); private set
    var location by mutableStateOf<Coordinates?>(null)
    var elapsed by mutableLongStateOf(active?.elapsedMillis ?: 0); private set
    var remaining by mutableStateOf<Double?>(null); private set
    var heading by mutableStateOf<Float?>(null); private set
    var message by mutableStateOf("Waiting for GPS"); private set
    var serviceRunning = false
    private var lastFix: LocationFix? = null
    private var lastLocationTime = Long.MIN_VALUE
    private var segment = 0

    fun start(trail: Trail?, offlineAreaId: String?) {
        if (active != null || trail?.canNavigate == false) return
        active = HikeSession(trail, System.currentTimeMillis(), offlineAreaId = offlineAreaId)
        elapsed = 0
        remaining = null
        heading = null
        lastLocationTime = Long.MIN_VALUE
        checkpoint()
    }

    fun resume() {
        val hike = active?.takeIf { it.paused } ?: return
        active = hike.resume(SystemClock.elapsedRealtime())
        segment = (hike.track.lastOrNull()?.segment ?: -1) + 1
        lastFix = null
        message = "Waiting for GPS · timer running"
        checkpoint()
    }

    fun pause(reason: String = "Paused") {
        active = active?.pause(SystemClock.elapsedRealtime())
        lastFix = null
        message = reason
        tick()
        checkpoint()
    }

    fun finish() {
        pause()
        val finished = active ?: return
        trips = listOf(finished) + trips.filterNot { it.startedAt == finished.startedAt }
        active = null
        remaining = null
        preferences.edit(commit = true) {
            remove("active_hike")
            putString("trips", JSONArray(trips.map { it.toJson(0) }).toString())
        }
    }

    fun tick() { elapsed = active?.elapsedAt(SystemClock.elapsedRealtime()) ?: 0 }

    fun acknowledgeTrailEnd() {
        val hike = active?.takeIf { it.navigation.end == TrailEnd.REACHED } ?: return
        active = hike.copy(navigation = hike.navigation.copy(end = TrailEnd.ACKNOWLEDGED))
        checkpoint()
    }

    fun gap(reason: String) {
        if (lastFix != null) segment++
        lastFix = null
        remaining = null
        heading = null
        message = reason
    }

    fun accept(fix: LocationFix) {
        var hike = active?.takeUnless { it.paused } ?: return
        if (SystemClock.elapsedRealtime() - fix.timeMillis !in 0L..30_000L || fix.timeMillis <= lastLocationTime) return
        val previousLocationTime = lastLocationTime
        lastLocationTime = fix.timeMillis
        if (!fix.accuracy.isFinite() || fix.accuracy > 50 || fix.accuracy <= 0) {
            location = fix.point
            gap("Approximate location · timer running")
        } else {
            val previous = lastFix
            val moved = previous?.let {
                val distance = it.point.distanceTo(fix.point)
                val seconds = (fix.timeMillis - it.timeMillis) / 1000.0
                val uncertainty = (fix.accuracy + it.accuracy).coerceAtMost(20f)
                if (fix.timeMillis - previousLocationTime > 30_000 || (seconds <= 30 && distance > 4 * seconds + uncertainty)) {
                    gap("Waiting for GPS · timer running")
                    tick()
                    checkpoint()
                    return
                }
                distance >= maxOf(5.0, (fix.accuracy + it.accuracy) / 2.0)
            } ?: false
            location = fix.point
            val recordingPrevious = previous?.takeIf { fix.timeMillis - it.timeMillis <= 30_000L }
            if (recordingPrevious == null || moved) {
                if (recordingPrevious == null && previous != null) segment++
                hike = hike.record(fix, recordingPrevious, segment)
                lastFix = fix
            }
            val bearing = fix.bearing ?: recordingPrevious?.takeIf { moved }?.point?.bearingTo(fix.point)
            if (bearing != null) heading = smoothHeading(heading, bearing)

            val route = hike.trail?.navigationRoute
            if (route != null) {
                val progress = route.advance(hike.navigation, fix, hike.distanceMeters ?: 0.0)
                if (progress != hike.navigation) hike = hike.copy(navigation = progress)
                remaining = if (progress.end != TrailEnd.AHEAD) 0.0 else {
                    remainingOnRoute(route.pathFor(progress.reversed), fix.point, near = progress.furthestMeters.takeIf { progress.reachedStart })
                }
            }
            active = hike
            val onRoute = hike.trail?.segments?.any { (routeProgress(it, fix.point)?.first ?: Double.MAX_VALUE) <= 60 } == true
            message = if (hike.trail == null || onRoute) "Recording · GPS ±${fix.accuracy.toInt()} m" else "Off route · timer running"
        }
        tick()
        checkpoint()
    }

    fun checkpoint() {
        val hike = active ?: return
        val now = SystemClock.elapsedRealtime()
        val json = hike.toJson(now).put("recording", !hike.paused).put("checkpointTime", now).put("bootCount", bootCount)
        preferences.edit { putString("active_hike", json.toString()) }
    }

    fun restoreService() {
        val json = runCatching { JSONObject(preferences.getString("active_hike", "") ?: "") }.getOrNull() ?: return
        val hike = sessionFromJson(json.toString()) ?: return
        val now = SystemClock.elapsedRealtime()
        val checkpoint = json.optLong("checkpointTime", -1)
        if (json.optBoolean("recording") && bootCount >= 0 && json.optInt("bootCount", -2) == bootCount && checkpoint in 0..now) {
            active = hike.copy(elapsedMillis = hike.elapsedMillis + now - checkpoint)
            resume()
        }
    }

    companion object {
        @Volatile private var instance: HikeRecorder? = null
        fun get(context: Context): HikeRecorder = instance ?: synchronized(this) {
            instance ?: HikeRecorder(context.applicationContext).also { instance = it }
        }
    }
}
