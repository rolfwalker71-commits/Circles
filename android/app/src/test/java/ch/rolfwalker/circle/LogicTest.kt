package ch.rolfwalker.circle

import ch.rolfwalker.circle.shared.shortAge
import ch.rolfwalker.circle.shared.distanceText
import ch.rolfwalker.circle.shared.WatchPerson
import ch.rolfwalker.circle.core.age
import ch.rolfwalker.circle.core.freshness
import ch.rolfwalker.circle.core.Freshness
import ch.rolfwalker.circle.core.streetAndTown
import ch.rolfwalker.circle.core.segmentText
import ch.rolfwalker.circle.core.Segment
import java.time.Instant
import ch.rolfwalker.circle.core.memberStatus
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.JoinLink
import ch.rolfwalker.circle.core.Place
import ch.rolfwalker.circle.core.Position
import ch.rolfwalker.circle.core.placeAt
import ch.rolfwalker.circle.tracking.Fix
import ch.rolfwalker.circle.tracking.MotionDetector
import java.time.ZoneId
import ch.rolfwalker.circle.core.Event
import ch.rolfwalker.circle.core.eventArrival
import ch.rolfwalker.circle.core.eventTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ch.rolfwalker.circle.core.personLines
import ch.rolfwalker.circle.core.parseRelease
import ch.rolfwalker.circle.core.wanted

class LogicTest {
    @Test
    fun joinLink() {
        val link = JoinLink.parse("circle://join?server=https%3A%2F%2Fcircles.rolfwalker.ch&code=ab-_12", false)!!
        assertEquals("https://circles.rolfwalker.ch", link.server)
        assertEquals("circles.rolfwalker.ch", link.host)
        assertEquals("ab-_12", link.code)
        assertNull(JoinLink.parse("circle://join?server=http%3A%2F%2F10.0.2.2%3A5454&code=x", false))
        assertEquals("10.0.2.2", JoinLink.parse("circle://join?server=http%3A%2F%2F10.0.2.2%3A5454&code=x", true)!!.host)
        assertNull(JoinLink.parse("circle://join?server=https%3A%2F%2Fgut.ch%40boese.ch&code=x", false))
        assertNull(JoinLink.parse("https://circles.rolfwalker.ch", false))
        assertNull(JoinLink.parse("circle://join?code=x", false))
    }

    @Test
    fun timeAndInitials() {
        val zone = ZoneId.of("Europe/Zurich")
        val now = Format.parse("2026-12-04T20:00:00+01:00")
        assertEquals("gerade eben", Format.ago(Format.parse("2026-12-04T18:59:30Z"), now, zone))
        assertEquals("vor 12 min", Format.ago(Format.parse("2026-12-04T19:48:00+01:00"), now, zone))
        assertEquals("08:05", Format.ago(Format.parse("2026-12-04T08:05:00+01:00"), now, zone))
        assertEquals("03.12.2026 18:30", Format.ago(Format.parse("2026-12-03T18:30:00.123456+01:00"), now, zone))
        assertEquals("AM", Format.initials("  anna maria huber "))
    }

    private fun fix(minute: Int, lat: Double, speed: Float? = 0f) = Fix(minute * 60_000L, lat, 8.54, 10f, speed)

    @Test
    fun motion() {
        val detector = MotionDetector()
        assertTrue(detector.onFix(fix(0, 47.3700)))
        assertTrue(detector.onFix(fix(2, 47.3701)))
        assertFalse(detector.onFix(fix(3, 47.3701)))
        // 200 m away: moving again
        assertTrue(detector.onFix(fix(8, 47.3719)))
        detector.onActivity(still = true)
        assertFalse(detector.moving)
        assertFalse(detector.onFix(fix(9, 47.3719)))
        assertTrue(detector.onFix(fix(10, 47.3719, speed = 8f)))
    }

    @Test
    fun favouriteAtPosition() {
        val home = Place(1, "Zuhause", "home", 47.3700, 8.54, 150)
        val office = Place(2, "Arbeit", "work", 47.3708, 8.54, 150)
        val position = Position("2026-12-04T20:00:00Z", 47.3707, 8.54, 10f)
        assertEquals(office, placeAt(position, listOf(home, office)))
        assertNull(placeAt(position.copy(lat = 47.4), listOf(home, office)))
    }

