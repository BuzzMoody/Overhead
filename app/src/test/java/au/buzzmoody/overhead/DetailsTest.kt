package au.buzzmoody.overhead

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsTest {
    private val example = Alerts.EXAMPLE
    private val perth = example.leg!!

    private fun List<Fact>.of(label: String) = single { it.label == label }

    @Test
    fun `fills each row with one wide fact or two others`() {
        val (a, b, c) = listOf("a", "b", "c").map { Fact(it, it) }
        val wide = Fact("wide", "wide", wide = true)
        assertEquals(listOf(listOf(a, b), listOf(c)), listOf(a, b, c).inRows())
        assertEquals(listOf(listOf(a), listOf(wide), listOf(b, c)), listOf(a, wide, b, c).inRows())
        assertEquals(emptyList<List<Fact>>(), emptyList<Fact>().inRows())
    }

    @Test
    fun `says what it's doing, in plain words`() {
        val facts = example.copy(plane = example.plane.copy(mach = 0.548, outsideC = -17, windKnots = 33.0, windFrom = 297.0)).doing()
        assertEquals(Fact("Where to look", "W, 20° up", "12 km away"), facts.of("Where to look"))
        assertEquals(Fact("Altitude", "14,325 ft", "Climbing 2,720 ft a minute"), facts.of("Altitude"))
        assertEquals(Fact("Speed", "685 km/h", "Mach 0.55"), facts.of("Speed"))
        assertEquals(Fact("Heading", "West", "274°"), facts.of("Heading"))
        assertEquals("\u221217 °C", facts.of("Outside").value)
        assertEquals(Fact("Wind up there", "61 km/h", "From the north-west"), facts.of("Wind up there"))
    }

    @Test
    fun `leaves out what it doesn't send`() {
        val bare = Sighting(Plane("7c0000", example.plane.position), example.from)
        assertEquals(listOf("Where to look"), bare.doing().map { it.label })
        assertEquals(listOf("Transponder"), bare.plane.identity(Facts(), 2026).map { it.label })
    }

    @Test
    fun `leaves out a Mach number that can't be right`() {
        // A Cessna 402 sent this.
        val odd = example.plane.copy(speedKnots = 137.0, mach = 0.78)
        assertNull(odd.doing(null).of("Speed").note)
    }

    @Test
    fun `puts an emergency first`() {
        assertEquals(Fact("Emergency", "General emergency", "Squawk 7700", wide = true), example.plane.copy(squawk = "7700").doing(null)[0])
        val usual = example.plane.copy(squawk = "3105")
        assertNull(usual.emergency)
        assertEquals("3105", usual.doing(null).of("Squawk").value)
    }

    @Test
    fun `says what it is, with what was looked up`() {
        val facts = example.plane.copy(owner = null, built = 2003, typeCode = "B738")
            .identity(Facts("Qantas", "An owner", "2 jet engines", "Australia"), 2026)
        assertEquals(Fact("Flight", "QFA771", "Qantas"), facts.of("Flight"))
        assertEquals(Fact("Registration", "VH-VXU", "Australia"), facts.of("Registration"))
        assertEquals("An owner", facts.of("Owner").value)
        assertEquals("23 years old", facts.of("Built").note)
        assertEquals("7C6DA0", facts.of("Transponder").value)
        assertEquals("This year", example.plane.copy(built = 2026).identity(Facts(), 2026).of("Built").note)
    }

    @Test
    fun `sums up who it is`() {
        assertEquals("Qantas · QFA771 · VH-VXU", example.plane.summary(Facts("Qantas")))
        assertEquals("VH-EXV", example.plane.copy(callsign = "EXV", registration = "VH-EXV").summary(Facts()))
        assertEquals("", Plane("7c0000", example.plane.position).summary(Facts()))
    }

    @Test
    fun `says how far along its flight it is`() {
        assertEquals("11 km flown · 2,701 km to go, about 3 h 55 min", perth.soFar(example.plane))
        // On its way down, or it doesn't send its speed.
        assertEquals("11 km flown · 2,701 km to go", perth.soFar(example.plane.copy(speedKnots = 90.0)))
        assertEquals("11 km flown · 2,701 km to go", perth.soFar(example.plane.copy(speedKnots = null)))
        assertTrue(perth.progress(example.plane.position) in 0f..0.01f)
        assertEquals(1f, perth.progress(perth.to.position))
    }

    @Test
    fun `rounds the time that's left`() = assertEquals(
        listOf("5 min", "35 min", "1 h", "1 h 5 min"),
        listOf(1.0, 34.0, 58.0, 64.0).map(::duration),
    )

    @Test
    fun `an alert keeps what's needed to find its route`() {
        val details = Details(PastAlert.of(example, Instant.EPOCH))
        assertEquals("QFA", details.plane.airline)
        assertEquals(perth, currentLeg(listOf(perth.from, perth.to), details.plane))
        assertEquals(listOf("Where it was", "Altitude", "Speed", "Heading"), details.alertSaid().map { it.label })
    }
}
