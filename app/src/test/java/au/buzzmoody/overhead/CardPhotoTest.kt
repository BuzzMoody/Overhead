package au.buzzmoody.overhead

import android.app.Application
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.createBitmap
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

/** The photo that drops down from the card over the map. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h915dp", shadows = [SavedMaps::class, DrawnPhotos::class])
class CardPhotoTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val here = Position(-37.81, 144.96)
    private val near = Sighting(Plane("000001", Position(-37.77, 144.96), type = "Airbus A320"), here)
    private val other = Sighting(Plane("000002", Position(-37.84, 144.99), type = "Cessna 172S"), here)
    private val unknown = Sighting(Plane(DrawnPhotos.WITHOUT, Position(-37.80, 144.90), type = "Robinson R44"), here)
    private val nearby = WatchService.currentNearby as MutableStateFlow
    private lateinit var screen: ActivityController<MainActivity>
    private val activity get() = screen.get()

    @Before
    fun `pick an aircraft`() {
        SettingsStore.of(app).update { Settings(on = true) }
        nearby.value = Nearby(here, listOf(near, other, unknown), LocalTime.NOON)
        screen = Robolectric.buildActivity(MainActivity::class.java, TappedAlert.intent(app, "000001")).setup()
        settle()
    }

    @After
    fun close() {
        screen.finish()
        nearby.value = null
    }

    private fun settle() {
        repeat(20) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            Thread.sleep(10)
        }
        // Nothing is laid out again here until it's drawn.
        activity.window.decorView.run { draw(Canvas(createBitmap(width, height))) }
    }

    private fun tap(what: String) {
        activity.described(what)!!.tap()
        settle()
    }

    private fun pick(sighting: Sighting) {
        screen.newIntent(TappedAlert.intent(app, sighting.plane.hex))
        settle()
    }

    /** With a finger, unlike [tap]. */
    private fun touch(x: Float, y: Float) {
        val start = SystemClock.uptimeMillis()
        for ((action, after) in listOf(MotionEvent.ACTION_DOWN to 0, MotionEvent.ACTION_UP to 50)) {
            val event = MotionEvent.obtain(start, start + after, action, x, y, 0)
            activity.window.decorView.dispatchTouchEvent(event)
            event.recycle()
        }
        settle()
    }

    private fun map() = activity.everything()
        .first { node -> node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith("Map of") } }

    private fun mapHeight() = map().size.height

    /** Where it is while no photo is open. */
    private fun touchOnMap(sighting: Sighting) {
        val map = map().boundsInWindow
        val scale = RadarFrame(map.width, map.height, 1f, Settings().furthestKm).pixelsPerKm
        val at = offset(here, sighting.plane.position)
        touch(map.center.x + at.east.toFloat() * scale, map.center.y - at.north.toFloat() * scale)
    }

    @Test
    fun `opens by itself after an alert is tapped`() {
        assertNotNull(activity.described("Photo of Airbus A320"))
        pick(other)
        assertNotNull(activity.described("Photo of Cessna 172S"))
        // The same alert again, after closing the photo.
        tap("Hide the photo")
        pick(other)
        assertNotNull(activity.described("Photo of Cessna 172S"))
    }

    @Test
    fun `opens for an aircraft that has gone`() {
        nearby.value = Nearby(here, listOf(near), LocalTime.NOON)
        pick(Alerts.EXAMPLE)
        assertNotNull(activity.described("Photo of Example alert"))
    }

    @Test
    fun `opens and closes, with its credit, and the map makes room`() {
        tap("Hide the photo")
        assertNull(activity.described("Photo of Airbus A320"))
        val usual = mapHeight()
        tap("Show the photo")
        assertNotNull(activity.described("Photo of Airbus A320"))
        val words = activity.everything().flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
        assertTrue("Photo: A Photographer" in words)
        assertTrue(mapHeight() > usual + 200)
        tap("Hide the photo")
        assertNull(activity.described("Photo of Airbus A320"))
        assertEquals(usual, mapHeight())
    }

    @Test
    fun `starts closed for an aircraft that's picked on the map`() {
        tap("Hide the photo")
        tap("Show the photo")
        tap("Hide the photo")
        touchOnMap(other)
        tap("Show the photo")
        assertNotNull(activity.described("Photo of Cessna 172S"))
        tap("Hide the photo")
        touchOnMap(near)
        assertNotNull(activity.described("Show the photo"))
        assertNull(activity.described("Photo of Airbus A320"))
    }

    @Test
    fun `isn't offered without a photo`() {
        pick(unknown)
        assertNotNull(activity.described("Close"))
        assertNull(activity.described("Show the photo"))
    }

    @Test
    fun `touching the card doesn't touch the map behind it`() {
        pick(unknown)
        val close = activity.described("Close")!!.boundsInWindow
        touch(close.left - 150, close.center.y)
        assertNotNull(activity.described("Close"))
        // Below the card, where there's no aircraft.
        touch(close.left, close.bottom + 30)
        assertNull(activity.described("Close"))
    }

    @Test
    fun `touching the card closes and opens the photo`() {
        val close = activity.described("Close")!!.boundsInWindow
        touch(close.left - 150, close.center.y)
        assertNull(activity.described("Photo of Airbus A320"))
        touch(close.left - 150, close.center.y)
        assertNotNull(activity.described("Photo of Airbus A320"))
    }

    @Test
    fun `stays open when the screen starts again`() {
        screen.recreate()
        settle()
        assertNotNull(activity.described("Photo of Airbus A320"))
    }

    private fun place(width: Int, height: Int, grows: Boolean = false, aspect: Float = 1.5f) =
        PhotoPlace.of(width.toFloat(), height.toFloat(), header = 52f, aspect, credit = 30f, grows)

    @Test
    fun `goes across the card if that leaves enough of the map`() {
        for ((width, height) in listOf(398 to 667, 618 to 716)) {
            val place = place(width, height)!!
            assertEquals(width - 20f, place.width, 0.1f)
            assertEquals(width / 2f, place.freeX, 0.1f)
            assertTrue(place.freeY > 62 + place.height + 30)
            assertEquals(0f, place.growth, 0f)
        }
    }

    @Test
    fun `goes on the left of a wide map`() {
        for ((width, height) in listOf(820 to 338, 533 to 328, 764 to 518)) {
            val place = place(width, height)!!
            assertTrue(place.width <= (width - 20) / 2f)
            assertEquals(1.5f, place.width / place.height, 0.01f)
            assertTrue(62 + place.height + 30 < height - 44)
            assertEquals((10 + place.width + width) / 2, place.freeX, 0.1f)
        }
        assertNull(place(820, 200))
    }

    @Test
    fun `makes a phone's map taller`() {
        val place = place(372, 279, grows = true)!!
        assertEquals(352 / 1.5f + 30, place.growth, 0.1f)
        // A tall photo doesn't take over the screen.
        assertEquals(352 * 0.75f, place(372, 279, grows = true, aspect = 0.5f)!!.height, 0.1f)
    }

    @Test
    fun `puts you in the middle of what's left`() {
        val plane = offset(here, near.plane.position)
        val scale = RadarFrame(800f, 600f, 2f, 20).pixelsPerKm
        val radar = RadarFrame(800f, 900f, 2f, 20, shortest = 600f, youX = 400f, youY = 700f)
        assertEquals("000001", radar.planeAt(400f, 700f - plane.north.toFloat() * scale, nearby.value!!)?.plane?.hex)
        assertEquals(scale, radar.pixelsPerKm)
        // The map that's fetched is for the middle of the picture, 250 pixels above you.
        val middle = here.plus(radar.middle)
        assertEquals(250 / scale.toDouble(), distanceKm(here, middle), 0.05)
        assertEquals(0.0, offset(here, middle).east, 0.05)
    }
}