    @Test
    fun eventTitles() {
        val base = Event(1, "arrival", 2, "Anna", "Arbeit", null, "2026-12-04T07:00:00Z")
        assertEquals("Anna ist bei «Arbeit» angekommen", eventTitle(base))
        assertEquals("Anna ist gut angekommen", eventTitle(base.copy(kind = "checkin", placeName = null)))
        assertEquals("Akku von Anna ist fast leer (12 %)", eventTitle(base.copy(kind = "battery", battery = 12)))
        assertEquals("SOS von Anna", eventTitle(base.copy(kind = "sos")))
        val trip = base.copy(kind = "trip", placeName = "Zuhause", eta = "2026-12-04T17:45:00Z")
        assertEquals("Anna ist unterwegs nach «Zuhause»", eventTitle(trip))
        assertNotNull(eventArrival(trip))
        assertNull(eventArrival(base))
    }

    @Test
    fun statusOfMembers() {
        val now = Instant.parse("2026-12-04T07:00:00Z")
        val place = Place(1, "Arbeit", "work", 47.0, 8.0, 150)
        val at = Member(1, "Anna", "member", position = Position("2026-12-04T06:59:30Z", 47.0, 8.0, 5f, battery = 40))
        assertEquals("Arbeit · gerade eben", memberStatus(at, listOf(place), now).first)
        assertEquals("Noch kein Standort", memberStatus(Member(2, "Ben", "member"), listOf(place), now).first)
        assertTrue(memberStatus(at.copy(pausedUntil = "2026-12-04T08:00:00Z"), listOf(place), now).first.startsWith("Pausiert bis"))
    }

    @Test
    fun historyTexts() {
        val zone = java.time.ZoneId.of("Europe/Zurich")
        val stay = Segment("stay", "2026-12-04T06:00:00.000Z", "2026-12-04T07:30:00.000Z", placeName = "Zuhause")
        assertEquals("Zuhause" to "07:00 bis 08:30 · 1 h 30 min", segmentText(stay, zone))
        val trip = Segment("trip", "2026-12-04T07:30:00.000Z", "2026-12-04T07:42:00.000Z", metres = 3400)
        assertEquals("Unterwegs, 3.4 km" to "08:30 bis 08:42 · 12 min", segmentText(trip, zone))
    }

    @Test
    fun addresses() {
        assertEquals("Bahnhofstrasse 1, Zürich", streetAndTown("Bahnhofstrasse", "1", "Zürich", 10f))
        assertEquals("Zürich", streetAndTown("Bahnhofstrasse", "1", "Zürich", 500f))
        assertEquals("Zürich", streetAndTown("Unnamed Road", null, "Zürich", 10f))
        assertEquals(null, streetAndTown(null, null, null, 10f))
    }

    @Test
    fun freshnessOfAPosition() {
        val now = java.time.Instant.parse("2026-12-04T12:00:00Z")
        assertEquals(Freshness.LIVE, freshness(now.minusSeconds(12), now))
        assertEquals("vor 12 s", age(now.minusSeconds(12), now))
        assertEquals(Freshness.DELAYED, freshness(now.minusSeconds(420), now))
        assertEquals("vor 7 min", age(now.minusSeconds(420), now))
        assertEquals(Freshness.STALE, freshness(now.minusSeconds(11_100), now))
        assertEquals("vor 3 h 5 min", age(now.minusSeconds(11_100), now))
    }

    @Test
    fun watchTexts() {
        val me = WatchPerson(1, "Anna", lat = 47.3769, lon = 8.5417)
        assertEquals("2.2 km", distanceText(me, WatchPerson(2, "Beat", lat = 47.3966, lon = 8.5417)))
        assertEquals("110 m", distanceText(me, WatchPerson(2, "Beat", lat = 47.3779, lon = 8.5417)))
        assertEquals(null, distanceText(me, WatchPerson(2, "Beat")))
        assertEquals("jetzt", shortAge(1_000_000, 1_060_000))
        assertEquals("3 h", shortAge(0, 3 * 3_600_000 + 5))
    }

