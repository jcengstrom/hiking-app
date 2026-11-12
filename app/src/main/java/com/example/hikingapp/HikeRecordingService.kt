package com.example.hikingapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.*

class HikeRecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var recorder: HikeRecorder
    private lateinit var manager: LocationManager
    private var listening = false
    private var foreground = false
    private var timer: Job? = null
    private val listener = object : LocationListenerCompat {
        override fun onLocationChanged(location: Location) {
            recorder.accept(location.toFix())
            updateNotification()
        }
        override fun onProviderDisabled(provider: String) {
            stopLocation()
            recorder.gap("Turn on location · timer running")
        }
    }

    override fun onCreate() {
        super.onCreate()
        recorder = HikeRecorder.get(this)
        recorder.serviceRunning = true
        manager = getSystemService(LocationManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Hike recording", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == END) {
            stopLocation()
            recorder.finish()
            foreground = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent == null) recorder.restoreService()
        if (recorder.active == null || !hasLocationPermission(this)) {
            recorder.pause("Allow location access to resume recording")
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, 1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            foreground = true
        } catch (exception: RuntimeException) {
            recorder.pause("Open the app to resume recording")
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            PAUSE -> { stopLocation(); recorder.pause() }
            RESUME -> recorder.resume()
        }
        if (recorder.active?.paused == false) startLocation()
        updateNotification()
        if (timer == null) timer = scope.launch {
            var seconds = 0
            while (isActive) {
                recorder.tick()
                if (++seconds % 10 == 0) {
                    recorder.checkpoint()
                    if (recorder.active?.paused == false && !listening) startLocation()
                    updateNotification()
                }
                delay(1000)
            }
        }
        return START_STICKY
    }

    private fun startLocation() {
        if (listening) return
        try {
            val provider = locationProvider(this, manager)
            val request = LocationRequestCompat.Builder(5000).setMinUpdateIntervalMillis(2000)
                .setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
            LocationManagerCompat.requestLocationUpdates(manager, provider, request, ContextCompat.getMainExecutor(this), listener)
            listening = true
        } catch (exception: SecurityException) {
            recorder.pause("Allow location access to resume recording")
            foreground = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        } catch (exception: IllegalStateException) {
            recorder.gap("Turn on location · timer running")
        }
    }

    private fun stopLocation() {
        if (listening) manager.removeUpdates(listener)
        listening = false
    }

    private fun notification(): Notification {
        val hike = recorder.active
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(OPEN_RECORDING, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun action(command: String, id: Int) = PendingIntent.getService(this, id,
            Intent(this, HikeRecordingService::class.java).setAction(command), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val metric = getSharedPreferences("trailbound", Context.MODE_PRIVATE).getBoolean("metric", false)
        val distance = hike?.distanceMeters?.let { formatDistance(it, metric) } ?: "Waiting for GPS"
        val paused = hike?.paused != false
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_my_location)
            .setContentTitle(if (paused) "Hike paused" else "Recording your hike")
            .setContentText("${hike?.name.orEmpty()} · $distance")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setWhen(System.currentTimeMillis() - (hike?.elapsedAt(android.os.SystemClock.elapsedRealtime()) ?: 0))
            .setUsesChronometer(!paused).setShowWhen(!paused)
            .addAction(0, if (paused) "Resume" else "Pause", action(if (paused) RESUME else PAUSE, 1))
            .addAction(0, "End & save", action(END, 2)).build()
    }

    private fun updateNotification() {
        if (foreground && recorder.active != null) getSystemService(NotificationManager::class.java).notify(1, notification())
    }

    override fun onTaskRemoved(rootIntent: Intent?) { recorder.checkpoint() }

    override fun onDestroy() {
        stopLocation()
        scope.cancel()
        foreground = false
        recorder.serviceRunning = false
        if (recorder.active != null) recorder.pause(recorder.message)
        super.onDestroy()
    }

    companion object {
        const val RESUME = "com.example.hikingapp.RESUME"
        const val PAUSE = "com.example.hikingapp.PAUSE"
        const val END = "com.example.hikingapp.END"
        const val OPEN_RECORDING = "open_recording"
        private const val CHANNEL = "hike_recording"
    }
}
