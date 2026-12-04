package ch.rolfwalker.circle.tracking

import android.Manifest
import android.content.Context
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
