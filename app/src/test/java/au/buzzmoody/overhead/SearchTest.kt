package au.buzzmoody.overhead

import android.app.Application
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.core.graphics.createBitmap
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/** Looking for past alerts on the screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp", shadows = [SavedMaps::class])
class SearchTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val past = listOf(
        alert(1, "Airbus A320", Shape.AIRLINER),
        alert(2, "Robinson R44", Shape.HELICOPTER),
        alert(3, "Airbus H135", Shape.HELICOPTER),
        alert(4, "Cessna 172S", Shape.LIGHT_PLANE),
    )
    private val names = past.map { it.name }
    private lateinit var screen: ActivityController<MainActivity>

    private fun alert(minutesAgo: Long, name: String, shape: Shape) =
        PastAlert.of(Alerts.EXAMPLE, Instant.now() - Duration.ofMinutes(minutesAgo))
            .copy(hex = name, name = name, shape = shape, kind = Kind.OTHER, registration = null, destination = null)

    @Before
    fun `open the list`() {
        SettingsStore.of(app).update { Settings() }
        haveAlerted(*past.toTypedArray())
        screen = Robolectric.buildActivity(MainActivity::class.java).setup()
        tap("Show all")
    }

    @After
    fun close() {
        screen.finish()
    }

    private fun roots(view: View): List<RootForTest> = listOfNotNull(view as? RootForTest) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { roots(view.getChildAt(it)) } else emptyList()

    /** What's in the list if it's open, or else on the screen behind it. */
    private fun nodes(): List<SemanticsNode> {
        repeat(10) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            // For the database, which answers in the background.
            Thread.sleep(10)
        }
        val top = ShadowDialog.getShownDialogs().lastOrNull { it.isShowing }?.window ?: screen.get().window
        // Lays it out again, which only happens here when it's drawn.
        top.decorView.run { draw(Canvas(createBitmap(width, height))) }
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        return roots(top.decorView).flatMap { it.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true) }
            // From the top down, as a list doesn't keep its rows in order.
            .sortedBy { it.positionInRoot.y }
    }

    private fun SemanticsNode.words() = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    private fun words() = nodes().flatMap { it.words() }

    private fun listed() = words().filter { it in names }

    private fun tap(words: String) {
        nodes().first { words in it.words() }.config[SemanticsActions.OnClick].action!!()
    }

    private fun type(words: String) {
        nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.SetText) }.action!!(AnnotatedString(words))
    }

    @Test
    fun `by type on one day`() {
        assertEquals(names, listed())
        assertTrue("4 alerts" in words())
        tap("Helicopters")
        assertEquals(listOf("Robinson R44", "Airbus H135"), listed())
        assertTrue("2 of 4 alerts" in words())
        tap("Military")
        tap("Helicopters")
        assertEquals(emptyList<String>(), listed())
        assertTrue("None of these on this day" in words())
        tap("Military")
        assertEquals(names, listed())
    }

    @Test
    fun `by words on every day, and by type too`() {
        haveAlerted(old(5), alert(3 * 24 * 60, "Airbus A380", Shape.AIRLINER))
        tap("Search")
        assertTrue(words().any { it.startsWith("Looks through all 6 alerts, back to ") })
        type("airbus")
        assertEquals(listOf("Airbus A320", "Airbus H135", "Airbus A380"), words().filter { it.startsWith("Airbus") })
        assertTrue("Today" in words())
        tap("Helicopters")
        assertEquals(listOf("Airbus H135"), words().filter { it.startsWith("Airbus") })
        type("concorde")
        assertTrue("No alerts match" in words())
        tap("Clear")
        // The type is still picked.
        assertEquals(listOf("Robinson R44", "Airbus H135"), listed())
        tap("Close search")
        assertEquals(listOf("Robinson R44", "Airbus H135"), listed())
        assertTrue("2 of 4 alerts" in words())
    }

    @Test
    fun `it's still looking after the screen is turned, but starts again when it's next opened`() {
        tap("Helicopters")
        tap("Search")
        type("airbus")
        screen.recreate()
        assertEquals(listOf("Airbus H135"), listed())
        tap("Clear")
        tap("Close search")
        tap("Close")
        // The latest few on the main screen are never filtered.
        assertEquals(names.take(3), listed())
        tap("Show all")
        assertEquals(names, listed())
    }

    private fun old(daysAgo: Long) = alert(daysAgo * 24 * 60, "$daysAgo days old", Shape.AIRLINER)

    private fun listedDays() = words().filter { it.endsWith(" days old") }

    private val today get() = LocalDate.now()

    @Test
    fun `from day to day, with the arrows and the bars`() {
        haveAlerted(old(1), old(5), old(400))
        assertEquals(names, listed())
        tap("Earlier day")
        assertEquals(listOf("1 days old"), listed() + listedDays())
        assertTrue("1 alert" in words())
        // There were none on the days between.
        tap("Earlier day")
        assertEquals(listOf("5 days old"), listedDays())
        screen.recreate()
        assertEquals(listOf("5 days old"), listedDays())
        tap("${today.minusDays(3).named(today)}, 0 alerts")
        assertTrue("No alerts on this day" in words())
        tap("Go back to ${today.minusDays(5).named(today)}")
        assertEquals(listOf("5 days old"), listedDays())
        tap("Earlier day")
        assertEquals(listOf("400 days old"), listedDays())
        tap("Later day")
        tap("Later day")
        tap("Later day")
        assertEquals(names, listed())
    }

    @Test
    fun `a day from the calendar`() {
        haveAlerted(old(400))
        tap("Earlier day")
        assertEquals(listOf("400 days old"), listedDays())
        tap("Choose a day")
        // It opens on the day that's shown, where only that one can be chosen.
        tap("Show")
        assertEquals(listOf("400 days old"), listedDays())
    }

    @Test
    fun `a busy day has hours that open and close`() {
        // Well away from midnight.
        val yesterday = today.minusDays(1).atTime(15, 59).atZone(ZoneId.systemDefault()).toInstant()
        haveAlerted(*(0L..15).map { old(1).copy(hex = "$it", name = "No. $it", at = yesterday - Duration.ofMinutes(it * 10)) }.toTypedArray())
        fun listed() = words().filter { it.startsWith("No. ") }
        tap("Earlier day")
        assertEquals((0..5).map { "No. $it" }, listed())
        tap("2 pm")
        assertEquals((0..11).map { "No. $it" }, listed())
        tap("3 pm")
        assertEquals((6..11).map { "No. $it" }, listed())
        // It hasn't closed because of a new one.
        haveAlerted(old(1).copy(hex = "new", name = "No. new", at = yesterday + Duration.ofMinutes(10)))
        assertEquals(listOf("No. new") + (6..11).map { "No. $it" }, listed())
    }

    @Test
    fun `it finds 50 at a time`() {
        haveAlerted(*(1L..60).map(::old).toTypedArray())
        tap("Search")
        type("days old")
        assertTrue(words().any { it == "Today" || it == "Yesterday" })
        assertFalse("60 days old" in toTheEnd())
        tap("Show 50 more")
        assertTrue("60 days old" in toTheEnd())
        assertFalse("Show 50 more" in words())
    }

    private fun toTheEnd(): List<String> {
        repeat(20) {
            nodes().last { it.config.getOrNull(SemanticsActions.ScrollBy) != null && it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
                .config[SemanticsActions.ScrollBy].action!!(0f, 3_000f)
        }
        return words()
    }
}
