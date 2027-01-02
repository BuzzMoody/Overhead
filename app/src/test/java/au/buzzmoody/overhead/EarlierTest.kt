package au.buzzmoody.overhead

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EarlierTest {
    private fun alert(minutesAgo: Long, hex: String = "7c6da0") =
        PastAlert.of(Alerts.EXAMPLE, NOW - Duration.ofMinutes(minutesAgo)).copy(hex = hex)

    private fun sighting(hex: String) = Alerts.EXAMPLE.copy(plane = Alerts.EXAMPLE.plane.copy(hex = hex))

    @Test
    fun `it says what the alert said`() {
        val alert = alert(0)
        assertEquals("Boeing 737-800", alert.name)
        assertEquals("VH-VXU", alert.registration)
        assertEquals("To Perth \u00b7 14,325 ft \u00b7 W, 12 km", alert.details())
        assertEquals("To Perth \u00b7 14,325 ft", alert.details(short = true))
        val unknown = alert.copy(destination = null, altitudeFt = null, km = 0)
        assertEquals("W, <1 km", unknown.details(short = true))
        val police = Alerts.EXAMPLE.copy(plane = Alerts.EXAMPLE.plane.copy(callsign = "POL30"))
        assertEquals("Police: Boeing 737-800", PastAlert.of(police, NOW).name)
    }

    @Test
    fun `it links to where the aircraft was, but only roughly`() = assertEquals(
        "https://globe.adsbexchange.com/?icao=7c6da0&lat=-37.8&lon=144.8&zoom=10&showTrace=2026-12-29&timestamp=1798587720",
        alert(0).link,
    )

    @Test
    fun `how long ago`() {
        fun after(seconds: Long) = ago(NOW, NOW.plusSeconds(seconds))
        assertEquals("Just now", after(-5))
        assertEquals("Just now", after(59))
        assertEquals("1 min ago", after(60))
        assertEquals("59 min ago", after(3599))
        assertEquals("1 h ago", after(3600))
        assertEquals("23 h ago", after(86_399))
        assertEquals("1 day ago", after(86_400))
        assertEquals("2 days ago", after(2 * 86_400))
    }

    @Test
    fun `an aircraft that's still in range isn't listed twice, but its earlier visits are`() {
        val visits = listOf(alert(5, "a"), alert(6, "b"), alert(300, "a"), alert(31, "c")).map { Visit(it, 1) }
        val inRange = listOf(sighting("a"), sighting("c"))
        assertEquals(setOf(visits[0].alert.id), visits.stillHere(inRange, NOW))
        assertEquals(emptySet<String>(), visits.stillHere(emptyList(), NOW))
    }

    @Test
    fun `days start at midnight where you are, and have the year if it isn't this one`() {
        fun days(vararg minutesAgo: Long, zone: ZoneId) =
            minutesAgo.map { Visit(alert(it), 1) }.byDay(LocalDate.ofInstant(NOW, zone), zone).mapValues { it.value.size }
        // 11:42 pm in UTC, and 10:42 am in Melbourne.
        assertEquals(mapOf("Today" to 2), days(10, 11 * 60, zone = ZoneOffset.UTC))
        val melbourne = ZoneId.of("Australia/Melbourne")
        assertEquals(mapOf("Today" to 1, "Yesterday" to 1), days(10, 11 * 60, zone = melbourne))
        assertEquals(mapOf("Sun 27 Dec" to 1), days(3 * 24 * 60, zone = melbourne))
        assertEquals("Wed 30 Dec 2026", dayOf(NOW, LocalDate.of(2027, 1, 2), melbourne))
    }

    @Test
    fun `a busy day is split into hours, and the latest ones are open`() {
        // 11:42 pm, then 10:42 pm and so on.
        fun hours(vararg inEach: Int) = inEach.flatMapIndexed { hoursAgo, count ->
            List(count) { Visit(alert(hoursAgo * 60L + it), 1) }
        }.byHour(ZoneOffset.UTC)
        assertEquals(emptyList<Hour>(), hours(6, 6))
        val busy = hours(2, 4, 7)
        assertEquals(listOf(23 to 2, 22 to 4, 21 to 7), busy.map { it.hour to it.visits.size })
        assertEquals(22, busy.openFrom())
        assertEquals(23, hours(5, 8).openFrom())
        assertNull(emptyList<Hour>().openFrom())
        assertEquals("11 pm", hourOf(23))
        assertEquals("12 am", hourOf(0))
    }

    @Test
    fun `each alert in an hour counts once`() {
        fun visit(shape: Shape, kind: Kind) = Visit(alert(0).copy(shape = shape, kind = kind), 1)
        val visits = listOf(
            visit(Shape.HELICOPTER, Kind.POLICE), visit(Shape.HELICOPTER, Kind.OTHER), visit(Shape.AIRLINER, Kind.COMMERCIAL),
            visit(Shape.HELICOPTER, Kind.MILITARY), visit(Shape.AIRLINER, Kind.COMMERCIAL),
        )
        assertEquals(
            listOf(AircraftType.AIRLINER to 2, AircraftType.HELICOPTER to 1, AircraftType.MILITARY to 1, AircraftType.POLICE to 1),
            Hour(23, visits).types,
        )
    }

    @Test
    fun `which day it's on`() {
        val today = LocalDate.of(2027, 1, 2)
        val yesterday = today.minusDays(1)
        val look = Look(types = setOf(AircraftType.POLICE)).tap(22)
        assertEquals(setOf(22), look.tapped)
        assertEquals(emptySet<Int>(), look.tap(22).tapped)
        assertEquals(Look(yesterday, look.types), look.on(yesterday, today))
        // So that it's still on today after midnight.
        assertNull(look.on(today, today).day)
        assertEquals(Look(), look.tap(AircraftType.POLICE))
        assertEquals("Today", today.named(today))
        assertEquals("Yesterday", yesterday.named(today))
        assertEquals("Thu 31 Dec 2026", yesterday.minusDays(1).named(today))
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-29T23:42:00Z")
    }
}
