package au.buzzmoody.overhead

import org.junit.Assert.assertEquals
import org.junit.Test

class MapTilesTest {
    private val melbourne = Position(-37.81, 144.96)

    @Test
    fun `finds the tile a place is on`() {
        val point = worldPoint(melbourne)
        // https://tile.openstreetmap.org/10/924/628.png has the middle of Melbourne on it.
        assertEquals(924, (point.x * 1024).toInt())
        assertEquals(628, (point.y * 1024).toInt())
    }

    @Test
    fun `draws a kilometre the same size as the rings do`() {
        val world = worldWidth(melbourne, pixelsPerKm = 10.0)
        val north = worldPoint(Position(melbourne.lat + 0.0899322, melbourne.lon)) // 10 km
        assertEquals(100.0, (worldPoint(melbourne).y - north.y) * world, 0.5)
    }

    @Test
    fun `enlarges tiles enough to read them`() {
        for (km in listOf(2, 10, 20, 100)) {
            val world = worldWidth(melbourne, pixelsPerKm = 240.0 / km)
            val enlarged = world / (256 shl zoomFor(world))
            assertEquals("At $km km", 2.25, enlarged, 0.75)
        }
    }
}
