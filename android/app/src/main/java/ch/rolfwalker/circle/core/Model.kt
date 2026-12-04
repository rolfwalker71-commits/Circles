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
)

@Serializable
data class JoinResult(val token: String, val memberId: Int, val role: String)

@Serializable
data class Invite(val link: String, val qr: String, val expiresAt: String)

@Serializable
data class LiveMessage(val type: String, val memberId: Int? = null, val position: Position? = null)
