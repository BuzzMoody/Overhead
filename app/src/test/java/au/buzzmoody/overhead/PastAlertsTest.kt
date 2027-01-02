package au.buzzmoody.overhead

import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The database that the alerts are kept in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PastAlertsTest {
    @get:Rule val folder = TemporaryFolder()
    private val oldFile get() = File(folder.root, "alerts.json")
    private val usualZone = TimeZone.getDefault()
    private val opened = mutableListOf<PastAlerts>()

    @Before
    fun `use the same time zone everywhere`() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After
    fun close() {
        opened.forEach { it.close() }
        TimeZone.setDefault(usualZone)
    }

    private fun open() = PastAlerts(RuntimeEnvironment.getApplication(), folder.root).also { opened += it }

    private fun alert(minutesAgo: Long, hex: String = "7c6da0", registration: String? = "VH-VXU") =
        PastAlert.of(Alerts.EXAMPLE, NOW - Duration.ofMinutes(minutesAgo)).copy(hex = hex, registration = registration)

    private suspend fun PastAlerts.found(search: Search = Search(), most: Int = 100, without: Set<String> = emptySet()) =
        find(search, most, without)

    private suspend fun PastAlerts.alerts(search: Search = Search()) = found(search).visits.map { it.alert }

    @Test
    fun `alerts are still there after a restart, newest first, however old they are`() = runBlocking {
        val bare = alert(3).copy(
            registration = null, destination = null, altitudeFt = null, callsign = null, owner = null, typeCode = null, built = null,
            speedKnots = null, climbFtPerMin = null, track = null,
        )
        val old = alert(3 * 365 * 24 * 60)
        open().run {
            add(bare)
            add(old)
            add(alert(2))
            // The same one again changes nothing.
            add(alert(2))
            close()
        }
        open().run {
            assertEquals(listOf(alert(2), bare, old), alerts())
            assertEquals(old.at, found().since)
            assertEquals(bare, withId(bare.id))
            assertNull(withId("7c6da0 1"))
        }
    }

    @Test
    fun `it keeps what older versions saved`() = runBlocking {
        val first = """{"at":${NOW.epochSecond - 60},"hex":"7c6da0","shape":"AIRLINER","name":"Boeing 737-800","to":"Perth",""" +
            """"ft":14325,"look":"W","km":12,"lat":-37.8,"lon":144.8}"""
        val latest = """{"at":${NOW.epochSecond},"hex":"7c6da0","shape":"AIRLINER","kind":"COMMERCIAL","name":"Boeing 737-800",""" +
            """"reg":"VH-VXU","to":"Perth","ft":14325,"look":"W","km":12,"lat":-37.8,"lon":144.8,"call":"QFA771","knots":370.5}"""
        oldFile.writeText("[$latest,$first]")
        val saved = open().run { alerts().also { close() } }
        val bare = alert(0).copy(callsign = null, owner = null, typeCode = null, built = null, speedKnots = null, climbFtPerMin = null, track = null)
        assertEquals(
            listOf(bare.copy(callsign = "QFA771", speedKnots = 370.5), bare.copy(at = NOW.minusSeconds(60), kind = Kind.OTHER, registration = null)),
            saved,
        )
        assertFalse(oldFile.exists())
        // Only once.
        assertEquals(saved, open().alerts())
    }

    @Test
    fun `a damaged old file doesn't get in the way`() = runBlocking {
        for (damaged in listOf("", "[{\"at\":1", "[{}]", "{}")) {
            oldFile.writeText(damaged)
            open().run {
                assertTrue(alerts().isEmpty())
                add(alert(0))
                assertEquals(1, alerts().size)
                close()
            }
            folder.root.listFiles()!!.forEach(File::delete)
        }
    }

    @Test
    fun `how many times the same aircraft has been over`() = runBlocking {
        val past = open()
        val visits = listOf(
            // The first one is from before registrations were saved.
            alert(50, registration = null), alert(40), alert(30, hex = "7c0000"), alert(20, hex = "7c0001", registration = "VH-ABC"),
            // Made up by a receiver, so these could be any aircraft.
            alert(10, hex = "~00001", registration = null), alert(5, hex = "~00001", registration = null),
        )
        visits.forEach { past.add(it) }
        assertEquals(listOf(1, 1, 1, 2, 3, 2), past.found().visits.map { it.times })
        assertEquals(visits.take(3).reversed(), past.allFor("7c6da0", "VH-VXU"))
        assertEquals(visits.take(2).reversed(), past.allFor("7c6da0", null))
        assertEquals(emptyList<PastAlert>(), past.allFor("~00001", null))
        val planes = listOf(Alerts.EXAMPLE.plane, Alerts.EXAMPLE.plane.copy(hex = "7c9999", registration = "VH-NEW"))
        assertEquals(mapOf("7c6da0" to 3, "7c9999" to 0), past.timesFor(planes))
    }

    @Test
    fun `it gives as many as it's asked for, and counts them all`() = runBlocking {
        val past = open()
        for (i in 1L..5) past.add(alert(i, hex = "$i"))
        past.found(most = 2).run {
            assertEquals(listOf("1", "2"), visits.map { it.alert.hex })
            assertEquals(5, matching)
            assertEquals(5, all)
        }
        past.found(Search("perth"), most = 2, without = setOf(alert(1, "1").id, alert(3, "3").id)).run {
            assertEquals(listOf("2", "4"), visits.map { it.alert.hex })
            assertEquals(3, matching)
            assertEquals(3, all)
        }
    }

    @Test
    fun `one day at a time`() = runBlocking {
        val past = open()
        suspend fun day(date: LocalDate, vararg types: AircraftType, without: Set<String> = emptySet()) =
            past.day(date, types.toSet(), without, TODAY)
        day(TODAY).run {
            assertNull(since)
            assertNull(later)
            assertEquals(0, all)
        }
        // It's 11:42 pm.
        val ages = listOf<Long>(0, 23 * 60 + 42, 23 * 60 + 43, 47 * 60 + 42, 400 * 24 * 60)
        for (age in ages) past.add(alert(age))
        val helicopter = alert(5 * 24 * 60, "heli", registration = null).copy(shape = Shape.HELICOPTER)
        past.add(helicopter)
        fun PastAlerts.Day.minutes() = visits.map { Duration.between(it.alert.at, NOW).toMinutes() }
        val yesterday = TODAY.minusDays(1)
        day(TODAY).run {
            assertEquals(ages.take(2), minutes())
            assertEquals(listOf(5, 5), visits.map { it.times })
            assertEquals(2, all)
            assertEquals(yesterday, earlier)
            assertNull(later)
            assertEquals(TODAY.minusDays(400), since)
        }
        day(yesterday).run {
            assertEquals(ages.subList(2, 4), minutes())
            assertEquals(TODAY.minusDays(5), earlier)
            assertEquals(TODAY, later)
        }
        // The arrows skip days with none of them, but always go back to today.
        day(yesterday, AircraftType.HELICOPTER).run {
            assertEquals(emptyList<Visit>(), visits)
            assertEquals(2, all)
            assertEquals(TODAY.minusDays(5), earlier)
            assertEquals(TODAY, later)
        }
        day(TODAY.minusDays(400)).run {
            assertNull(earlier)
            assertEquals(TODAY.minusDays(5), later)
        }
        assertEquals(ages.subList(1, 2), day(TODAY, without = setOf(alert(0).id)).minutes())
        // If the clock was put back.
        past.add(alert(-3 * 24 * 60))
        assertEquals(3, day(TODAY).all)
        assertEquals(TODAY, day(yesterday).later)
    }

    @Test
    fun `how busy each day was`() = runBlocking {
        val past = open()
        suspend fun bars(last: LocalDate, vararg types: AircraftType, without: Set<String> = emptySet()) =
            past.bars(last, types.toSet(), without, TODAY, many = 4).counts
        assertEquals(emptyList<Int>(), bars(TODAY))
        past.add(alert(0))
        assertEquals(listOf(1), bars(TODAY))
        for (age in listOf<Long>(60, 48 * 60, 49 * 60)) past.add(alert(age))
        past.add(alert(50 * 60, "heli").copy(shape = Shape.HELICOPTER))
        assertEquals(listOf(2, 0, 3), bars(TODAY))
        assertEquals(listOf(1, 0, 3), bars(TODAY, without = setOf(alert(0).id)))
        assertEquals(listOf(0, 0, 1), bars(TODAY, AircraftType.HELICOPTER))
        past.add(alert(9 * 24 * 60))
        assertEquals(listOf(2, 0, 3, 0), bars(TODAY))
        assertEquals(listOf(0, 3, 0, 0), bars(TODAY.minusDays(1)))
        assertEquals(listOf(0, 1), bars(TODAY.minusDays(8)))
    }

    @Test
    fun `alerts without a registration are given theirs`() = runBlocking {
        val past = open()
        // One that's had it since, one whose address says it, and the rest, which have to be looked up.
        for ((i, hex) in listOf("780a3b", "7c0026", "c00001", "c00001", "c00002", "~00001").withIndex()) past.add(alert(i + 1L, hex, null))
        past.add(alert(0, "780a3b", "B-KQI"))
        val asked = mutableListOf<String>()
        suspend fun fill(answer: (String) -> String?) = past.addRegistrations { hex -> answer(hex.also { asked += it }) }
        suspend fun registrations() = past.alerts().map { it.registration }

        fill { throw IOException("No connection") }
        assertEquals(listOf("B-KQI", "B-KQI", "VH-ABC", null, null, null, null), registrations())
        fill { if (it == "c00001") "C-101" else null }
        assertEquals(listOf("B-KQI", "B-KQI", "VH-ABC", "C-101", "C-101", null, null), registrations())
        // None of them are asked about again.
        fill { fail("It asked about $it").let { null } }
        assertEquals(listOf("c00001", "c00001", "c00002"), asked)
        assertEquals(listOf("7c0026"), past.alerts(Search("vhabc")).map { it.hex })
        assertEquals(2, past.found(Search("c101")).visits.first().times)
    }

    @Test
    fun `Australian addresses say the registration`() {
        for ((hex, registration) in mapOf("7c0000" to "VH-AAA", "7c0026" to "VH-ABC", "7c6da0" to "VH-VXU", "7c822d" to "VH-ZZZ")) {
            assertEquals(registration, PastAlerts.australian(hex))
        }
        for (hex in listOf("7bffff", "7c001a", "7c822e", "7cf900", "780a3b", "army")) assertNull(hex, PastAlerts.australian(hex))
    }

    @Test
    fun `looking for words`() = runBlocking {
        val alert = alert(0).copy(destination = "Malé")
        val past = open()
        past.add(alert)
        suspend fun finds(words: String) = past.alerts(Search(words)).isNotEmpty()
        for (words in listOf("", " ", "-", "%", "'", "boeing", "737", "737-800", "737800", "VH-VXU", "vhvxu", "vxu", "male", "MALÉ", " boeing  male ", "airliner")) {
            assertTrue(words, finds(words))
        }
        for (words in listOf("airbus", "boeing perth", "boeingvh", "helicopter")) assertFalse(words, finds(words))
        past.add(alert(1, "2", registration = null).copy(shape = Shape.HELICOPTER, name = "Robinson R44"))
        assertEquals(listOf("2"), past.alerts(Search("helicopter")).map { it.hex })
        assertEquals(listOf(alert), past.alerts(Search("vxu")))
    }

    @Test
    fun `looking for types`() = runBlocking {
        fun find(vararg types: AircraftType) = Search(types = types.toSet())
        val example = Alerts.EXAMPLE.plane
        val planes = mapOf(
            "airliner" to example,
            "police" to example.copy(callsign = "POL30", category = "A7"),
            "army" to example.copy(callsign = null, military = true, category = "A7"),
            "jet" to example.copy(callsign = null, military = true),
            "light" to example.copy(callsign = null, category = "A1"),
        )
        val past = open()
        for ((name, plane) in planes) past.add(PastAlert.of(Alerts.EXAMPLE.copy(plane = plane.copy(hex = name)), NOW))
        suspend fun found(search: Search) = past.alerts(search).map { it.hex }.toSet()
        assertEquals(planes.keys, found(find()))
        assertEquals(setOf("airliner"), found(find(AircraftType.AIRLINER)))
        assertEquals(setOf("light"), found(find(AircraftType.LIGHT_PLANE)))
        assertEquals(setOf("police", "army"), found(find(AircraftType.HELICOPTER)))
        assertEquals(setOf("army", "jet"), found(find(AircraftType.MILITARY)))
        assertEquals(setOf("police"), found(find(AircraftType.POLICE)))
        assertEquals(setOf("police", "light"), found(find(AircraftType.POLICE, AircraftType.LIGHT_PLANE)))
        assertEquals(setOf("police"), found(Search("police", setOf(AircraftType.HELICOPTER))))
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-29T23:42:00Z")
        val TODAY: LocalDate = LocalDate.ofInstant(NOW, ZoneOffset.UTC)
    }
}
