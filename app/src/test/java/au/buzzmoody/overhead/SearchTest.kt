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
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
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
    private val past = PastAlerts.of(app).all as MutableStateFlow
    private lateinit var screen: ActivityController<MainActivity>

    private fun alert(minutesAgo: Long, name: String, shape: Shape) =
        PastAlert.of(Alerts.EXAMPLE, Instant.now() - Duration.ofMinutes(minutesAgo))
            .copy(hex = name, name = name, shape = shape, kind = Kind.OTHER, registration = null, destination = null)

    @Before
    fun `open the list`() {
        SettingsStore.of(app).update { Settings() }
        past.value = listOf(
            alert(1, "Airbus A320", Shape.AIRLINER),
            alert(2, "Robinson R44", Shape.HELICOPTER),
            alert(3, "Airbus H135", Shape.HELICOPTER),
            alert(4, "Cessna 172S", Shape.LIGHT_PLANE),
        )
        screen = Robolectric.buildActivity(MainActivity::class.java).setup()
        tap("Show all")
    }

    @After
    fun close() {
        screen.finish()
        past.value = emptyList()
    }

    private fun roots(view: View): List<RootForTest> = listOfNotNull(view as? RootForTest) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { roots(view.getChildAt(it)) } else emptyList()

    /** What's in the list if it's open, or else on the screen behind it. */
    private fun nodes(): List<SemanticsNode> {
        repeat(10) { ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS) }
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

    private fun listed() = words().filter { word -> past.value.any { it.name == word } }

    private fun tap(words: String) {
        nodes().first { words in it.words() }.config[SemanticsActions.OnClick].action!!()
    }

    private fun type(words: String) {
        nodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.SetText) }.action!!(AnnotatedString(words))
    }

    @Test
    fun `by type, by words, and both`() {
        assertEquals(past.value.map { it.name }, listed())
        assertTrue("4 alerts" in words())
        tap("Helicopters")
        assertEquals(listOf("Robinson R44", "Airbus H135"), listed())
        assertTrue("2 of 4 alerts" in words())
        type("airbus")
        assertEquals(listOf("Airbus H135"), listed())
        tap("Helicopters")
        assertEquals(listOf("Airbus A320", "Airbus H135"), listed())
        type("concorde")
        assertTrue("No alerts match" in words())
        tap("Clear")
        assertEquals(past.value.map { it.name }, listed())
        assertFalse("Clear" in words())
    }

    @Test
    fun `it's still looking after the screen is turned, but starts again when it's next opened`() {
        tap("Helicopters")
        type("airbus")
        screen.recreate()
        assertEquals(listOf("Airbus H135"), listed())
        tap("Close")
        // The latest few on the main screen are never filtered.
        assertEquals(past.value.take(3).map { it.name }, listed())
        tap("Show all")
        assertEquals(past.value.map { it.name }, listed())
    }
}
