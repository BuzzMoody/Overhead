package au.buzzmoody.overhead

import android.app.Application
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** What opens when an aircraft is tapped in a list, or on the map's card. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    qualifiers = "w412dp-h915dp",
    shadows = [SavedMaps::class, DrawnPhotos::class, SavedLists::class, FoundPlanes::class],
)
class DetailsPopupTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val here = Position(-37.81, 144.96)
    private val airliner = Plane(
        "000001", Position(-37.77, 144.96), "AAA103", "VH-101", "Airbus A320",
        owner = "An Owner", altitudeFt = 18_900, speedKnots = 400.0, track = 40.0, category = "A3", typeCode = "A320",
    )
    private val light = Plane(DrawnPhotos.WITHOUT, Position(-37.84, 144.99), registration = "VH-102", type = "Cessna 172S")
    private val nearby = WatchService.currentNearby as MutableStateFlow
    private lateinit var screen: ActivityController<MainActivity>

    @Before
    fun `open the app`() {
        SettingsStore.of(app).update { Settings(on = true) }
        FoundPlanes.there = emptyList()
        sky(airliner, light)
    }

    @After
    fun close() {
        screen.finish()
        nearby.value = null
    }

    private fun sky(vararg planes: Plane) {
        nearby.value = Nearby(here, planes.map { Sighting(it, here) }, LocalTime.NOON)
    }

    private fun open(intent: Intent = Intent()) {
        screen = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        settle()
    }

    private fun settle() = repeat(15) {
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        Thread.sleep(10)
    }

    private fun words(): List<String> =
        screen.get().everything().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }

    /** The last one with these words, which is the one on top. */
    private fun tap(words: String) {
        screen.get().everything().last { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == words } }.tap()
        settle()
    }

    private fun tapDescribed(words: String) {
        screen.get().described(words)!!.tap()
        settle()
    }

    private fun openList() = tap("2 aircraft within 20 km · ${clock(LocalTime.NOON)}")

    @Test
    fun `a tap in the list shows everything about an aircraft nearby`() {
        open()
        openList()
        tap("Airbus A320")
        val words = words()
        val expected = listOf(
            "PER", "Canberra", "Right now", "18,900 ft", "741 km/h", "Example Airlines", "VH-101", "An Owner", "2 jet engines",
            "Australia", "Open on ADS-B Exchange",
        )
        assertEquals(emptyList<String>(), expected - words.toSet())
        assertNotNull(screen.get().described("Photo of Airbus A320"))
    }

    @Test
    fun `it opens ADS-B Exchange only when asked`() {
        open()
        openList()
        tap("Airbus A320")
        assertNull(shadowOf(app).nextStartedActivity?.data)
        tap("Open on ADS-B Exchange")
        assertEquals(airliner.link, shadowOf(app).nextStartedActivity.dataString)
    }

    @Test
    fun `it goes to the map, with the aircraft picked`() {
        open()
        openList()
        tap("Cessna 172S")
        assertTrue("It has no published route" in words())
        assertNull(screen.get().described("Photo of Cessna 172S"))
        tap("Show on the map")
        assertEquals(0, openPopups().size)
        assertNotNull(screen.get().described(SEE_DETAILS))
    }

    @Test
    fun `it stays open if the aircraft leaves`() {
        open()
        openList()
        tap("Airbus A320")
        sky(light)
        settle()
        val words = words()
        assertTrue("When it was last seen" in words)
        assertTrue("18,900 ft" in words)
        assertFalse("Show on the map" in words)
    }

    @Test
    fun `an earlier alert says what it said, and where the aircraft is now`() {
        haveAlerted(PastAlert.of(Sighting(airliner.copy(hex = "00000a"), here), Instant.now()))
        FoundPlanes.there = listOf(airliner.copy(hex = "00000a", position = Position(-35.5, 149.0), altitudeFt = 6_200, built = 2014))
        sky()
        open()
        tap("Airbus A320")
        val words = words()
        assertEquals(emptyList<String>(), listOf("18,900 ft", "6,200 ft", "2014", "CBR", "An Owner") - words.toSet())
        assertTrue(words.any { it.startsWith("When it alerted · ") })
        assertFalse("Show on the map" in words)
    }

    @Test
    fun `an earlier alert says if the aircraft can't be found`() {
        haveAlerted(PastAlert.of(Sighting(airliner.copy(hex = "00000a"), here), Instant.now()))
        sky()
        open()
        tap("Airbus A320")
        assertTrue("Not in the air, or too far from a receiver" in words())
    }

    private fun visit(daysAgo: Long, altitudeFt: Int) =
        PastAlert.of(Sighting(airliner.copy(altitudeFt = altitudeFt), here), Instant.now() - Duration.ofDays(daysAgo))

    @Test
    fun `it lists the other times an aircraft was over you`() {
        // The first is the one for the aircraft that's in range now.
        haveAlerted(visit(0, 18_900), visit(1, 20_100), visit(2, 20_200), visit(30, 20_300), visit(40, 20_400), visit(50, 20_500))
        open()
        openList()
        assertTrue("6×" in words())
        tap("Airbus A320")
        // Without the latest alerts, on the screen behind it.
        fun details() = words().dropWhile { it != "Where it's going" }
        fun listed() = details().mapNotNull { Regex("[\\d,]+(?= ft · N)").find(it)?.value }
        assertTrue("Other times over you · 5" in words())
        assertEquals(listOf("20,100", "20,200", "20,300"), listed())
        tap("Show 2 more")
        assertEquals(listOf("20,100", "20,200", "20,300", "20,400", "20,500"), listed())
        tap("Yesterday")
        assertTrue(details().any { it.startsWith("When it alerted · Yesterday, ") })
        assertTrue("20,100 ft" in details())
        assertEquals(listOf("18,900", "20,200", "20,300", "20,400", "20,500"), listed())
        // It was loaded again by now.
        screen.recreate()
        settle()
        assertTrue("20,100 ft" in details())
    }

    @Test
    fun `it says if an aircraft has only been over once`() {
        haveAlerted(visit(0, 18_900))
        open()
        openList()
        assertFalse("1×" in words())
        tap("Airbus A320")
        assertTrue("None yet" in words())
    }

    @Test
    fun `the card on the map opens it too, and an alert closes it`() {
        open(TappedAlert.intent(app, "000001"))
        tapDescribed(SEE_DETAILS)
        assertTrue("An Owner" in words())
        screen.newIntent(TappedAlert.intent(app, light.hex))
        settle()
        assertEquals(0, openPopups().size)
    }

    @Test
    fun `it's still open after the phone turns`() {
        open()
        openList()
        tap("Airbus A320")
        screen.recreate()
        settle()
        assertTrue("An Owner" in words())
    }
}
