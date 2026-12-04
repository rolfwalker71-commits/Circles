package ch.rolfwalker.circle.tracking

import android.Manifest
import android.content.Context
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import com.google.android.gms.tasks.Task
import com.google.android.gms.location.Priority
import com.google.android.gms.location.LocationServices
import ch.rolfwalker.circle.core.Where
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Uploader
import ch.rolfwalker.circle.notify.Notifier
import ch.rolfwalker.circle.widget.Widgets
import java.util.concurrent.TimeUnit

object Tracking {
    fun granted(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasLocation(context: Context) = granted(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasBackgroundLocation(context: Context) = granted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    fun ignoresBatteryOptimizations(context: Context) =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /** Starts the location service if this device is logged in and allowed to; safe to call repeatedly. */
    fun start(context: Context) {
        if (context.circle.session.account.value == null || !hasLocation(context)) return
        runCatching { ContextCompat.startForegroundService(context, Intent(context, TrackingService::class.java)) }
            .onFailure { Log.w("Circle", "Dienst konnte nicht gestartet werden", it) }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "watchdog",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<Watchdog>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, TrackingService::class.java))
        WorkManager.getInstance(context).cancelUniqueWork("watchdog")
    }
}

/** Delivers waiting positions and restarts the service if the system has ended it. */
class Watchdog(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!Uploader.flush(applicationContext.circle)) {
            Tracking.stop(applicationContext)
        } else {
            Notifier.sync(applicationContext.circle)
            Widgets.refresh(applicationContext)
            if (Tracking.hasBackgroundLocation(applicationContext)) Tracking.start(applicationContext)
        }
        return Result.success()
    }
}

/**
 * Where this phone is, for "arrived" and SOS. Waits a few seconds at most: a message without a
 * position is better than one that is late.
 */
@SuppressLint("MissingPermission")
suspend fun here(context: Context): Where? {
    if (!Tracking.hasLocation(context)) return null
    val client = LocationServices.getFusedLocationProviderClient(context)
    val last = withTimeoutOrNull(1000) { client.lastLocation.value() }
    val recent = last?.takeIf { System.currentTimeMillis() - it.time < 2 * 60_000 }
    val found = recent
        ?: withTimeoutOrNull(3000) { client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).value() }
    return found?.takeIf { it.hasAccuracy() }?.let { Where(it.latitude, it.longitude, it.accuracy) }
}

private suspend fun <T> Task<T>.value(): T? = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { continuation.resume(if (it.isSuccessful) it.result else null) }
}
