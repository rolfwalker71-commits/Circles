package ch.rolfwalker.circle.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ch.rolfwalker.circle.CircleApp
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Event
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.eventTitle
import ch.rolfwalker.circle.tracking.Tracking
import ch.rolfwalker.circle.ui.MainActivity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Fetches news from the own server and shows them. Push, the running location service, the watchdog
 * and the open map all end up here, so that each event is shown exactly once.
 */
object Notifier {
    private val mutex = Mutex()

    suspend fun sync(app: CircleApp) = mutex.withLock {
        val account = app.session.account.value ?: return@withLock
        // Without a connection there is simply nothing new; the next occasion tries again.
        val events = runCatching { Api.events(account, app.session.lastEventId) }.getOrNull() ?: return@withLock
        events.forEach { show(app, it) }
        events.lastOrNull()?.let { app.session.lastEventId = it.id }
    }

    @SuppressLint("MissingPermission")
    private fun show(context: Context, event: Event) {
        val manager = NotificationManagerCompat.from(context)
        val allowed = android.os.Build.VERSION.SDK_INT < 33 || Tracking.granted(context, Manifest.permission.POST_NOTIFICATIONS)
        if (!allowed) return
        val sos = event.kind == "sos"
        val channel = if (sos) "sos" else "events"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                channel,
                if (sos) "SOS" else "Ankunft, Abfahrt und Akku",
                if (sos) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { if (sos) enableVibration(true) },
        )
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val at = Format.parse(event.time)
        manager.notify(
            1000 + event.id,
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(eventTitle(event))
                .setContentText(if (sos) "Tippe, um den Standort zu sehen." else null)
                .setWhen(at.toEpochMilli())
                .setShowWhen(true)
                .setCategory(if (sos) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
