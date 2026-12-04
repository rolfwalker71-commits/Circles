package ch.rolfwalker.circle.core

import java.time.Instant

/** How current a position is. [LIVE]: a moving phone reports about every 30 s. */
enum class Freshness(val label: String) { LIVE("Live"), DELAYED("Verzögert"), STALE("Veraltet") }

fun freshness(at: Instant, now: Instant = Instant.now()): Freshness {
    val seconds = now.epochSecond - at.epochSecond
    return when {
        seconds < 120 -> Freshness.LIVE
        seconds <= 30 * 60 -> Freshness.DELAYED
        else -> Freshness.STALE
    }
}

/** "vor 12 s", "vor 7 min", "vor 3 h 5 min", "vor 2 Tagen". */
fun age(at: Instant, now: Instant = Instant.now()): String {
    val seconds = (now.epochSecond - at.epochSecond).coerceAtLeast(0)
    return when {
        seconds < 60 -> "vor $seconds s"
        seconds < 3600 -> "vor ${seconds / 60} min"
        seconds < 86_400 -> "vor ${seconds / 3600} h ${seconds / 60 % 60} min"
        seconds < 2 * 86_400 -> "vor 1 Tag"
        else -> "vor ${seconds / 86_400} Tagen"
    }
}