    @Test
    fun latestRelease() {
        fun asset(name: String, host: String = "github.com") =
            """{"name":"$name","browser_download_url":"https://$host/x/$name","size":5,"state":"uploaded"}"""
        val release = parseRelease("""{"tag_name":"t","assets":[${asset("circle-uhr-0.7-2026120408.apk")},${asset("circle-0.7-2026120408.apk")},${asset("icon.png")}]}""")!!
        assertEquals("0.7", release.name)
        assertEquals(2026120408L, release.code)
        assertEquals(5L, release.size)
        assertNull(parseRelease("""{"assets":[${asset("circle-uhr-0.7-2026120408.apk")}]}"""))
        assertNull(parseRelease("""{"assets":[${asset("circle-0.7-2026120408.apk", "example.org")}]}"""))
        assertNull(parseRelease("""{"message":"Not Found"}"""))
    }

    @Test
    fun noticeSwitches() {
        assertTrue(wanted("arrival", emptySet()))
        assertFalse(wanted("arrival", setOf("arrival")))
        assertTrue(wanted("departure", setOf("arrival")))
        // An alarm gets through even if something odd is stored.
        assertTrue(wanted("sos", setOf("sos")))
    }

    @Test
    fun widgetLines() {
        val zone = ZoneId.of("Europe/Zurich")
        val now = Instant.parse("2026-12-05T09:00:00Z")
        fun at(time: String, speed: Float = 0f, battery: Int = 66) =
            Position(time, 47.3769, 8.5417, 10f, speed = speed, battery = battery)
        val me = Member(1, "Anna", "admin", position = Position("2026-12-05T09:00:00Z", 47.3966, 8.5417, 10f))
        val beat = Member(2, "Beat", "member", position = at("2026-12-05T08:59:00Z", speed = 14f))
        val moving = personLines(beat, emptyList(), me, "Bahnhofplatz 7, Zürich", now, zone)
        assertEquals("Unterwegs, 50 km/h", moving.headline)
        assertEquals("Bahnhofplatz 7, Zürich", moving.street)
        assertEquals("Live · 09:59", moving.status)
        assertEquals("2.2 km", moving.distance)

        // Old news: no speed, the street moves up, and no distance to oneself.
        val old = personLines(me.copy(position = at("2026-12-05T07:00:00Z", speed = 14f, battery = 15)), emptyList(), me, "Seefeld, Zürich", now, zone)
        assertEquals("Seefeld, Zürich", old.headline)
        assertNull(old.street)
        assertNull(old.distance)
        assertTrue(old.batteryLow)

        val paused = personLines(beat.copy(pausedUntil = "2026-12-05T10:00:00Z"), emptyList(), me, "Seefeld, Zürich", now, zone)
        assertEquals("Pausiert bis 11:00", paused.headline)
        assertNull(paused.street)
        assertNull(paused.distance)
    }

    @Test fun factsOfAPerson() {
        val zone = java.time.ZoneId.of("Europe/Zurich")
        val now = java.time.Instant.parse("2026-12-05T12:00:00Z")
        val from = now.minusSeconds(86_400)
        val position = ch.rolfwalker.circle.core.Position("2026-12-05T11:59:00Z", 47.0, 8.0, 12f, 0f, 80, false)
        val bea = ch.rolfwalker.circle.core.Member(2, "Bea", "member", position = position)
        val recent = listOf(
            ch.rolfwalker.circle.core.Segment("trip", "2026-12-05T07:00:00Z", "2026-12-05T07:30:00Z", metres = 4200),
            ch.rolfwalker.circle.core.Segment("stay", "2026-12-05T07:30:00Z", "2026-12-05T11:59:00Z", 47.0, 8.0),
        )
        val facts = ch.rolfwalker.circle.core.personFacts(bea, emptyList(), null, recent, from, now, zone)
            .associate { it.label to it.value }
        assertEquals("08:30", facts["Dort seit"])
        assertEquals("4.2 km", facts["Heute unterwegs"])
        assertEquals("80 %", facts["Akku"])
        assertEquals("± 12 m", facts["Genauigkeit"])
        // A pause hides everything about the location.
        val paused = ch.rolfwalker.circle.core.personFacts(
            bea.copy(pausedUntil = "2026-12-05T13:00:00Z"), emptyList(), null, recent, from, now, zone,
        )
        assertEquals(listOf("Akku"), paused.map { it.label })
    }

    @Test fun oldServer() {
        assertEquals(
            "Dafür ist der Server noch zu alt. Bitte den Server aktualisieren.",
            ch.rolfwalker.circle.core.Api.errorText(404, "Not Found", "Route GET:/api/x not found"),
        )
        assertEquals("Mitglied nicht gefunden", ch.rolfwalker.circle.core.Api.errorText(404, "Mitglied nicht gefunden", null))
    }
}
