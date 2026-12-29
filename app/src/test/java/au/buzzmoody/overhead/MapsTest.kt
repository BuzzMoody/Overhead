package au.buzzmoody.overhead

import org.junit.Assert.assertEquals
import org.junit.Test

class MapsTest {
    @Test
    fun `fits the world in one tile at zoom 0`() {
        // The tile is 512 wide, and drawn 2.5 times as sharp.
        assertEquals(0.0, zoomFor(Position(0.0, 0.0), pixelsPerKm = 512 * 2.5 / 40_075.017), 1e-9)
    }

    @Test
    fun `draws a kilometre the same size as the rings do`() {
        // Maps are stretched away from the equator: twice as big at 60 degrees, which is one zoom.
        val equator = zoomFor(Position(0.0, 0.0), pixelsPerKm = 10.0)
        assertEquals(equator - 1, zoomFor(Position(-60.0, 0.0), pixelsPerKm = 10.0), 1e-9)
        assertEquals(equator + 1, zoomFor(Position(0.0, 0.0), pixelsPerKm = 20.0), 1e-9)
    }
}
