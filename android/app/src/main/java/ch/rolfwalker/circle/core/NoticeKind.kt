package ch.rolfwalker.circle.core

/**
 * The kinds of news a person can switch off on their phone. SOS is not among them: an alarm of the
 * family must not get lost by a switch set long ago.
 */
enum class NoticeKind(val kind: String, val label: String, val hint: String) {
    ARRIVAL("arrival", "Ankunft", "Jemand erreicht einen Favoriten"),
    DEPARTURE("departure", "Abfahrt", "Jemand verlässt einen Favoriten"),
    TRIP("trip", "Unterwegs", "Jemand meldet, wohin er fährt"),
    DELAY("delay", "Verspätung", "Eine angekündigte Ankunft verschiebt sich"),
    CHECKIN("checkin", "Angekommen", "Jemand tippt auf «Angekommen»"),
    BATTERY("battery", "Akku fast leer", "Bei jemandem geht der Akku zur Neige"),
}

/** Whether news of this kind should be shown, given the kinds switched off. */
fun wanted(kind: String, off: Set<String>): Boolean = NoticeKind.entries.none { it.kind == kind } || kind !in off
