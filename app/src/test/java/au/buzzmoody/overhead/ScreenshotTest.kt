package au.buzzmoody.overhead

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLooper

/**
 * Draws the README's screenshots with the app's own code, and fails if the ones in the repository look different. After
 * changing how something looks, draw them again: ./gradlew testDebugUnitTest --tests '*ScreenshotTest' -PupdateScreenshots
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], shadows = [SavedMaps::class])
class ScreenshotTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    @Before
    fun `set up a made-up sky`() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        SettingsStore.of(app).update { Settings(on = true) }
        (WatchService.currentNearby as MutableStateFlow).value = Nearby(MELBOURNE, SKY)
        (WatchService.currentStatus as MutableStateFlow).value = "Checked at 10:42 am: ${SKY.size} aircraft within 30 km"
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun phone() = compare("phone", screen())

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-320dpi")
    fun `phone in dark mode`() = compare("phone-dark", screen())

    @Test
    @Config(qualifiers = "w852dp-h883dp-notnight-320dpi")
    fun `open fold`() = compare("open-fold", screen())

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun alert() = compare("alert", drawAlert())

    private fun screen(): Bitmap {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        // The map is fetched in the background, once the screen has settled.
        repeat(40) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            Thread.sleep(25)
        }
        return activity.window.decorView.picture()
    }

    private fun drawAlert(): Bitmap {
        val map = Maps(app).behind(Alerts.EXAMPLE, MapKind.STREETS)
        Alerts(app).show(Alerts.EXAMPLE, Extras(map = map), MORNING)
        val notification = app.getSystemService(NotificationManager::class.java).activeNotifications.single().notification
        val view = Notification.Builder.recoverBuilder(app, notification).createBigContentView().apply(app, FrameLayout(app))
        val width = app.resources.displayMetrics.widthPixels
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val card = view.picture()

        // On yellow, as a white card wouldn't show on a white page. The same shape as the open Fold, to sit beside it.
        val tile = createBitmap(width * 6 / 5, width * 6 / 5 * 883 / 852)
        val canvas = Canvas(tile)
        val yellow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = app.getColor(R.color.yellow) }
        val round = tile.width * 28f / 852
        canvas.drawRoundRect(0f, 0f, tile.width.toFloat(), tile.height.toFloat(), round, round, yellow)
        canvas.drawBitmap(card, (tile.width - card.width) / 2f, (tile.height - card.height) / 2f, null)
        return tile
    }

    /** With rounded corners, like the phone's screen and its notifications. */
    private fun View.picture(): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val round = 28 * resources.displayMetrics.density
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), round, round, card)
        val inside = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
        val layer = canvas.saveLayer(null, inside)
        draw(canvas)
        canvas.restoreToCount(layer)
        return bitmap
    }

    private fun compare(name: String, new: Bitmap) {
        val file = File(System.getProperty("screenshots"), "$name.png")
        if (System.getProperty("updateScreenshots").toBoolean()) {
            file.outputStream().use { new.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return
        }
        val old = if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        if (old == null || different(old, new)) {
            fail("${file.name} is out of date. Run ./gradlew testDebugUnitTest --tests '*ScreenshotTest' -PupdateScreenshots")
        }
    }

    /** Allows for computers smoothing edges slightly differently. */
    private fun different(old: Bitmap, new: Bitmap): Boolean {
        if (old.width != new.width || old.height != new.height) return true
        var changed = 0
        for (y in 0 until old.height) for (x in 0 until old.width) {
            val a = old[x, y]
            val b = new[x, y]
            if ((0..16 step 8).any { abs((a shr it and 0xFF) - (b shr it and 0xFF)) > 8 }) changed++
        }
        return changed > MOST_CHANGED
    }

    private companion object {
        const val MOST_CHANGED = 20
        val MORNING: Instant = Instant.parse("2026-12-29T23:42:00Z")
        val MELBOURNE = Position(-37.81, 144.96)

        private fun plane(hex: String, lat: Double, lon: Double, track: Double, category: String, callsign: String? = null) =
            Plane(hex, Position(lat, lon), callsign = callsign, altitudeFt = 5_000, track = track, category = category)

        /** Not real flights. */
        val SKY = listOf(
            plane("000001", -37.700, 144.900, 165.0, "A3", "AAA101"),
            plane("000002", -37.640, 144.790, 340.0, "A3", "AAA102"),
            plane("000003", -37.905, 145.120, 75.0, "A1"),
            plane("000004", -37.755, 145.035, 215.0, "A7"),
            plane("000005", -37.930, 144.780, 40.0, "A3", "AAA103"),
            plane("000006", -37.735, 145.190, 290.0, "A1"),
        )
    }
}

/** Stands in for the maps, which can't be drawn or fetched here, with ones drawn earlier. */
@Implements(Maps::class)
class SavedMaps {
    @Implementation
    fun around(at: Position, width: Int, height: Int, pixelsPerKm: Double, kind: MapKind): Background {
        val name = "/maps/melbourne-${width}x$height.png"
        val picture = checkNotNull(BitmapFactory.decodeStream(javaClass.getResourceAsStream(name))) { "No $name" }
        return Background(picture, kind)
    }
}
