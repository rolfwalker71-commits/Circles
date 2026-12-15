package ch.rolfwalker.circle.core

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Format {
    private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val dateTime = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT)

    fun date(day: java.time.LocalDate): String = date.format(day)

    fun time(at: Instant, zone: ZoneId = ZoneId.systemDefault()): String = time.format(at.atZone(zone))

    fun parse(iso: String): Instant = OffsetDateTime.parse(iso).toInstant()

    /** "gerade eben", "vor 12 min", "18:30" (today) or "03.12.2026 18:30". */
    fun ago(at: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val minutes = (now.epochSecond - at.epochSecond) / 60
        val local = at.atZone(zone)
        return when {
            minutes < 2 -> "gerade eben"
            minutes < 60 -> "vor $minutes min"
            local.toLocalDate() == now.atZone(zone).toLocalDate() -> time.format(local)
            else -> dateTime.format(local)
        }
    }

    /** Epoch milliseconds of a server time, 0 for none. */
    fun millis(iso: String?): Long = iso?.let { parse(it).toEpochMilli() } ?: 0

    /** A point in time as "18:30" (today) or "05.12.2026 08:00". */
    fun clock(at: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val local = at.atZone(zone)
        return if (local.toLocalDate() == now.atZone(zone).toLocalDate()) time.format(local) else dateTime.format(local)
    }

    fun dateTime(at: Instant, zone: ZoneId = ZoneId.systemDefault()): String = dateTime.format(at.atZone(zone))

    /** "850 m" or "12.3 km"; from 10 km on without decimals. */
    fun length(metres: Int): String = when {
        metres < 1000 -> "$metres m"
        metres < 10_000 -> String.format(Locale.ROOT, "%.1f km", metres / 1000.0)
        else -> "${(metres + 500) / 1000} km"
    }

    fun initials(name: String): String =
        name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercase() }.joinToString("")
}
