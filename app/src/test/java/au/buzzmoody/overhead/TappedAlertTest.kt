package au.buzzmoody.overhead

import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.time.Instant
import java.time.LocalTime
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
import org.robolectric.shadows.ShadowLooper

/** What the app shows after an alert is tapped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp", shadows = [SavedMaps::class])
class TappedAlertTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val here = Position(-37.81, 144.96)
    private val near = Sighting(Plane("000001", Position(-37.77, 144.96), "AAA101", type = "Airbus A320"), here)
    private val other = Sighting(Plane("000002", Position(-37.84, 144.99), "AAA102", type = "Cessna 172S"), here)
    private val past = PastAlerts.of(app).all as MutableStateFlow
    private val nearby = WatchService.currentNearby as MutableStateFlow
    private var screen: ActivityController<MainActivity>? = null

    @Before
    fun `put two aircraft in the sky`() {
        SettingsStore.of(app).update { Settings(on = true) }
        past.value = listOf(PastAlert.of(near, Instant.now()))
        nearby.value = Nearby(here, listOf(near, other), LocalTime.NOON)
    }

    @After
    fun close() {
        screen?.finish()
        past.value = emptyList()
        nearby.value = null
    }

    private fun open(intent: Intent) {
        screen = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
    }

    private fun tap(hex: String) = TappedAlert.intent(app, hex)

    /** Everything that's written on the screen. */
    private fun words(): List<String> {
        repeat(10) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
        return roots(screen!!.get().window.decorView).flatMap { all(it.semanticsOwner.unmergedRootSemanticsNode) }
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
    }

    private fun roots(view: View): List<RootForTest> = listOfNotNull(view as? RootForTest) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { roots(view.getChildAt(it)) } else emptyList()

    private fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)

    /** Only the card over the map starts with the callsign. */
    private fun picked() = words().mapNotNull { Regex("AAA\\d+(?= · )").find(it)?.value }

    @Test
    fun `picks the aircraft, as if you tapped it on the map`() {
        open(tap("000001"))
        assertEquals(listOf("AAA101"), picked())
    }

    @Test
    fun `clears that alert, as View doesn't by itself`() {
        for (sighting in listOf(near, other)) Alerts(app).show(sighting)
        open(tap("000001"))
        val left = app.getSystemService(NotificationManager::class.java).activeNotifications
        assertEquals(listOf("000002"), left.map { it.tag })
    }

    @Test
    fun `picks it when the app is already open, and changes to another`() {
        open(Intent())
        assertEquals(emptyList<String>(), picked())
        for ((hex, callsign) in listOf("000001" to "AAA101", "000002" to "AAA102", "000001" to "AAA101")) {
            screen!!.newIntent(tap(hex))
            assertEquals(listOf(callsign), picked())
        }
    }

    @Test
    fun `says when it has gone, but not before it has looked`() {
        nearby.value = null
        open(tap("000001"))
        assertFalse(words().any { it.startsWith("No longer on the map") })
        nearby.value = Nearby(here, listOf(other), LocalTime.NOON)
        assertTrue(words().any { it.startsWith("No longer on the map") })
        // It can come back, such as after a gap in its signal.
        nearby.value = Nearby(here, listOf(near, other), LocalTime.NOON)
        assertFalse(words().any { it.startsWith("No longer on the map") })
        assertEquals(listOf("AAA101"), picked())
    }

    @Test
    fun `says that an example is one`() {
        open(tap(Alerts.EXAMPLE.plane.hex))
        assertTrue("Example alert" in words())
    }

    @Test
    fun `opening it from the recent apps doesn't pick it again`() {
        open(tap("000001").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        assertEquals(emptyList<String>(), picked())
    }
}
