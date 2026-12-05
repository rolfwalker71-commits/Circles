package ch.rolfwalker.circle.core

import ch.rolfwalker.circle.shared.WatchPerson
import ch.rolfwalker.circle.shared.distanceText
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** One labelled detail on the card of a person. */
data class Fact(val label: String, val value: String)

private fun metres(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
    val dLat = Math.toRadians(bLat - aLat)
    val dLon = Math.toRadians(bLon - aLon)
    val h = Math.sin(dLat / 2).let { it * it } +
        Math.cos(Math.toRadians(aLat)) * Math.cos(Math.toRadians(bLat)) * Math.sin(dLon / 2).let { it * it }
    return 2 * 6_371_000 * Math.asin(Math.sqrt(h))
}

private fun between(aLat: Double, aLon: Double, bLat: Double, bLon: Double) =
    distanceText(WatchPerson(0, "", lat = aLat, lon = aLon), WatchPerson(0, "", lat = bLat, lon = bLon))

private fun length(m: Int) =
    if (m < 1000) "$m m" else String.format(Locale.forLanguageTag("de-CH"), "%.1f km", m / 1000.0)

/**
 * Everything known about a person beyond where they are. [recent] is the history of the last 24 hours
 * starting at [recentFrom], oldest first, or null if it could not be loaded.
 */
fun personFacts(
    member: Member,
    places: List<Place>,
    me: Member?,
    recent: List<Segment>?,
    recentFrom: Instant,
    now: Instant = Instant.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<Fact> {
    val facts = mutableListOf<Fact>()
    val position = member.position ?: return facts
    val paused = member.pausedUntil?.let(Format::parse)?.isAfter(now) == true
    position.battery?.let { facts += Fact("Akku", "$it %" + if (position.charging == true) ", lädt" else "") }
    // During a pause nothing about where somebody is or was.
    if (paused) return facts

    val at = Format.parse(position.time)
    val stale = freshness(at, now) == Freshness.STALE

    // Still at the spot where the last stay of the history was.
    val stay = recent?.lastOrNull()?.takeIf {
        it.type == "stay" && it.lat != null && it.lon != null && metres(it.lat, it.lon, position.lat, position.lon) <= 150
    }
    if (stay != null) {
        val from = Format.parse(stay.from)
        val wholeWindow = from.epochSecond - recentFrom.epochSecond < 10 * 60
        facts += Fact("Dort seit", if (wholeWindow) "über 24 h" else Format.clock(from, now, zone))
    }

    me?.takeIf { it.id != member.id }?.position?.let {
        between(it.lat, it.lon, position.lat, position.lon)?.let { d -> facts += Fact("Von dir entfernt", d) }
    }
    position.speed?.takeIf { it > 1.5f && !stale }?.let { facts += Fact("Tempo", "${(it * 3.6).toInt()} km/h") }

    if (placeAt(position, places) == null) {
        places.minByOrNull { metres(it.lat, it.lon, position.lat, position.lon) }?.let {
            between(position.lat, position.lon, it.lat, it.lon)?.let { d -> facts += Fact("Bis ${it.name}", d) }
        }
    }

    if (recent != null) {
        val midnight = now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()
        val way = recent.filter { it.type == "trip" && Format.parse(it.from) >= midnight }.sumOf { it.metres ?: 0 }
        facts += Fact("Heute unterwegs", if (way == 0) "noch nicht" else length(way))
    }

    facts += Fact("Genauigkeit", "± ${position.accuracy.toInt()} m")
    facts += Fact("Letzte Meldung", Format.clock(at, now, zone))
    return facts
}
