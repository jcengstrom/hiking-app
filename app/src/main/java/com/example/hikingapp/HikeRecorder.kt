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
    private var segment = 0

    fun start(trail: Trail?, offlineAreaId: String?) {
        if (active != null || trail?.canNavigate == false) return
        active = HikeSession(trail, System.currentTimeMillis(), offlineAreaId = offlineAreaId)
        elapsed = 0
        remaining = null
        heading = null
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

    fun gap(reason: String) {
        if (lastFix != null) segment++
        lastFix = null
        remaining = null
        message = reason
    }

    fun accept(fix: LocationFix) {
        if (active?.paused != false || SystemClock.elapsedRealtime() - fix.timeMillis !in 0L..30_000L) return
        location = fix.point
        if (!fix.accuracy.isFinite() || fix.accuracy > 50 || fix.accuracy <= 0) {
            gap("Approximate location · timer running")
        } else {
            val previous = lastFix
            val distance = previous?.point?.distanceTo(fix.point)
            val seconds = previous?.let { (fix.timeMillis - it.timeMillis) / 1000.0 }
            when {
                previous == null -> { active = active?.record(fix, null, segment); lastFix = fix; heading = fix.bearing ?: heading }
                seconds == null || seconds <= 0 -> return
                seconds > 30 || (distance ?: 0.0) / seconds > 4 -> { gap("Waiting for GPS · timer running"); tick(); checkpoint(); return }
                distance != null && distance >= maxOf(5.0, (fix.accuracy + previous.accuracy) / 2.0) -> {
                    active = active?.record(fix, previous, segment)
                    heading = fix.bearing ?: previous.point.bearingTo(fix.point)
                    lastFix = fix
                }
                fix.bearing != null -> heading = fix.bearing
            }
            remaining = active?.trail?.takeUnless { it.hasGaps }?.let { remainingOnRoute(it.path, fix.point) }
            val onRoute = active?.trail?.segments?.any { (routeProgress(it, fix.point)?.first ?: Double.MAX_VALUE) <= 60 } == true
            message = if (active?.trail == null || onRoute) "Recording · GPS ±${fix.accuracy.toInt()} m" else "Off route · timer running"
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
