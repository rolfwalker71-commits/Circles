package ch.rolfwalker.circle.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import ch.rolfwalker.circle.ui.personMarker
import ch.rolfwalker.circle.ui.Spot
import ch.rolfwalker.circle.core.Position
import ch.rolfwalker.circle.core.Member
import android.net.Uri
import android.graphics.Bitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ch.rolfwalker.circle.CircleApp
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Event
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.NoticeKind
import ch.rolfwalker.circle.core.wanted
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
        // All messages first, so that none waits for a map to load.
        events.forEach { show(app, it, null) }
        events.lastOrNull()?.let { app.session.lastEventId = it.id }
        events.takeLast(3).forEach { addPicture(app, it) }
    }

    /** One Android channel per kind, so that sound and display can be set for each of them. */
    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        // The single channel of earlier versions.
        manager.deleteNotificationChannel("events")
        manager.createNotificationChannel(
            NotificationChannel("sos", "SOS", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
        )
        NoticeKind.entries.forEach {
            manager.createNotificationChannel(NotificationChannel(it.kind, it.label, NotificationManager.IMPORTANCE_DEFAULT))
        }
        manager.createNotificationChannel(NotificationChannel("other", "Sonstiges", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private suspend fun addPicture(context: Context, event: Event) {
        val lat = event.lat ?: return
        val lon = event.lon ?: return
        val person = Member(
            event.memberId, event.memberName, "member", event.avatar,
            position = Position(java.time.Instant.now().toString(), lat, lon, event.accuracy ?: 0f),
        )
        val picture = runCatching {
            eventPicture(context, lat, lon, event.accuracy ?: 0f, personMarker(context, person))
        }.getOrNull() ?: return
        // Not if it has been swiped away meanwhile.
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.activeNotifications.any { it.id == 1000 + event.id }) show(context, event, picture)
    }

    @SuppressLint("MissingPermission")
    private fun show(context: Context, event: Event, picture: Bitmap?) {
        val manager = NotificationManagerCompat.from(context)
        val allowed = android.os.Build.VERSION.SDK_INT < 33 || Tracking.granted(context, Manifest.permission.POST_NOTIFICATIONS)
        if (!allowed || !wanted(event.kind, Choices.off(context))) return
        val sos = event.kind == "sos"
        createChannels(context)
        val channel = if (sos) "sos" else NoticeKind.entries.firstOrNull { it.kind == event.kind }?.kind ?: "other"
        val at = Format.parse(event.time)
        val lat = event.lat
        val lon = event.lon
        val show = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (lat != null && lon != null) {
            show.putExtra(Spot.LAT, lat).putExtra(Spot.LON, lon)
                .putExtra(Spot.TITLE, "${eventTitle(event)} · ${Format.clock(at)}")
        }
        val open = PendingIntent.getActivity(context, event.id, show, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = when {
            lat == null -> if (sos) "Kein Standort bekannt." else null
            else -> "Tippe für die genaue Position" + (event.accuracy?.let { " (± ${it.toInt()} m)" } ?: "")
        }
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(eventTitle(event))
            .setContentText(text)
            .setWhen(at.toEpochMilli())
            .setShowWhen(true)
            .setCategory(if (sos) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(open)
            .setAutoCancel(true)
            // The second post with the map must not ring again.
            .setOnlyAlertOnce(true)
        if (lat != null && lon != null) {
            val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(event.memberName)})"))
            builder.addAction(0, "In Karten öffnen", PendingIntent.getActivity(context, event.id, geo, PendingIntent.FLAG_IMMUTABLE))
        }
        if (picture != null) {
            builder.setLargeIcon(picture)
                .setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?))
        }
        manager.notify(1000 + event.id, builder.build())
    }
}
