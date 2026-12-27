package ch.rolfwalker.circle.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener

class ApiException(val status: Int, message: String) : IOException(message)

object Api {
    private val client = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()
    private val socketClient = client.newBuilder().callTimeout(0, TimeUnit.SECONDS).pingInterval(25, TimeUnit.SECONDS).build()
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Serializable private data class JoinBody(val code: String, val model: String)
    @Serializable private data class PositionsBody(val positions: List<Position>)
    @Serializable private data class InviteBody(val name: String, val role: String)
    @Serializable private data class ErrorBody(val error: String? = null, val message: String? = null)

    @Serializable private data class PlaceBody(val name: String, val icon: String, val lat: Double, val lon: Double, val radius: Int)

    /** The server answers an address it does not know with "Route GET:… not found": it is older than the app. */
    internal fun errorText(status: Int, error: String?, message: String?): String = when {
        status == 404 && message?.startsWith("Route ") == true ->
            "Dafür ist der Server noch zu alt. Bitte den Server aktualisieren."
        else -> error ?: "Serverfehler $status"
    }

    private suspend fun call(
        url: String,
        token: String?,
        body: String? = null,
        method: String = if (body == null) "GET" else "POST",
    ): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply {
            if (token != null) header("Authorization", "Bearer $token")
            method(method, body?.toRequestBody("application/json".toMediaType()))
        }.build()
        client.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) {
                val body = runCatching { json.decodeFromString<ErrorBody>(text) }.getOrNull()
                throw ApiException(response.code, errorText(response.code, body?.error, body?.message))
            }
            text
        }
    }

    suspend fun join(link: JoinLink, model: String): JoinResult =
        json.decodeFromString(call("${link.server}/api/join", null, json.encodeToString(JoinBody(link.code, model))))

    suspend fun circle(account: Account): CircleState =
        json.decodeFromString(call("${account.server}/api/circle", account.token))

    @Serializable private data class PositionsResult(val pausedUntil: String? = null)
    @Serializable private data class EventsResult(val events: List<Event>)
    @Serializable private data class WatchEntry(val memberId: Int, val arrival: Boolean, val departure: Boolean)
    @Serializable private data class WatchBody(val watch: List<WatchEntry>)

    /** Returns the end of a running pause, if there is one. */
    suspend fun send(account: Account, positions: List<Position>): String? = json.decodeFromString<PositionsResult>(
        call("${account.server}/api/positions", account.token, json.encodeToString(PositionsBody(positions))),
    ).pausedUntil

    suspend fun events(account: Account, after: Int): List<Event> =
        json.decodeFromString<EventsResult>(call("${account.server}/api/events?after=$after", account.token)).events

    @Serializable private data class ReportBody(val kind: String, val position: Where? = null)
    @Serializable private data class HistoryResult(val segments: List<Segment>)
    @Serializable private data class LocateResult(val woken: Int)

    /** [kind] is "sos" or "checkin". */
    suspend fun report(account: Account, kind: String, here: Where? = null) {
        call("${account.server}/api/events", account.token, json.encodeToString(ReportBody(kind, here)))
    }

    @Serializable private data class SearchResult(val results: List<Found>)
    @Serializable private data class PreviewBody(val to: LatLon, val mode: String, val from: LatLon? = null)

    /** Tells the others that the person is on the way. */
    suspend fun startTrip(account: Account, trip: TripRequest) {
        call("${account.server}/api/me/trip", account.token, json.encodeToString(trip), "PUT")
    }

    suspend fun searchDestination(account: Account, text: String, near: LatLon?): List<Found> {
        val bias = near?.let { "&lat=${it.lat}&lon=${it.lon}" }.orEmpty()
        val query = java.net.URLEncoder.encode(text, "UTF-8")
        return json.decodeFromString<SearchResult>(call("${account.server}/api/route/search?q=$query$bias", account.token)).results
    }

    suspend fun previewRoute(account: Account, to: LatLon, mode: String, from: LatLon?): Route =
        json.decodeFromString(
            call("${account.server}/api/route/preview", account.token, json.encodeToString(PreviewBody(to, mode, from))),
        )

    /** The route of somebody's running trip. */
    suspend fun route(account: Account, memberId: Int): Route =
        json.decodeFromString(call("${account.server}/api/members/$memberId/route", account.token))

    suspend fun endTrip(account: Account) {
        call("${account.server}/api/me/trip", account.token, method = "DELETE")
    }

    suspend fun history(account: Account, memberId: Int, from: String, to: String): List<Segment> =
        json.decodeFromString<HistoryResult>(
            call("${account.server}/api/members/$memberId/history?from=$from&to=$to", account.token),
        ).segments

    /** Asks the phone of a person for a fresh position. Returns how many devices could be woken. */
    suspend fun locate(account: Account, memberId: Int): Int =
        json.decodeFromString<LocateResult>(call("${account.server}/api/members/$memberId/locate", account.token, "{}")).woken

    /** 0 minutes ends the pause. Returns the end of the pause. */
    suspend fun pause(account: Account, minutes: Int): String? {
        val body = JsonObject(mapOf("minutes" to JsonPrimitive(minutes))).toString()
        return json.decodeFromString<PositionsResult>(call("${account.server}/api/me/pause", account.token, body, "PUT")).pausedUntil
    }

    suspend fun subscribe(account: Account, placeId: Int, watch: List<Subscription>) {
        val body = json.encodeToString(WatchBody(watch.map { WatchEntry(it.memberId, it.arrival, it.departure) }))
        call("${account.server}/api/places/$placeId/subscriptions", account.token, body, "PUT")
    }

    suspend fun setPushToken(account: Account, token: String) {
        val body = JsonObject(mapOf("token" to JsonPrimitive(token))).toString()
        call("${account.server}/api/me/push", account.token, body, "PUT")
    }

    suspend fun invite(account: Account, name: String, role: String): Invite =
        json.decodeFromString(call("${account.server}/api/invites", account.token, json.encodeToString(InviteBody(name, role))))

    /** [avatar] null shows the initials. Built by hand because the null must be sent. */
    suspend fun setAvatar(account: Account, avatar: String?) {
        val body = JsonObject(mapOf("avatar" to JsonPrimitive(avatar))).toString()
        call("${account.server}/api/me", account.token, body, "PUT")
    }

    /** Uploads an own photo (JPEG, already scaled). */
    suspend fun uploadAvatar(account: Account, jpeg: ByteArray) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${account.server}/api/me/avatar-image")
            .header("Authorization", "Bearer ${account.token}")
            .put(jpeg.toRequestBody("image/jpeg".toMediaType())).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val body = runCatching { json.decodeFromString<ErrorBody>(response.body.string()) }.getOrNull()
                throw ApiException(response.code, errorText(response.code, body?.error, body?.message))
            }
        }
    }

    suspend fun avatarImage(account: Account, memberId: Int): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${account.server}/api/members/$memberId/avatar")
            .header("Authorization", "Bearer ${account.token}").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException(response.code, "Kein Bild")
            response.body.bytes()
        }
    }

    /** Administrators only: removes a person with devices and history. */
    suspend fun removeMember(account: Account, memberId: Int) {
        call("${account.server}/api/members/$memberId", account.token, method = "DELETE")
    }

    /** Creates the place (id 0) or changes an existing one. */
    suspend fun savePlace(account: Account, place: Place) {
        val body = json.encodeToString(PlaceBody(place.name, place.icon, place.lat, place.lon, place.radius))
        if (place.id == 0) {
            call("${account.server}/api/places", account.token, body)
        } else {
            call("${account.server}/api/places/${place.id}", account.token, body, "PUT")
        }
    }

    suspend fun deletePlace(account: Account, id: Int) {
        call("${account.server}/api/places/$id", account.token, method = "DELETE")
    }

    fun live(account: Account, listener: WebSocketListener): WebSocket = socketClient.newWebSocket(
        Request.Builder().url("${account.server}/api/ws").header("Authorization", "Bearer ${account.token}").build(),
        listener,
    )
}
