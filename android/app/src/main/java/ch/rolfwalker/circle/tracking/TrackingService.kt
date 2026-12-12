package ch.rolfwalker.circle.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.notify.Notifier
import ch.rolfwalker.circle.widget.Widgets
import ch.rolfwalker.circle.core.Position
import ch.rolfwalker.circle.core.Uploader
import ch.rolfwalker.circle.ui.MainActivity
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class TrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val detector = MotionDetector()
    private val locations by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private var requestedMoving: Boolean? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::record)
            request()
            deliver()
        }
    }

    private val transitions by lazy {
        PendingIntent.getBroadcast(
            this, 1, Intent(this, ActivityReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (circle.session.account.value == null || !Tracking.hasLocation(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(this, 1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } catch (e: Exception) {
            // The system may refuse a start from the background; the next app start tries again.
            Log.w("Circle", "Vordergrunddienst abgelehnt", e)
            stopSelf()
            return START_NOT_STICKY
        }
        val fresh = running == null
        if (fresh) watchActivity()
        running = this
        refresh()
        if (fresh) locateNow()
        return START_STICKY
    }

    private val handler = Handler(Looper.getMainLooper())
    private val resume = Runnable { refresh() }
    private var wasPaused = false

    /** Applies the pause state: no location updates while paused, and on again by itself afterwards. */
    fun refresh() {
        handler.removeCallbacks(resume)
        val session = circle.session
        val paused = session.paused
        getSystemService(NotificationManager::class.java).notify(1, notification())
        request()
        if (paused) {
            handler.postDelayed(resume, session.pausedUntil - System.currentTimeMillis() + 1000)
        } else if (wasPaused) {
            locateNow()
        }
        wasPaused = paused
    }

    override fun onDestroy() {
        handler.removeCallbacks(resume)
        running = null
        locations.removeLocationUpdates(callback)
        if (Tracking.granted(this, Manifest.permission.ACTIVITY_RECOGNITION)) removeActivityUpdates()
        scope.cancel()
        super.onDestroy()
    }

    fun onActivity(still: Boolean) {
        detector.onActivity(still)
        request()
    }

    private var lastSync = 0L

    /** Uploads what is waiting, and now and then looks for news in case a push did not arrive. */
    private fun deliver() {
        scope.launch {
            if (!Uploader.flush(circle)) {
                stopSelf()
            } else if (System.currentTimeMillis() - lastSync > 60_000) {
                lastSync = System.currentTimeMillis()
                Notifier.sync(circle)
                Widgets.refresh(circle)
            }
        }
    }

    /**
     * Asks for one accurate fix right away. A phone lying still only gets coarse, infrequent updates,
     * so without this the others would see nothing for minutes after joining or restarting.
     */
    @SuppressLint("MissingPermission")
    fun locateNow() {
        if (circle.session.paused) return
        locations.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).addOnSuccessListener { location ->
            if (location == null || running !== this) return@addOnSuccessListener
            record(location)
            deliver()
        }
    }

    /** (Re)configures the location updates whenever the motion state changes. */
    @SuppressLint("MissingPermission")
    private fun request() {
        if (circle.session.paused) {
            locations.removeLocationUpdates(callback)
            requestedMoving = null
            return
        }
        val moving = detector.moving
        if (moving == requestedMoving) return
        requestedMoving = moving
        val request = if (moving) {
            // Every few seconds, but only if the phone has moved: standing at a red light costs almost nothing.
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000)
                .setMinUpdateIntervalMillis(3_000)
                .setMinUpdateDistanceMeters(8f)
        } else {
            LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 5 * 60_000).setMinUpdateIntervalMillis(60_000)
        }.build()
        locations.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    private fun record(location: Location) {
        if (circle.session.paused || !location.hasAccuracy() || location.accuracy > 1000) return
        val speed = if (location.hasSpeed()) location.speed.coerceAtLeast(0f) else null
        detector.onFix(Fix(location.time, location.latitude, location.longitude, location.accuracy, speed))
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        circle.queue.add(
            Position(
                time = Instant.ofEpochMilli(location.time).toString(),
                lat = location.latitude,
                lon = location.longitude,
                accuracy = location.accuracy,
                speed = speed,
                battery = if (level >= 0 && scale > 0) level * 100 / scale else null,
                charging = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)?.let { it != 0 },
            ),
        )
    }

    @SuppressLint("MissingPermission")
    private fun watchActivity() {
        if (!Tracking.granted(this, Manifest.permission.ACTIVITY_RECOGNITION)) return
        val list = listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map {
            ActivityTransition.Builder().setActivityType(DetectedActivity.STILL).setActivityTransition(it).build()
        }
        ActivityRecognition.getClient(this).requestActivityTransitionUpdates(ActivityTransitionRequest(list), transitions)
    }

    @SuppressLint("MissingPermission")
    private fun removeActivityUpdates() {
        ActivityRecognition.getClient(this).removeActivityTransitionUpdates(transitions)
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("tracking", "Standortfreigabe", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "tracking")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                if (circle.session.paused) {
                    "Standortfreigabe pausiert bis ${Format.clock(Instant.ofEpochMilli(circle.session.pausedUntil))}"
                } else {
                    "Circle teilt deinen Standort"
                },
            )
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        /** Set while the service runs in this process. */
        @Volatile
        var running: TrackingService? = null
            private set
    }
}
