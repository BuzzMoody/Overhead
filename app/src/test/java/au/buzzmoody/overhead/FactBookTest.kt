package au.buzzmoody.overhead

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FactBookTest {
    @get:Rule val folder = TemporaryFolder()

    /** Lines from the real lists. */
    private val files = mapOf(
        "airlines/schema-01/airlines.csv" to """
            Code,Name,ICAO,IATA,PositioningFlightPattern,CharterFlightPattern
            1B,Abacus International,,1B,,
            QFA,Qantas,QFA,QF,6\d\d\d,
        """,
        "model-type/schema-01/B.csv" to """
            ICAO,Manufacturer,Model,Engines,EngineTypeCode,EnginePlacementCode,SpeciesCode,WakeTurbulenceCode,IsActive
            B738,Boeing,737-800,2,J,,L,M,1
        """,
        "model-type/schema-01/A.csv" to """
            ICAO,Manufacturer,Model,Engines,EngineTypeCode,EnginePlacementCode,SpeciesCode,WakeTurbulenceCode,IsActive
            A139,Agusta,AW-139,2,T,,H,L,1
            AT76,ATR,ATR-72-600,2,T,,L,M,1
        """,
        "model-type/schema-01/C.csv" to """
            ICAO,Manufacturer,Model,Engines,EngineTypeCode,EnginePlacementCode,SpeciesCode,WakeTurbulenceCode,IsActive
            C172,Cessna,172,1,P,,L,L,1
        """,
        "code-blocks/schema-01/code-blocks.csv" to """
            Start,Finish,Count,Bitmask,SignificantBitmask,IsMilitary,CountryISO2
            000000,7FFFFF,8388608,000000,800000,0,ZZ
            400000,43FFFF,262144,400000,FC0000,0,GB
            400040,40007F,64,400040,FFFFC0,0,KY
            7C0000,7FFFFF,262144,7C0000,FC0000,0,AU
        """,
    ).mapKeys { "$STANDING_DATA/${it.key}" }.mapValues { it.value.trimIndent().encodeToByteArray() }

    private val book by lazy { FactBook(folder.root) { files[it] } }

    @Test
    fun `names the airline`() {
        assertEquals("Qantas", book.airline("QFA771"))
        assertNull(book.airline("XYZ1"))
    }

    @Test
    fun `counts the engines`() {
        assertEquals("2 jet engines", book.engines("B738"))
        assertEquals("1 piston engine", book.engines("C172"))
        assertEquals("2 turboprop engines", book.engines("AT76"))
        assertEquals("2 turbine engines", book.engines("A139"))
        assertNull(book.engines("B999"))
        assertNull(book.engines("../x"))
    }

    @Test
    fun `finds the country, even inside another's range`() {
        assertEquals("Australia", book.country("7c6da0"))
        assertEquals("United Kingdom", book.country("4010ee"))
        assertEquals("Cayman Islands", book.country("400041"))
        assertNull(book.country("000001"))
        assertNull(book.country("~00001"))
    }

    @Test
    fun `says so if it's offline`() {
        assertThrows(IOException::class.java) { FactBook(folder.newFolder()) { throw IOException("Offline") }.country("7c6da0") }
    }
}
