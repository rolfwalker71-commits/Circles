package ch.rolfwalker.circle.core

import ch.rolfwalker.circle.shared.WatchPerson
import ch.rolfwalker.circle.shared.distanceText
import java.time.Instant
import java.time.ZoneId

/**
 * What a widget says about a person. Times are clock times, not "5 min ago": a widget is only redrawn
 * now and then, and a relative age would soon be wrong.
 */
data class PersonLines(
    /** Place, movement or street. */
    val headline: String,
    /** Street and town, if the headline says something else. */
    val street: String?,
    /** "Live · 10:34 · 2.7 km" */
    val status: String,
    /** The same without the distance, if there is one. */
    val distance: String?,
    /** Null without a position or during a pause. */
    val freshness: Freshness?,
    val battery: String?,
    val batteryLow: Boolean,
)

fun personLines(
    member: Member,
    places: List<Place>,
    me: Member?,
    address: String?,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): PersonLines {
    val position = member.position
    val level = position?.battery
    val battery = level?.let { "$it %" + if (position.charging == true) ", lädt" else "" }
    val low = level != null && level <= 20 && position.charging != true
    val at = position?.let { Format.parse(it.time) }
    val paused = member.pausedUntil?.let(Format::parse)?.takeIf { it > now }
    // During a pause nothing about where somebody is.
    if (paused != null) {
        return PersonLines(
            "Pausiert bis ${Format.clock(paused, now, zone)}", null,
            at?.let { "Letzter Standort ${Format.clock(it, now, zone)}" } ?: "Noch kein Standort",
            null, null, battery, low,
        )
    }
    if (position == null || at == null) return PersonLines("Noch kein Standort", null, "", null, null, null, false)

    val fresh = freshness(at, now)
    val place = placeAt(position, places)?.name
    // An old speed says nothing about now.
    val moving = position.speed?.takeIf { it > 1.5f && fresh != Freshness.STALE }?.let { "Unterwegs, ${(it * 3.6).toInt()} km/h" }
    val headline = place ?: moving ?: address ?: "Standort bekannt"
    val own = me?.takeIf { it.id != member.id }?.position
    val distance = own?.let {
        distanceText(WatchPerson(0, "", lat = it.lat, lon = it.lon), WatchPerson(0, "", lat = position.lat, lon = position.lon))
    }
    return PersonLines(
        headline, address?.takeIf { it != headline }, "${fresh.label} · ${Format.clock(at, now, zone)}",
        distance, fresh, battery, low,
    )
}
