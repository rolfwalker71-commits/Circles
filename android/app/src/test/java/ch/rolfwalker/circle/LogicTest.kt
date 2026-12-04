package ch.rolfwalker.circle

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
import ch.rolfwalker.circle.core.eventTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
