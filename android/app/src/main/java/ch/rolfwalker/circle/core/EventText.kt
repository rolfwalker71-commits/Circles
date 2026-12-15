package ch.rolfwalker.circle.core

/** Title of the notification for an event. */
fun eventTitle(event: Event): String {
    val name = event.memberName
    val place = event.placeName
    return when (event.kind) {
        "arrival" -> "$name ist bei «$place» angekommen"
        "departure" -> "$name hat «$place» verlassen"
        "checkin" -> "$name ist gut angekommen" + if (place != null) " («$place»)" else ""
        "trip" -> "$name ist unterwegs nach «$place»"
        "delay" -> "$name kommt später bei «$place» an"
        "sos" -> "SOS von $name"
        "battery" -> "Akku von $name ist fast leer" + (event.battery?.let { " ($it %)" } ?: "")
        else -> "Neuigkeit von $name"
    }
}

/** "Ankunft ca. 17:45" for a trip or its delay, otherwise null. */
fun eventArrival(event: Event): String? {
    val eta = event.eta ?: return null
    val clock = Format.time(Format.parse(eta))
    return when (event.kind) {
        "trip" -> "Ankunft ca. $clock"
        "delay" -> "Neue Ankunft ca. $clock"
        else -> null
    }
}
