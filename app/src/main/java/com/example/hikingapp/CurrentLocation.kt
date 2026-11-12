package com.example.hikingapp

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.location.Location
import android.os.CancellationSignal
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun hasLocationPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(
    context, Manifest.permission.ACCESS_COARSE_LOCATION
) == PackageManager.PERMISSION_GRANTED

data class LocationFix(val point: Coordinates, val accuracy: Float, val timeMillis: Long,
    val altitude: Double? = null, val altitudeReference: String? = null, val bearing: Float? = null)

fun locationProvider(context: Context, manager: LocationManager): String {
    if (!hasLocationPermission(context)) throw SecurityException("Allow location access to find nearby hikes.")
    if (!LocationManagerCompat.isLocationEnabled(manager)) {
        throw IllegalStateException("Turn on your phone's location, then try again.")
    }
    val precise = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return listOf(LocationManager.GPS_PROVIDER, "fused", LocationManager.NETWORK_PROVIDER)
        .firstOrNull {
            (precise || it != LocationManager.GPS_PROVIDER) &&
                LocationManagerCompat.hasProvider(manager, it) && manager.isProviderEnabled(it)
        } ?: throw IllegalStateException("Check your location settings.")
}

fun Location.toFix(): LocationFix {
    val seaLevel = Build.VERSION.SDK_INT >= 34 && hasMslAltitude() && hasMslAltitudeAccuracy() && mslAltitudeAccuracyMeters <= 20
    val altitude = when {
        seaLevel -> mslAltitudeMeters
        hasAltitude() && hasVerticalAccuracy() && verticalAccuracyMeters <= 20 -> altitude
        else -> null
    }?.takeIf { it.isFinite() }
    return LocationFix(Coordinates(latitude, longitude), accuracy, elapsedRealtimeNanos / 1_000_000,
        altitude, if (altitude == null) null else if (seaLevel) "GPS · sea level" else "GPS · WGS84",
        bearing.takeIf { hasBearing() && it.isFinite() && hasSpeed() && speed >= 0.5f &&
            (!hasBearingAccuracy() || bearingAccuracyDegrees <= 45f) })
}

suspend fun currentFix(context: Context): LocationFix {
    val manager = context.getSystemService(LocationManager::class.java)
    val provider = locationProvider(context, manager)
    return withTimeoutOrNull(20_000) {
        suspendCancellableCoroutine { continuation ->
            val cancellation = CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, cancellation,
                    ContextCompat.getMainExecutor(context)) { location ->
                    if (continuation.isActive) continuation.resume(location?.toFix())
                }
            } catch (exception: SecurityException) {
                if (continuation.isActive) continuation.resumeWithException(exception)
            }
        }
    } ?: throw IllegalStateException("Couldn't get your location. Check location settings and try again.")
}
