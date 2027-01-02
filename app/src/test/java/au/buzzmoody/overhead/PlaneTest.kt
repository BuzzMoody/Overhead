package au.buzzmoody.overhead

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaneTest {
    @Test
    fun `reads a full reply`() {
        val plane = Plane.parseAll(
            """{"ac":[{"hex":"7c6da0","type":"adsb_icao","flight":"QFA771  ","r":"VH-VXU","t":"B738",
            "desc":"BOEING 737-800","ownOp":"QANTAS AIRWAYS LIMITED","alt_baro":14325,"gs":370.1,"track":274.49,
            "baro_rate":2720,"year":"2003","squawk":"4240","nav_altitude_mcp":36000,"mach":0.548,"wd":297,"ws":33,"oat":-17,
            "lat":-37.601267,"lon":144.169882,"seen_pos":0.237}],"total":1}""",
        ).single()

        assertEquals("QFA771", plane.callsign)
        assertEquals("VH-VXU", plane.registration)
        assertEquals("Boeing 737-800", plane.type)
        assertEquals("Qantas Airways", plane.owner)
        assertEquals(14_325, plane.altitudeFt)
        assertEquals(370.1, plane.speedKnots!!, 0.0)
        assertEquals(Kind.COMMERCIAL, plane.kind)
        assertEquals(listOf("B738", 2003, "4240", 36_000), plane.run { listOf(typeCode, built, squawk, setAltitudeFt) })
        assertEquals(listOf(0.548, 297.0, 33.0, -17), plane.run { listOf(mach, windFrom, windKnots, outsideC) })
    }

    @Test
    fun `copes with a plane that says very little`() {
        val plane = Plane.parseAll("""{"ac":[{"hex":"~2abc12","lat":-37.6,"lon":144.1}]}""").single()

        assertNull(plane.callsign)
        assertNull(plane.type)
        assertNull(plane.altitudeFt)
        assertTrue(plane.isLow)
        assertEquals(Kind.OTHER, plane.kind)
    }

    @Test
    fun `uses the GPS altitude when there is no other`() {
        assertEquals(900, Plane.parseAll("""{"ac":[{"hex":"a","lat":1,"lon":1,"alt_geom":900}]}""").single().altitudeFt)
    }

    @Test
    fun `leaves out anything on the ground, out of date or without a position`() {
        val planes = Plane.parseAll(
            """{"ac":[{"hex":"a","lat":1,"lon":1,"alt_baro":"ground"},{"hex":"b","alt_baro":900},
            {"hex":"c","lat":1,"lon":1,"alt_baro":900,"seen_pos":90},
            {"hex":"d","lat":1,"lon":1,"t":"GND"},{"hex":"e","lat":1,"lon":1,"category":"C2"}]}""",
        )
        assertEquals(emptyList<Plane>(), planes)
    }

    @Test
    fun `tells the kinds apart`() {
        fun kind(callsign: String? = null, owner: String? = null, military: Boolean = false) =
            Plane("a", Position(0.0, 0.0), callsign = callsign, owner = owner, military = military).kind

        assertEquals(Kind.POLICE, kind(callsign = "POL30"))
        assertEquals(Kind.POLICE, kind(callsign = "POLAIR1"))
        assertEquals(Kind.POLICE, kind(owner = "NSW Police Force"))
        assertEquals(Kind.POLICE, kind(callsign = "POL30", military = true))
        assertEquals(Kind.MILITARY, kind(callsign = "ASY123", military = true))
        assertEquals(Kind.COMMERCIAL, kind(callsign = "QLK12D"))
        // A small plane uses its registration, without the VH.
        assertEquals(Kind.OTHER, kind(callsign = "ABC"))
        assertEquals(Kind.OTHER, kind(callsign = "N123AB"))
    }

    @Test
    fun `picks a shape for each plane`() {
        val plane = Plane("a", Position(0.0, 0.0))
        assertEquals(Shape.AIRLINER, plane.copy(callsign = "QFA771").shape)
        assertEquals(Shape.AIRLINER, plane.copy(callsign = "QFA771", category = "A3").shape)
        assertEquals(Shape.LIGHT_PLANE, plane.copy(callsign = "EXV", category = "A1").shape)
        assertEquals(Shape.LIGHT_PLANE, plane.shape)
        assertEquals(Shape.HELICOPTER, plane.copy(callsign = "POL30", category = "A7").shape)
        assertEquals(Shape.HELICOPTER, plane.copy(military = true, category = "A7").shape)
        assertEquals(Shape.MILITARY, plane.copy(military = true, category = "A5").shape)
    }

    @Test
    fun `knows which airline it's flying for`() {
        val plane = Plane("a", Position(0.0, 0.0))
        assertEquals("QFA", plane.copy(callsign = "QFA771").airline)
        assertNull(plane.copy(callsign = "EXV").airline)
        assertNull(plane.copy(callsign = "RAF123", military = true).airline)
    }

    @Test
    fun `tidies names`() {
        assertEquals("Goonoo Goonoo Pastoral", tidyName("GOONOO GOONOO PASTORAL PTY LTD"))
        assertEquals("Pel-air Aviation (NSW Ambulance)", tidyName("PEL-AIR AVIATION PTY LTD (NSW AMBULANCE)"))
        assertEquals("Robinson R-44 Raven", tidyName("ROBINSON R-44 Raven"))
        assertEquals("ATR 72-600", tidyName("ATR 72-600"))
        assertEquals("The Scout Association of Australia", tidyName("THE SCOUT ASSOCIATION OF AUSTRALIA"))
        assertEquals("De Havilland DHC-2 Beaver", tidyName("DE HAVILLAND DHC-2 Beaver"))
        assertEquals("Pegasus Air Services", tidyName("PEGASUS AIR SERVICES PTY LTD"))
    }

    @Test
    fun `asks for a rough position and whole nautical miles`() {
        assertEquals(
            "https://opendata.adsb.fi/api/v3/lat/-33.87/lon/151.21/dist/17",
            AdsbFi.address(Position(-33.868812, 151.209295), 30),
        )
    }

    @Test
    fun `low means under ten thousand feet`() {
        val plane = Plane("a", Position(0.0, 0.0), altitudeFt = 9_999)
        assertTrue(plane.isLow)
        assertFalse(plane.copy(altitudeFt = 10_000).isLow)
    }
}
