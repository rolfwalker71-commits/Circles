package ch.rolfwalker.circle.core

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

private fun duration(from: Instant, to: Instant): String {
    val minutes = (to.epochSecond - from.epochSecond) / 60
    return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
}

private fun length(metres: Int) =
    if (metres < 1000) "$metres m" else String.format(Locale.forLanguageTag("de-CH"), "%.1f km", metres / 1000.0)

/** Headline and detail of one part of the history. */
fun segmentText(segment: Segment, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String> {
    val from = Format.parse(segment.from)
    val to = Format.parse(segment.to)
    val title = if (segment.type == "stay") segment.placeName ?: "Aufenthalt" else "Unterwegs, ${length(segment.metres ?: 0)}"
    return title to "${Format.time(from, zone)} bis ${Format.time(to, zone)} · ${duration(from, to)}"
}
