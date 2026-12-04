package ch.rolfwalker.circle.core

/** Title of the notification for an event. */
fun eventTitle(event: Event): String {
    val name = event.memberName
    val place = event.placeName
    return when (event.kind) {
        "arrival" -> "$name ist bei «$place» angekommen"
        "departure" -> "$name hat «$place» verlassen"
        "checkin" -> "$name ist gut angekommen" + if (place != null) " («$place»)" else ""
        "sos" -> "SOS von $name"
        "battery" -> "Akku von $name ist fast leer" + (event.battery?.let { " ($it %)" } ?: "")
        else -> "Neuigkeit von $name"
    }
}
