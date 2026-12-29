package au.buzzmoody.overhead

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RouteTest {
    @get:Rule val folder = TemporaryFolder()

    private val sydney = Airport("YSSY", "Sydney", Position(-33.946, 151.177))
    private val singapore = Airport("WSSS", "Singapore", Position(1.350, 103.994))
    private val london = Airport("EGLL", "London", Position(51.471, -0.462))
    private val melbourne = Airport("YMML", "Melbourne", Position(-37.673, 144.843))

    private fun plane(at: Position, track: Double? = null, callsign: String = "QFA1") =
        Plane("a", at, callsign = callsign, track = track)

    @Test
    fun `finds which leg a plane is on`() {
        val stops = listOf(sydney, singapore, london)
        assertEquals(Leg(sydney, singapore), currentLeg(stops, plane(Position(-25.0, 135.0), track = 310.0)))
        assertEquals(Leg(singapore, london), currentLeg(stops, plane(Position(20.0, 75.0), track = 320.0)))
    }

    @Test
    fun `tells there from back`() {
        val stops = listOf(sydney, melbourne, sydney)
        val halfway = Position(-35.8, 148.0)
        assertEquals("Melbourne", currentLeg(stops, plane(halfway, track = 235.0))?.to?.place)
        assertEquals("Sydney", currentLeg(stops, plane(halfway, track = 55.0))?.to?.place)
    }

    @Test
    fun `doesn't believe a route the plane isn't on`() {
        val stops = listOf(sydney, melbourne)
        assertNull(currentLeg(stops, plane(Position(-31.95, 115.86))))
        assertNull(currentLeg(stops, plane(Position(-35.8, 148.0), track = 55.0)))
        // Turning after take-off.
        assertEquals("Melbourne", currentLeg(stops, plane(Position(-33.9, 151.3), track = 90.0))?.to?.place)
    }

    @Test
    fun `tidies flight numbers`() {
        assertEquals("QFA1", flightNumber("QFA001"))
        assertEquals("QLK12D", flightNumber("QLK12D"))
        assertEquals("QLK0D", flightNumber("QLK0D"))
        assertNull(flightNumber("ABC"))
        assertNull(flightNumber("N123AB"))
    }

    @Test
    fun `reads quoted CSV`() {
        val row = parseCsv("\uFEFFCode,Name\r\nYAAA,\"The \"\"Big\"\", field\"\r\n").single()
        assertEquals("YAAA", row["Code"])
        assertEquals("The \"Big\", field", row["Name"])
    }

    private val files = mapOf(
        "routes/schema-01/Q/QFA-all.csv" to
            "Callsign,Code,Number,AirlineCode,AirportCodes\nQFA1,QFA,1,QFA,YSSY-WSSS-EGLL\nQFA771,QFA,771,QFA,YMML-YPPH",
        "airports/schema-01/Y/YM.csv" to
            "Code,Name,ICAO,IATA,Location,CountryISO2,Latitude,Longitude,AltitudeFeet\n" +
            "YMML,Melbourne International Airport,YMML,MEL,Melbourne,AU,-37.673302,144.843002,434",
        "airports/schema-01/Y/YP.csv" to
            "Code,Name,ICAO,IATA,Location,CountryISO2,Latitude,Longitude,AltitudeFeet\n" +
            "YPPH,Perth International Airport,YPPH,PER,Perth,AU,-31.940300,115.967003,67",
    )

    @Test
    fun `looks up a route once, then remembers it`() {
        val asked = mutableListOf<String>()
        val book = RouteBook(folder.root) { address ->
            asked += address
            files[address.substringAfter("/main/")]?.encodeToByteArray()
        }
        val plane = plane(Position(-37.601, 144.170), track = 274.0, callsign = "QFA771")

        repeat(2) { assertEquals("Perth", book.legFor(plane)?.to?.place) }
        assertNull(book.legFor(plane.copy(callsign = "QFA9999")))
        repeat(2) { assertNull(book.legFor(plane.copy(callsign = "XYZ1"))) }
        assertNull(book.legFor(plane.copy(callsign = null)))
        assertEquals(4, asked.size)
    }

    @Test
    fun `uses an old copy when there's no connection`() {
        val plane = plane(Position(-37.601, 144.170), callsign = "QFA771")
        RouteBook(folder.root) { files[it.substringAfter("/main/")]?.encodeToByteArray() }.legFor(plane)
        folder.root.listFiles()!!.forEach { it.setLastModified(0) }

        val offline = RouteBook(folder.root) { throw IOException("Offline") }
        assertEquals("Perth", offline.legFor(plane)?.to?.place)
        assertThrows(IOException::class.java) { offline.legFor(plane.copy(callsign = "JST1")) }
    }
}
