package ch.rolfwalker.circle.core

/**
 * "Street 12, Town". With a rough position only the town: a street would pretend to know more than
 * the phone does.
 */
fun streetAndTown(street: String?, number: String?, town: String?, accuracy: Float): String? {
    val road = street?.takeIf { accuracy <= 200 && it.isNotBlank() && it != "Unnamed Road" }
        ?.let { listOfNotNull(it, number).joinToString(" ") }
    return listOfNotNull(road, town?.takeIf { it.isNotBlank() }).joinToString(", ").ifEmpty { null }
}
