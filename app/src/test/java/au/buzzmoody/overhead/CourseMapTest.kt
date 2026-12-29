package au.buzzmoody.overhead

import org.junit.Assert.assertEquals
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
}
