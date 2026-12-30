package au.buzzmoody.overhead

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CourseMapTest {
    @Test
    fun `places a plane east and north of you`() {
        val point = offset(Position(-33.87, 151.21), Position(-33.78, 151.21))
        assertEquals(0.0, point.east, 0.01)
        assertEquals(10.0, point.north, 0.05)
    }

    @Test
    fun `fits the plane inside the outer ring`() {
        assertEquals(2, outerRingKm(0.3))
        assertEquals(10, outerRingKm(9.0))
        assertEquals(20, outerRingKm(9.5))
        assertEquals(100, outerRingKm(80.0))
        assertEquals(120, outerRingKm(100.0))
    }

    @Test
    fun `finds the plane under a finger`() {
        val here = Position(-33.87, 151.21)
        val north = Sighting(Plane("north", Position(-33.78, 151.21)), here) // 10 km away
        val near = Sighting(Plane("near", Position(-33.79, 151.21)), here)
        val nearby = Nearby(here, listOf(north, near), LocalTime.NOON)
        val frame = RadarFrame(800f, 400f, dp = 1f, outerKm = 10)
        assertEquals("north", frame.planeAt(400f, 26f, nearby)?.plane?.hex)
        assertEquals("near", frame.planeAt(405f, 50f, nearby)?.plane?.hex)
        assertNull(frame.planeAt(200f, 26f, nearby))
    }

    @Test
    fun `suits the shape of the screen`() {
        fun of(width: Int, height: Int, folds: Boolean = false, standing: Boolean = false) =
            arranged(width.toFloat(), height.toFloat(), folds, standing)
        assertEquals(Arranged.PHONE, of(412, 915))
        assertEquals(Arranged.WIDE, of(915, 412))
        assertEquals(Arranged.BOOK, of(852, 883))
        assertEquals(Arranged.BOOK, of(883, 660, folds = true))
        assertEquals(Arranged.TABLETOP, of(883, 852, folds = true, standing = true))
        assertEquals(Arranged.PHONE, of(420, 850, folds = true, standing = true))
        assertEquals(Arranged.WIDE, of(960, 600))
        assertEquals(Arranged.WIDEST, of(1280, 800))
        assertEquals(Arranged.TALL, of(800, 1280))
    }
}
