package ch.rolfwalker.circle.watch

import android.content.Context
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.CircleState
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.placeAt
import ch.rolfwalker.circle.shared.WatchPaths
import ch.rolfwalker.circle.shared.WatchPerson
import ch.rolfwalker.circle.shared.WatchPlace
import ch.rolfwalker.circle.core.LatLon
import ch.rolfwalker.circle.core.TripRequest
import ch.rolfwalker.circle.ui.applyPause
import ch.rolfwalker.circle.shared.WatchState
import ch.rolfwalker.circle.tracking.here
import ch.rolfwalker.circle.widget.Addresses
import ch.rolfwalker.circle.widget.Widgets
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.time.Instant
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Hands the circle to a paired watch. Phones without Wear OS services simply do nothing here. */
object WatchSync {
    suspend fun connected(context: Context): Boolean = runCatching {
        withTimeoutOrNull(3000) {
            suspendCancellableCoroutine { continuation ->
                Wearable.getNodeClient(context).connectedNodes.addOnCompleteListener {
                    continuation.resume(it.isSuccessful && it.result.isNotEmpty())
                }
            }
        }
    }.getOrNull() == true

    fun state(context: Context, circle: CircleState, now: Instant = Instant.now()) = WatchState(
        circle.name,
        circle.me,
        now.toEpochMilli(),
        people = circle.members.map { member ->
            val paused = member.pausedUntil?.let(Format::parse)?.isAfter(now) == true
            val position = member.position
            WatchPerson(
                id = member.id,
                name = member.name,
                where = position?.takeIf { !paused }
                    ?.let { placeAt(it, circle.places)?.name ?: Addresses.of(context, it) }.orEmpty(),
                time = position?.let { Format.parse(it.time).toEpochMilli() },
                lat = position?.lat,
                lon = position?.lon,
                battery = position?.battery,
                paused = paused,
            )
        },
        places = circle.places.map { WatchPlace(it.id, it.name) },
        pausedUntil = circle.members.firstOrNull { it.id == circle.me }?.pausedUntil
            ?.let(Format::parse)?.takeIf { it.isAfter(now) }?.toEpochMilli(),
        trip = circle.members.firstOrNull { it.id == circle.me }?.trip?.to,
    )

    fun send(context: Context, circle: CircleState) {
        runCatching {
            val request = PutDataMapRequest.create(WatchPaths.STATE)
            request.dataMap.putString(WatchPaths.KEY, Api.json.encodeToString(WatchState.serializer(), state(context, circle)))
            Wearable.getDataClient(context).putDataItem(request.asPutDataRequest().setUrgent())
        }
    }
}

/** Carries out what the watch asks for; the phone holds the login and knows where it is. */
class WatchListener : WearableListenerService() {
    override fun onRequest(nodeId: String, path: String, data: ByteArray): Task<ByteArray>? {
        if (path != WatchPaths.ACTION) return null
        val answer = TaskCompletionSource<ByteArray>()
        val action = String(data)
        val app = circle
        CoroutineScope(Dispatchers.IO).launch {
            val account = app.session.account.value
            val result = if (account == null) {
                "Am Handy nicht angemeldet"
            } else {
                runCatching {
                    if (action == WatchPaths.CHECKIN || action == WatchPaths.SOS) Api.report(account, action, here(app))
                    if (action.startsWith(WatchPaths.PAUSE)) {
                        applyPause(app, account, action.removePrefix(WatchPaths.PAUSE).toInt())
                    }
                    if (action == WatchPaths.TRIP_END) Api.endTrip(account)
                    else if (action.startsWith(WatchPaths.TRIP)) {
                        val place = Api.circle(account).places.first { it.id == action.removePrefix(WatchPaths.TRIP).toInt() }
                        val start = here(app)
                        Api.startTrip(
                            account,
                            TripRequest(
                                to = place.name,
                                alertMinutes = 10,
                                destination = LatLon(place.lat, place.lon),
                                from = start?.let { LatLon(it.lat, it.lon) },
                                mode = "car",
                            ),
                        )
                    }
                    // The watch gets the newest state in any case.
                    val loaded = Api.circle(account)
                    Widgets.publish(app, loaded)
                }.fold({ WatchPaths.OK }, { it.localizedMessage ?: "Server nicht erreichbar" })
            }
            answer.setResult(result.toByteArray())
        }
        return answer.task
    }
}
