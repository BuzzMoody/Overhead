package au.buzzmoody.overhead

import org.junit.Assert.assertEquals
import org.junit.Test

class AlertTextTest {
    private val home = Position(0.0, 0.0)

    @Test
    fun `says what it is, how high, how fast and where to look`() {
        val text = Alerts.EXAMPLE.toText()
        assertEquals("Boeing 737-800 to Perth", text.title)
        assertEquals("West, 20° up, 12 km. 14,325 ft", text.short)
        assertEquals(
            """
            Look west, 20° up, 12 km away
            14,325 ft and climbing, 685 km/h
            From Melbourne, heading west
            QFA771, VH-VXU, Example only
            """.trimIndent(),
            text.full,
        )
        assertEquals("https://globe.adsbexchange.com/?icao=7c6da0", Alerts.EXAMPLE.plane.link)
    }

    @Test
    fun `leaves out what isn't known`() {
        val text = Sighting(Plane("a", Position(0.004, 0.0)), from = home).toText()
        assertEquals(AlertText("Aircraft", "North, under 1 km", "Look north, under 1 km away"), text)
    }

    @Test
    fun `shortens a long direction so that the height still fits`() {
        val text = Sighting(Plane("a", Position(-0.1, -0.1), altitudeFt = 38_000), home).toText()
        assertEquals("SW, 36° up, 16 km. 38,000 ft", text.short)
        assertEquals("Look south-west, 36° up, 16 km away", text.full.lines().first())
    }

    @Test
    fun `doesn't repeat a registration that's also the callsign`() {
        val plane = Plane("a", Position(0.0, 0.0), callsign = "EXV", registration = "VH-EXV")
        assertEquals("VH-EXV", Sighting(plane, home).toText().full.lines().last())
    }

    @Test
    fun `points out military and police aircraft`() {
        val plane = Plane("a", Position(0.0, 0.0), callsign = "POL30", type = "Bell 429")
        assertEquals("Police: Bell 429", Sighting(plane, home).toText().title)
        assertEquals("Police aircraft", Sighting(plane.copy(type = null), home).toText().title)
        assertEquals(
            "Military: Boeing C-17A",
            Sighting(plane.copy(callsign = null, type = "Boeing C-17A", military = true), home).toText().title,
        )
    }
}
