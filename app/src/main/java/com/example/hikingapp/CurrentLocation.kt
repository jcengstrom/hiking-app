package com.example.hikingapp

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

fun hasLocationPermission(context: Context): Boolean = ContextCompat.checkSelfPermission(
    context, Manifest.permission.ACCESS_COARSE_LOCATION
) == PackageManager.PERMISSION_GRANTED

data class LocationFix(val point: Coordinates, val accuracy: Float, val timeMillis: Long)

suspend fun currentFix(context: Context): LocationFix {
    if (!hasLocationPermission(context)) throw SecurityException("Allow location access to find nearby hikes.")
    val manager = context.getSystemService(LocationManager::class.java)
    if (!LocationManagerCompat.isLocationEnabled(manager)) {
        throw IllegalStateException("Turn on your phone's location, then try again.")
    }
    val precise = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val provider = listOf(LocationManager.GPS_PROVIDER, "fused", LocationManager.NETWORK_PROVIDER)
        .firstOrNull {
            (precise || it != LocationManager.GPS_PROVIDER) &&
                LocationManagerCompat.hasProvider(manager, it) && manager.isProviderEnabled(it)
        } ?: throw IllegalStateException("Check your location settings.")
    return withTimeoutOrNull(20_000) {
        suspendCancellableCoroutine { continuation ->
            val cancellation = CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, provider, cancellation,
                ContextCompat.getMainExecutor(context)) { location ->
                if (continuation.isActive) continuation.resume(location?.let {
                    LocationFix(Coordinates(it.latitude, it.longitude), it.accuracy, it.elapsedRealtimeNanos / 1_000_000)
                })
            }
        }
    } ?: throw IllegalStateException("Couldn't get your location. Check location settings and try again.")
}
