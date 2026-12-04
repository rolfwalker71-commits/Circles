package ch.rolfwalker.circle.core

import java.time.Instant

/** What to say about a person: a headline (where, since when) and details, if there are any. */
fun memberStatus(
    member: Member,
    places: List<Place>,
    now: Instant = Instant.now(),
    /** False where the age is shown separately. */
    withAge: Boolean = true,
): Pair<String, String?> {
    val position = member.position
    val paused = member.pausedUntil?.let(Format::parse)?.takeIf { it > now }
    if (paused != null) {
        return "Pausiert bis ${Format.clock(paused, now)}" to
            position?.let { "Letzter Standort ${Format.ago(Format.parse(it.time), now)}" }
    }
    if (position == null) return "Noch kein Standort" to null
    val at = placeAt(position, places)?.name
    val moving = position.speed?.takeIf { it > 1.5f }?.let { "Unterwegs, ${(it * 3.6).toInt()} km/h" }
    val ago = if (withAge) Format.ago(Format.parse(position.time), now) else null
    return listOfNotNull(at ?: moving, ago).joinToString(" · ") to listOfNotNull(
        position.battery?.let { "Akku $it %" + if (position.charging == true) ", lädt" else "" },
        "± ${position.accuracy.toInt()} m",
    ).joinToString(" · ")
}
