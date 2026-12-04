package ch.rolfwalker.circle.shared

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

/** What the phone hands to the watch. Compiled into both apps. */
@Serializable
data class WatchState(val name: String, val me: Int, val at: Long, val people: List<WatchPerson>)

@Serializable
data class WatchPerson(
    val id: Int,
    val name: String,
    /** Place or street, empty if unknown. */
    val where: String = "",
    /** Time of the position in epoch milliseconds, null if there is none. */
    val time: Long? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val battery: Int? = null,
    val paused: Boolean = false,
)

object WatchPaths {
    const val STATE = "/circle"
    const val KEY = "json"
    /** Requests from the watch; the answer is [OK] or a message to show. */
    const val ACTION = "/action"
    const val CHECKIN = "checkin"
    const val SOS = "sos"
    const val REFRESH = "refresh"
    const val OK = "ok"
}

/** "350 m" or "2.3 km" between a person and me; null if either position is unknown. */
fun distanceText(from: WatchPerson?, to: WatchPerson): String? {
    val aLat = from?.lat ?: return null
    val aLon = from.lon ?: return null
    val bLat = to.lat ?: return null
    val bLon = to.lon ?: return null
    val rad = Math.PI / 180
    val h = sin((bLat - aLat) * rad / 2).pow(2) +
        cos(aLat * rad) * cos(bLat * rad) * sin((bLon - aLon) * rad / 2).pow(2)
    val metres = 12_742_000 * asin(sqrt(h))
    return if (metres < 950) "${(metres / 10).toInt() * 10} m"
    else String.format(Locale.ROOT, if (metres < 99_500) "%.1f km" else "%.0f km", metres / 1000)
}

/** Short age for the small screen: "jetzt", "7 min", "3 h", "2 d". */
fun shortAge(time: Long, now: Long): String {
    val minutes = (now - time).coerceAtLeast(0) / 60_000
    return when {
        minutes < 2 -> "jetzt"
        minutes < 60 -> "$minutes min"
        minutes < 24 * 60 -> "${minutes / 60} h"
        else -> "${minutes / (24 * 60)} d"
    }
}
