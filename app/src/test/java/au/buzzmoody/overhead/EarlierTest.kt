package au.buzzmoody.overhead

import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EarlierTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "alerts.json")

    private fun alert(minutesAgo: Long, hex: String = "7c6da0") =
        PastAlert.of(Alerts.EXAMPLE, NOW - Duration.ofMinutes(minutesAgo)).copy(hex = hex)

    private fun sighting(hex: String) = Alerts.EXAMPLE.copy(plane = Alerts.EXAMPLE.plane.copy(hex = hex))

    @Test
    fun `it says what the alert said`() {
        val alert = alert(0)
        assertEquals("Boeing 737-800", alert.name)
        assertEquals("VH-VXU", alert.registration)
        assertEquals("To Perth \u00b7 14,325 ft \u00b7 W, 12 km", alert.details())
        assertEquals("To Perth \u00b7 14,325 ft", alert.details(short = true))
        val unknown = alert.copy(destination = null, altitudeFt = null, km = 0)
        assertEquals("W, <1 km", unknown.details(short = true))
        val police = Alerts.EXAMPLE.copy(plane = Alerts.EXAMPLE.plane.copy(callsign = "POL30"))
        assertEquals("Police: Boeing 737-800", PastAlert.of(police, NOW).name)
    }

    @Test
    fun `it links to where the aircraft was, but only roughly`() = assertEquals(
        "https://globe.adsbexchange.com/?icao=7c6da0&lat=-37.8&lon=144.8&zoom=10&showTrace=2026-12-29&timestamp=1798587720",
        alert(0).link,
    )

    @Test
    fun `how long ago`() {
        fun after(seconds: Long) = ago(NOW, NOW.plusSeconds(seconds))
        assertEquals("Just now", after(-5))
        assertEquals("Just now", after(59))
        assertEquals("1 min ago", after(60))
        assertEquals("59 min ago", after(3599))
        assertEquals("1 h ago", after(3600))
        assertEquals("23 h ago", after(86_399))
    }

    @Test
    fun `it goes back 12 or 24 hours`() {
        val alerts = listOf(alert(719), alert(720), alert(1439), alert(1440))
        assertEquals(alerts.take(1), alerts.earlier(12, emptyList(), NOW))
        assertEquals(alerts.take(3), alerts.earlier(24, emptyList(), NOW))
    }

    @Test
    fun `an aircraft that's still in range isn't listed twice, but its earlier visits are`() {
        val alerts = listOf(alert(5, "a"), alert(6, "b"), alert(300, "a"))
        assertEquals(alerts.drop(1), alerts.earlier(24, listOf(sighting("a")), NOW))
        assertEquals(alerts, alerts.earlier(24, emptyList(), NOW))
    }

    @Test
    fun `yesterday starts at midnight where you are`() {
        val alerts = listOf(alert(10), alert(11 * 60))
        // 11:42 pm in UTC, and 10:42 am in Melbourne.
        assertEquals(mapOf("Today" to alerts), alerts.byDay(NOW, ZoneOffset.UTC))
        val melbourne = ZoneId.of("Australia/Melbourne")
        assertEquals(mapOf("Today" to alerts.take(1), "Yesterday" to alerts.drop(1)), alerts.byDay(NOW, melbourne))
    }

    @Test
    fun `alerts are still there after a restart, newest first`() = runBlocking {
        val bare = alert(3).copy(registration = null, destination = null, altitudeFt = null)
        PastAlerts(file, NOW).run {
            add(bare)
            add(alert(2))
        }
        assertEquals(listOf(alert(2), bare), PastAlerts(file, NOW).all.value)
        assertEquals(listOf("alerts.json"), folder.root.list()?.toList())
    }

    @Test
    fun `alerts from before registrations and details were saved are still there`() {
        val saved = """{"at":${NOW.epochSecond},"hex":"7c6da0","shape":"AIRLINER","name":"Boeing 737-800","to":"Perth",""" +
            """"ft":14325,"look":"W","km":12,"lat":-37.8,"lon":144.8}"""
        file.writeText("[$saved]")
        val old = alert(0).copy(
            kind = Kind.OTHER, registration = null, callsign = null, owner = null, speedKnots = null, climbFtPerMin = null, track = null,
        )
        assertEquals(listOf(old), PastAlerts(file, NOW).all.value)
    }

    @Test
    fun `looking for words`() {
        val alert = alert(0).copy(destination = "Malé")
        fun finds(words: String) = Search(words).finds(alert)
        for (words in listOf("", " ", "boeing", "737", "737-800", "737800", "VH-VXU", "vhvxu", "vxu", "male", "MALÉ", " boeing  male ", "airliner")) {
            assertTrue(words, finds(words))
        }
        for (words in listOf("airbus", "boeing perth", "boeingvh", "helicopter")) assertFalse(words, finds(words))
        assertFalse(Search("vxu").finds(alert.copy(registration = null)))
        assertTrue(Search("helicopter").finds(alert.copy(shape = Shape.HELICOPTER, name = "Robinson R44")))
    }

    @Test
    fun `looking for types`() {
        fun find(vararg types: AircraftType) = Search(types = types.toSet())
        fun of(plane: Plane) = PastAlert.of(Alerts.EXAMPLE.copy(plane = plane), NOW)
        val example = Alerts.EXAMPLE.plane
        val airliner = of(example)
        val police = of(example.copy(callsign = "POL30", category = "A7"))
        val army = of(example.copy(callsign = null, military = true, category = "A7"))
        val jet = of(example.copy(callsign = null, military = true))
        val light = of(example.copy(callsign = null, category = "A1"))
        val all = listOf(airliner, police, army, jet, light)
        fun found(search: Search) = all.filter(search::finds)
        assertEquals(all, found(find()))
        assertEquals(listOf(airliner), found(find(AircraftType.AIRLINER)))
        assertEquals(listOf(light), found(find(AircraftType.LIGHT_PLANE)))
        assertEquals(listOf(police, army), found(find(AircraftType.HELICOPTER)))
        assertEquals(listOf(army, jet), found(find(AircraftType.MILITARY)))
        assertEquals(listOf(police), found(find(AircraftType.POLICE)))
        assertEquals(listOf(police, light), found(find(AircraftType.POLICE, AircraftType.LIGHT_PLANE)))
        assertEquals(listOf(police), found(Search("police", setOf(AircraftType.HELICOPTER))))
    }

    @Test
    fun `alerts are forgotten after a day, in the file too`() = runBlocking {
        val past = PastAlerts(file, NOW)
        past.add(alert(0, "old"))
        past.add(alert(-60, "new"))
        past.forgetOld(NOW + Duration.ofHours(24))
        assertEquals(listOf("new"), past.all.value.map { it.hex })
        assertFalse("old" in file.readText())
        assertTrue(PastAlerts(file, NOW + Duration.ofHours(25)).all.value.isEmpty())
    }

    @Test
    fun `a damaged file is an empty list, and works again`() = runBlocking {
        for (damaged in listOf("", "[{\"at\":1", "[{}]", "{}")) {
            file.writeText(damaged)
            val past = PastAlerts(file, NOW)
            assertTrue(past.all.value.isEmpty())
            past.add(alert(0))
            assertEquals(1, PastAlerts(file, NOW).all.value.size)
        }
    }

    private companion object {
        val NOW: Instant = Instant.parse("2026-12-29T23:42:00Z")
    }
}
