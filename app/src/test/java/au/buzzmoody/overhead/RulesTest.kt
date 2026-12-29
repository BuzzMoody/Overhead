package au.buzzmoody.overhead

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val home = Position(-33.87, 151.21)
    private val midday = Instant.parse("2026-12-29T02:00:00Z")
    private val midnight = Instant.parse("2026-12-29T13:00:00Z")
    private val settings = Settings()

    private fun plane(hex: String = "a", ft: Int? = 3_000, callsign: String? = null, military: Boolean = false) =
        Plane(hex, home, callsign = callsign, altitudeFt = ft, military = military)

    @Test
    fun `low planes have to be closer than high ones`() {
        assertTrue(settings.allows(plane(), 10.0, daytime = true))
        assertFalse(settings.allows(plane(), 10.1, daytime = true))
        assertTrue(settings.allows(plane(ft = 38_000), 30.0, daytime = true))
        assertFalse(settings.allows(plane(ft = 38_000), 30.1, daytime = true))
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
}
