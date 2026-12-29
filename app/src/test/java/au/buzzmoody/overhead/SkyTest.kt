package au.buzzmoody.overhead

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyTest {
    private val sydney = Position(-33.87, 151.21)
    private val melbourne = Position(-37.81, 144.96)

    @Test
    fun `measures distance and direction`() {
        assertEquals(713.0, distanceKm(sydney, melbourne), 3.0)
        assertEquals("south-west", compass(bearing(sydney, melbourne)))
        assertEquals("north", compass(359.0))
        assertEquals("north", compass(bearing(sydney, Position(-33.0, 151.21))))
        assertEquals("east", compass(bearing(sydney, Position(-33.87, 152.0))))
    }

    @Test
    fun `knows when the sun is up in Sydney in summer`() {
        // Sunrise is at about 5:45 am and sunset at about 8:09 pm, daylight saving time.
        assertFalse(isDaytime(Instant.parse("2026-12-28T18:38:00Z"), sydney))
        assertTrue(isDaytime(Instant.parse("2026-12-28T18:52:00Z"), sydney))
        assertTrue(isDaytime(Instant.parse("2026-12-29T09:02:00Z"), sydney))
        assertFalse(isDaytime(Instant.parse("2026-12-29T09:16:00Z"), sydney))
    }

    @Test
    fun `knows when the sun is up in London in winter`() {
        // Sunrise is at about 8:06 am and sunset at about 3:58 pm.
        val london = Position(51.51, -0.13)
        assertFalse(isDaytime(Instant.parse("2026-12-29T07:58:00Z"), london))
        assertTrue(isDaytime(Instant.parse("2026-12-29T08:14:00Z"), london))
        assertTrue(isDaytime(Instant.parse("2026-12-29T15:50:00Z"), london))
        assertFalse(isDaytime(Instant.parse("2026-12-29T16:06:00Z"), london))
    }
}
