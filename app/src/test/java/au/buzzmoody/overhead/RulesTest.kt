package au.buzzmoody.overhead

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val home = Position(-33.87, 151.21)
    private val midday = Instant.parse("2026-12-29T02:00:00Z")
    private val midnight = Instant.parse("2026-12-29T13:00:00Z")
    private val settings = Settings()
    private val farHigh = Settings(chosenHighKm = 30, extended = true)

    private fun plane(hex: String = "a", ft: Int? = 3_000, callsign: String? = null, military: Boolean = false) =
        Plane(hex, home, callsign = callsign, altitudeFt = ft, military = military)

    @Test
    fun `low planes have to be closer than high ones`() {
        assertTrue(settings.allows(plane(), 10.0, daytime = true))
        assertFalse(settings.allows(plane(), 10.1, daytime = true))
        assertTrue(settings.allows(plane(ft = 38_000), 20.0, daytime = true))
        assertFalse(settings.allows(plane(ft = 38_000), 20.1, daytime = true))
    }

    @Test
    fun `high planes can be turned off`() {
        val lowOnly = settings.copy(chosenHighKm = 0)
        assertEquals(10, lowOnly.furthestKm)
        assertTrue(lowOnly.allows(plane(), 10.0, daytime = true))
        assertFalse(lowOnly.allows(plane(ft = 38_000), 0.1, daytime = true))
        assertFalse(lowOnly.allows(plane(ft = 38_000, military = true), 0.1, daytime = false))
    }

    @Test
    fun `distances stop at the limits`() {
        val far = settings.copy(chosenLowKm = 100, chosenHighKm = 100)
        assertEquals(10 to 20, far.lowKm to far.highKm)
        assertFalse(far.allows(plane(), 10.1, daytime = true))
        assertFalse(far.allows(plane(ft = 38_000), 20.1, daytime = true))

        val extended = far.copy(extended = true)
        assertEquals(20 to 40, extended.lowKm to extended.highKm)
        assertTrue(extended.allows(plane(), 20.0, daytime = true))
        assertTrue(extended.allows(plane(ft = 38_000), 40.0, daytime = true))
        assertFalse(extended.allows(plane(ft = 38_000), 40.1, daytime = true))
    }

    @Test
    fun `extended range only raises the limits`() {
        val near = settings.copy(chosenLowKm = 3, chosenHighKm = 0)
        val extended = near.copy(extended = true)
        assertEquals(3 to 0, extended.lowKm to extended.highKm)
        assertEquals(near, extended.copy(extended = false))
    }

    @Test
    fun `lists the planes in range with the closest first`() {
        fun away(hex: String, km: Double, ft: Int) = Sighting(
            Plane(hex, Position(home.lat + km / 111.2, home.lon), altitudeFt = ft), home,
        )
        val sky = listOf(away("high", 15.0, 30_000), away("low", 4.0, 3_000), away("too far", 15.0, 3_000))
        val nearby = Nearby(home, sky, LocalTime.NOON)
        assertEquals(listOf("low", "high"), nearby.inRange(settings).map { it.plane.hex })
    }

    @Test
    fun `only the chosen kinds count after dark`() {
        fun atNight(plane: Plane, settings: Settings = this.settings) = settings.allows(plane, 5.0, daytime = false)

        assertFalse(atNight(plane()))
        assertTrue(atNight(plane(callsign = "QFA1")))
        assertFalse(atNight(plane(callsign = "QFA1", ft = 38_000)))
        assertTrue(atNight(plane(military = true, ft = 38_000)))
        assertTrue(atNight(plane(callsign = "POL30")))

        val none = Settings(nightLowCommercial = false, nightMilitary = false, nightPolice = false)
        assertFalse(none.alertsAtNight)
        assertFalse(atNight(plane(callsign = "QFA1"), none))
        assertFalse(atNight(plane(military = true), none))
        assertFalse(atNight(plane(callsign = "POL30"), none))
    }

    @Test
    fun `the time of day comes from where you are`() {
        assertEquals(1, Spotter().pick(listOf(plane()), home, settings, midday).size)
        assertEquals(0, Spotter().pick(listOf(plane()), home, settings, midnight).size)
    }

    @Test
    fun `alerts once each time a plane comes past`() {
        val spotter = Spotter()
        fun pick(minutes: Long) =
            spotter.pick(listOf(plane()), home, settings, midday + Duration.ofMinutes(minutes)).size

        assertEquals(1, pick(0))
        // Circling for an hour.
        for (minute in 1L..60) assertEquals(0, pick(minute))
        // Gone for half an hour, then back.
        assertEquals(0, pick(89))
        assertEquals(1, pick(120))
    }

    @Test
    fun `puts the closest first`() {
        val far = plane("far").copy(position = Position(-33.80, 151.21))
        val near = plane("near")
        assertEquals(
            listOf("near", "far"),
            Spotter().pick(listOf(far, near), home, settings, midday).map { it.plane.hex },
        )
    }

    @Test
    fun `remembers where a plane has been`() {
        val spotter = Spotter()
        fun look(minute: Long, lat: Double) = spotter.pick(
            listOf(plane().copy(position = Position(lat, 151.21))),
            home,
            settings,
            midday + Duration.ofMinutes(minute),
        )

        assertEquals(0, look(0, -33.60).size)
        assertEquals(0, look(1, -33.70).size)
        assertEquals(listOf(Position(-33.60, 151.21), Position(-33.70, 151.21)), look(2, -33.80).single().trail)
    }

    @Test
    fun `starts a new trail after a gap`() {
        val spotter = Spotter()
        val far = plane().copy(position = Position(-33.60, 151.21))
        spotter.pick(listOf(far), home, settings, midday)
        spotter.pick(emptyList(), home, settings, midday + Duration.ofMinutes(6))
        val back = spotter.pick(listOf(plane()), home, settings, midday + Duration.ofMinutes(7))
        assertEquals(emptyList<Position>(), back.single().trail)
    }

    @Test
    fun `a trail covers a quarter of an hour, however often it checks`() {
        for (seconds in listOf(20L, 60L)) {
            val spotter = Spotter()
            val times = (0L..30 * 60 step seconds).toList()
            // Its latitude says when it was seen.
            fun at(time: Long) = plane().copy(position = Position(-34.0 + time / 10_000.0, 151.21))
            for (time in times) spotter.pick(listOf(at(time)), home, settings, midday + Duration.ofSeconds(time))
            assertEquals(
                times.filter { it > 15 * 60 }.map { at(it).position },
                spotter.follow(listOf(at(times.last())), home).single().trail,
            )
        }
    }

    private fun Spotter.look(minute: Long, vararg planes: Plane): Pair<Int, Set<String>> {
        val now = midday + Duration.ofMinutes(minute)
        return pick(planes.toList(), home, farHigh, now).size to takeGone(now)
    }

    /** About this far north of home. */
    private fun plane(km: Double, ft: Int = 3_000) = plane(ft = ft).copy(position = Position(home.lat + km / 111.2, home.lon))

    @Test
    fun `waits until an aircraft is clear of the horizon`() {
        val spotter = Spotter()
        // 2 degrees up is about 1,030 ft at 9 km.
        assertEquals(0, spotter.look(0, plane(km = 9.0, ft = 950)).first)
        assertEquals(0, spotter.look(1, plane(km = 9.0, ft = 950)).first)
        assertEquals(1, spotter.look(2, plane(km = 9.0, ft = 1_100)).first)
    }

    @Test
    fun `waits until a low aircraft comes closer`() {
        val spotter = Spotter()
        assertEquals(0, spotter.look(0, plane(km = 5.0, ft = 500)).first)
        assertEquals(1, spotter.look(1, plane(km = 3.0, ft = 500)).first)
        assertEquals(0, spotter.look(2, plane(km = 1.0, ft = 500)).first)
    }

    @Test
    fun `doesn't wait if the altitude is unknown`() {
        val unknown = plane(km = 9.0).copy(altitudeFt = null)
        assertEquals(1, Spotter().look(0, unknown).first)
    }

    @Test
    fun `an aircraft that gets low after its alert keeps it, and doesn't alert again`() {
        val spotter = Spotter()
        assertEquals(1, spotter.look(0, plane(km = 5.0)).first)
        for (minute in 1L..40) {
            assertEquals(0 to emptySet<String>(), spotter.look(minute, plane(km = 5.0, ft = 200)))
        }
        assertEquals(0 to emptySet<String>(), spotter.look(41, plane(km = 5.0)))
    }

    @Test
    fun `clears an alert once the aircraft is out of range`() {
        val spotter = Spotter()
        assertEquals(1 to emptySet<String>(), spotter.look(0, plane(km = 9.0)))
        // Just past the edge, so it stays.
        assertEquals(0 to emptySet<String>(), spotter.look(1, plane(km = 11.5)))
        assertEquals(0 to setOf("a"), spotter.look(2, plane(km = 12.5)))
        assertEquals(0 to emptySet<String>(), spotter.look(3, plane(km = 15.0)))
        // Back again soon after, which doesn't count as a new visit.
        assertEquals(0 to emptySet<String>(), spotter.look(4, plane(km = 5.0)))
    }

    @Test
    fun `keeps the alert of an arrival that gets low on its way here`() {
        val spotter = Spotter()
        assertEquals(1 to emptySet<String>(), spotter.look(0, plane(km = 28.0, ft = 11_000)))
        // Under 10,000 ft but not within 10 km yet, then overhead, then away again. One alert, there the whole time.
        for ((minute, km) in listOf(22.0, 14.0, 6.0, 1.0, 9.0, 20.0, 35.0).withIndex()) {
            assertEquals(0 to emptySet<String>(), spotter.look(minute + 1L, plane(km)))
        }
        assertEquals(0 to setOf("a"), spotter.look(8, plane(km = 37.0)))
        assertEquals(0 to emptySet<String>(), spotter.look(9, plane(km = 38.0)))
    }

    @Test
    fun `clears an arrival's alert once it has landed`() {
        val spotter = Spotter()
        spotter.look(0, plane(km = 28.0, ft = 11_000))
        spotter.look(1, plane(km = 20.0))
        for (minute in 2L..4) assertEquals(emptySet<String>(), spotter.look(minute).second)
        assertEquals(setOf("a"), spotter.look(5).second)
    }

    @Test
    fun `keeps the alert of a departure that gets high before it's out of range`() {
        val spotter = Spotter()
        assertEquals(1 to emptySet<String>(), spotter.look(0, plane(km = 8.0, ft = 8_000)))
        assertEquals(0 to emptySet<String>(), spotter.look(1, plane(km = 11.5, ft = 10_500)))
        assertEquals(0 to emptySet<String>(), spotter.look(2, plane(km = 25.0, ft = 15_000)))
        assertEquals(0 to setOf("a"), spotter.look(3, plane(km = 37.0, ft = 20_000)))
    }

    @Test
    fun `clears an alert that the distances no longer reach`() {
        val spotter = Spotter()
        val high = listOf(plane(km = 8.0, ft = 30_000))
        assertEquals(1, spotter.pick(high, home, settings, midday).size)
        val later = midday + Duration.ofMinutes(1)
        assertEquals(0, spotter.pick(high, home, settings.copy(chosenHighKm = 5), later).size)
        assertEquals(setOf("a"), spotter.takeGone(later))
    }

    @Test
    fun `clears the alerts of high aircraft when they're turned off`() {
        val spotter = Spotter()
        val high = plane(km = 5.0, ft = 38_000)
        assertEquals(1, spotter.look(0, high).first)
        val soon = midday + Duration.ofMinutes(1)
        assertEquals(0, spotter.pick(listOf(high), home, settings.copy(chosenHighKm = 0), soon).size)
        assertEquals(setOf("a"), spotter.takeGone(soon))
    }

    @Test
    fun `keeps the alert while an aircraft circles`() {
        val spotter = Spotter()
        assertEquals(1, spotter.look(0, plane(km = 5.0)).first)
        for (minute in 1L..20) assertEquals(0 to emptySet<String>(), spotter.look(minute, plane(km = 5.0)))
    }

    @Test
    fun `clears an alert when the aircraft hasn't been seen for a few minutes`() {
        val spotter = Spotter()
        spotter.look(0, plane(km = 5.0))
        for (minute in 1L..3) assertEquals(emptySet<String>(), spotter.look(minute).second)
        assertEquals(setOf("a"), spotter.look(4).second)
        assertEquals(emptySet<String>(), spotter.look(5).second)
    }

    @Test
    fun `clears alerts even when it can't check`() {
        val spotter = Spotter()
        spotter.look(0, plane(km = 5.0))
        assertEquals(emptySet<String>(), spotter.takeGone(midday + Duration.ofMinutes(2)))
        assertEquals(setOf("a"), spotter.takeGone(midday + Duration.ofMinutes(4)))
    }
}
