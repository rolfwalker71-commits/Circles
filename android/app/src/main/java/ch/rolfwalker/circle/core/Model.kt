package ch.rolfwalker.circle.core

import kotlinx.serialization.Serializable

@Serializable
data class Position(
    val time: String,
    val lat: Double,
    val lon: Double,
    val accuracy: Float,
    val speed: Float? = null,
    val battery: Int? = null,
    val charging: Boolean? = null,
)

@Serializable
data class Member(
    val id: Int,
    val name: String,
    val role: String,
    val avatar: String? = null,
    val lastSeenAt: String? = null,
    val position: Position? = null,
    val pausedUntil: String? = null,
    val trip: Trip? = null,
)

/** "On my way to [to]", expected at [eta]. */
@Serializable
data class Trip(
    val to: String,
    val eta: String,
    val since: String? = null,
    /** Destination and route data; null for a trip with a time entered by hand. */
    val lat: Double? = null,
    val lon: Double? = null,
    val mode: String? = null,
    val metres: Int? = null,
    val delaySeconds: Int? = null,
    /** When the server last calculated the route. */
    val routedAt: String? = null,
)

/** A search hit of the server (TomTom). */
@Serializable
data class Found(val name: String, val address: String = "", val lat: Double, val lon: Double)

/** A calculated route; [points] are [lat, lon] pairs. */
@Serializable
data class Route(
    val metres: Int = 0,
    val seconds: Int = 0,
    val delaySeconds: Int = 0,
    val points: List<List<Double>> = emptyList(),
)

@Serializable
data class LatLon(val lat: Double, val lon: Double)

/**
 * What "on my way" sends: either [minutes] entered by hand, or a [destination] the server routes to.
 * [recipients] null means the whole circle.
 */
@Serializable
data class TripRequest(
    val to: String,
    val alertMinutes: Int,
    val minutes: Int? = null,
    val destination: LatLon? = null,
    val from: LatLon? = null,
    val mode: String? = null,
    val recipients: List<Int>? = null,
)

@Serializable
data class Place(
    val id: Int = 0,
    val name: String,
    val icon: String,
    val lat: Double,
    val lon: Double,
    val radius: Int = 150,
)

@Serializable
data class CircleState(
    val name: String,
    val me: Int,
    val retentionDays: Int,
    val members: List<Member>,
    val places: List<Place> = emptyList(),
    val subscriptions: List<Subscription> = emptyList(),
    /** True if the server can calculate routes. */
    val routing: Boolean = false,
)

/** What this person wants to be told about: [memberId] arriving at or leaving [placeId]. */
@Serializable
data class Subscription(val placeId: Int = 0, val memberId: Int, val arrival: Boolean, val departure: Boolean)

@Serializable
data class Event(
    val id: Int,
    val kind: String,
    val memberId: Int,
    val memberName: String,
    val placeName: String? = null,
    val battery: Int? = null,
    val time: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null,
    val avatar: String? = null,
    /** Expected arrival of a "trip" event. */
    val eta: String? = null,
)

/** Where somebody was when they pressed "arrived" or SOS. */
@Serializable
data class Where(val lat: Double, val lon: Double, val accuracy: Float)

/** One part of a day: a stay somewhere, or the way between two stays. */
@Serializable
data class Segment(
    val type: String,
    val from: String,
    val to: String,
    val lat: Double? = null,
    val lon: Double? = null,
    val placeName: String? = null,
    val metres: Int? = null,
    val points: List<List<Double>> = emptyList(),
)

@Serializable
data class JoinResult(val token: String, val memberId: Int, val role: String)

@Serializable
data class Invite(val link: String, val qr: String, val expiresAt: String)

@Serializable
data class LiveMessage(val type: String, val memberId: Int? = null, val position: Position? = null)
