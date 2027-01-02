package au.buzzmoody.overhead

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.TestWindowLayoutInfo
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * Draws the README's screenshots with the app's own code, and fails if the ones in the repository look different. After
 * changing how something looks, draw them again: ./gradlew testDebugUnitTest --tests '*ScreenshotTest' -PupdateScreenshots
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], shadows = [SavedMaps::class, DrawnPhotos::class, SavedLists::class, FoundPlanes::class, Folds::class, StoppedClock::class])
class ScreenshotTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    private val usualZone = TimeZone.getDefault()

    @Before
    fun `set up a made-up sky`() {
        // So that what was yesterday doesn't depend on where the computer is.
        TimeZone.setDefault(TimeZone.getTimeZone("Australia/Melbourne"))
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        SavedMaps.missing = null
        (WatchService.currentStatus as MutableStateFlow).value = null
        SettingsStore.of(app).update { Settings(on = true) }
        (WatchService.currentNearby as MutableStateFlow).value = 
            Nearby(MELBOURNE, SKY.map { Sighting(it, MELBOURNE, trailOf(it)) }, LocalTime.of(10, 42))
        haveAlerted(*PAST.toTypedArray())
    }

    @After
    fun `put the time zone back`() = TimeZone.setDefault(usualZone)

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun phone() = compare("phone", screen())

    @Test
    @Config(qualifiers = "w412dp-h915dp-night-320dpi")
    fun `phone in dark mode`() = compare("phone-dark", screen())

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun `phone in Do Not Disturb`() {
        val manager = app.getSystemService(NotificationManager::class.java)
        shadowOf(manager).setNotificationPolicyAccessGranted(true)
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        compare("phone-quiet", screen())
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun `phone with a photo`() = compare("phone-photo", screen(photoOf = "000001"))

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun `phone with past alerts`() = compare("phone-earlier", screen(tap = listOf("Show all")))

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun `phone with an aircraft's details`() = compare("phone-details", screen(detailsOf = "000005"))

    @Test
    @Config(qualifiers = "w852dp-h883dp-notnight-320dpi")
    fun `open fold`() = compare("open-fold", screen())

    @Test
    @Config(qualifiers = "w852dp-h883dp-notnight-320dpi")
    fun `half-open fold`() = compare("half-open-fold", screen(FoldingFeature.State.HALF_OPENED))

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-notnight-320dpi")
    fun tablet() = compare("tablet", screen())

    @Test
    @Config(qualifiers = "w412dp-h915dp-notnight-320dpi")
    fun alert() = compare("alert", drawAlert())

    /**
     * As it is after tapping an alert for an aircraft, if [photoOf] says which, then after tapping each of the words in [tap].
     * With [detailsOf], it's after tapping that aircraft's alert and opening its details.
     */
    private fun screen(
        fold: FoldingFeature.State? = null,
        photoOf: String? = null,
        tap: List<String> = emptyList(),
        detailsOf: String? = null,
    ): Bitmap {
        Folds.state = fold
        val intent = (photoOf ?: detailsOf)?.let { TappedAlert.intent(app, it) }
        val opened = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        val activity = opened.get()
        settle()
        // Lays it out again, which doesn't happen by itself here after it has changed for a fold.
        activity.window.decorView.picture()
        settle()
        for (words in tap) {
            top(activity).tap(words)
            settle()
            // A list has no rows until it has been laid out.
            top(activity).picture()
            settle()
        }
        if (detailsOf != null) {
            activity.described(SEE_DETAILS)!!.tap()
            settle()
        }
        // The same again, for what opened over it.
        if (openPopups().isNotEmpty()) top(activity).picture()
        settle()
        val picture = top(activity).picture()
        // Otherwise it's still there for the next test, which then can't finish drawing.
        opened.finish()
        SavedMaps.missing?.let { fail("There's no $it") }
        return picture
    }

    /** What opened over the screen, if anything did. */
    private fun top(activity: Activity): View = (ShadowDialog.getLatestDialog()?.window ?: activity.window).decorView

    private fun View.tap(words: String): Boolean = when (this) {
        is RootForTest -> semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
            .find { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == words } }
            ?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true
        is ViewGroup -> (0 until childCount).any { getChildAt(it).tap(words) }
        else -> false
    }

    /** The map is fetched in the background, once the screen has stopped changing. */
    private fun settle() = repeat(20) {
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        Thread.sleep(25)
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

    companion object {
        private const val MOST_CHANGED = 20
        val MORNING: Instant = Instant.parse("2026-12-29T23:42:00Z")
        val MELBOURNE = Position(-37.81, 144.96)

        /** Not real flights. Almost any three letters after VH belong to someone, so these have numbers. */
        private val SKY = listOf(
            Plane(
                "000001", Position(-37.700, 144.900), "AAA101", registration = "VH-101", type = "Boeing 737-800",
                altitudeFt = 5_000, track = 165.0, category = "A3",
            ),
            Plane(
                "000002", Position(-37.697, 144.847), "AAA102", registration = "A97-102", type = "C-130J Hercules",
                altitudeFt = 12_400, track = 340.0, military = true,
            ),
            Plane(
                "000003", Position(-37.873, 145.067), registration = "VH-103",
                type = "Cessna 172S", altitudeFt = 2_800, track = 75.0, category = "A1",
            ),
            Plane(
                "000004", Position(-37.773, 145.010), "POL30", registration = "VH-104",
                type = "Police helicopter", altitudeFt = 1_600, track = 215.0, category = "A7",
            ),
            Plane(
                "000005", Position(-37.890, 144.840), "AAA103", registration = "VH-105", type = "Airbus A320",
                owner = "Example Airlines", altitudeFt = 18_900, climbFtPerMin = -1_450, speedKnots = 402.0, track = 40.0,
                category = "A3", typeCode = "A320", built = 2014, squawk = "3105", setAltitudeFt = 11_000, mach = 0.68,
                windFrom = 292.0, windKnots = 38.0, outsideC = -22,
            ),
            Plane(
                "000006", Position(-37.760, 145.113), registration = "VH-106",
                type = "Diamond DA40", altitudeFt = 4_200, track = 290.0, category = "A1",
            ),
        )

        /** Not real flights either. */
        private val PAST = listOf(
            past(9, Shape.AIRLINER, "Boeing 737-800", "VH-201", "Perth", 14_300, "W", 12),
            past(24, Shape.LIGHT_PLANE, "Cessna 172S", "VH-103", null, 2_800, "SE", 8),
            past(41, Shape.AIRLINER, "Airbus A330-300", "9V-202", "Singapore", 21_000, "NW", 17),
            past(72, Shape.AIRLINER, "Dash 8 Q400", "VH-203", "Mildura", 8_400, "NW", 9),
            past(98, Shape.AIRLINER, "Boeing 787-9", "VH-210", "Sydney", 22_800, "N", 14),
            past(125, Shape.AIRLINER, "Airbus A320", "VH-204", "Adelaide", 24_600, "W", 18),
            past(138, Shape.HELICOPTER, "Robinson R44", "VH-205", null, 1_500, "S", 4),
            past(151, Shape.AIRLINER, "ATR 72-600", "VH-211", "Mildura", 9_700, "NW", 8),
            past(169, Shape.AIRLINER, "Airbus A321neo", "VH-212", "Brisbane", 19_300, "NE", 16),
            past(185, Shape.AIRLINER, "Boeing 737-800", "VH-206", "Sydney", 16_200, "NE", 19),
            past(222, Shape.LIGHT_PLANE, "Diamond DA40", "VH-106", null, 4_200, "E", 7),
            past(251, Shape.HELICOPTER, "Police helicopter", "VH-104", null, 1_400, "NE", 6),
            past(268, Shape.AIRLINER, "Boeing 737-800", "VH-213", "Hobart", 12_600, "S", 11),
            past(277, Shape.AIRLINER, "Dash 8 Q400", "VH-203", "Mildura", 7_900, "NW", 10),
            past(664, Shape.HELICOPTER, "Police helicopter", "VH-104", null, 1_200, "N", 5),
            past(781, Shape.MILITARY, "C-130J Hercules", "A97-207", null, 6_000, "S", 9),
            past(846, Shape.AIRLINER, "Boeing 737-800", "VH-208", "Launceston", 7_200, "SE", 10),
            past(905, Shape.AIRLINER, "Airbus A380", "A6-209", "Dubai", 19_800, "W", 16),
            past(2650, Shape.AIRLINER, "Airbus A320", "VH-105", "Canberra", 18_200, "SW", 15),
            past(2975, Shape.AIRLINER, "Boeing 737-800", "VH-201", "Perth", 13_900, "W", 11),
            past(4360, Shape.HELICOPTER, "Police helicopter", "VH-104", null, 1_300, "E", 3),
            past(5775, Shape.AIRLINER, "Airbus A320", "VH-105", "Canberra", 19_400, "SW", 16),
            past(7330, Shape.AIRLINER, "Dash 8 Q400", "VH-203", "Mildura", 8_900, "NW", 8),
            past(13160, Shape.AIRLINER, "Airbus A320", "VH-105", "Adelaide", 22_100, "W", 17),
            past(23105, Shape.AIRLINER, "Boeing 737-800", "VH-201", "Perth", 14_800, "W", 13),
            past(33430, Shape.AIRLINER, "Airbus A320", "VH-105", "Canberra", 18_700, "SW", 14),
            past(44660, Shape.HELICOPTER, "Police helicopter", "VH-104", null, 1_500, "SE", 7),
        ) + listOf(7, 11, 16, 9, 12, 18, 13, 6, 14, 10).flatMapIndexed { daysAgo, more ->
            // Only for the bars.
            List(more) { past(1_100L + daysAgo * 1_440 + it * 23, Shape.AIRLINER, "Airbus A320", "VH-${300 + 20 * daysAgo + it}", "Perth", 20_000, "W", 9) }
        }

        private fun past(
            minutes: Long, shape: Shape, name: String, registration: String, to: String?, height: Int, direction: String, km: Int,
        ) = PastAlert(
            MORNING - Duration.ofMinutes(minutes), "past$minutes", shape, kindOf(name, to), name, registration, to, height, direction,
            km, MELBOURNE,
        )

        private fun kindOf(name: String, to: String?) = when {
            name.startsWith("Police") -> Kind.POLICE
            name.startsWith("C-130J") -> Kind.MILITARY
            to != null -> Kind.COMMERCIAL
            else -> Kind.OTHER
        }

        /** Straight behind it, and about 6 km long. */
        private fun trailOf(plane: Plane): List<Position> {
            val back = Math.toRadians(plane.track!! + 180)
            return listOf(Position(plane.position.lat + 0.053 * cos(back), plane.position.lon + 0.067 * sin(back)))
        }
    }
}

/** Stands in for the maps, which can't be drawn or fetched here, with ones drawn earlier. */
@Implements(Maps::class)
class SavedMaps {
    @Implementation
    fun around(at: Position, width: Int, height: Int, pixelsPerKm: Double, kind: MapKind): Background {
        val where = if (at == ScreenshotTest.MELBOURNE) "melbourne" else "melbourne-beside"
        val name = "/maps/$where-${width}x$height.png"
        val picture = javaClass.getResourceAsStream(name)?.let(BitmapFactory::decodeStream)
        if (picture == null) missing = "$name, with $pixelsPerKm pixels per km and $at in the middle"
        return Background(picture ?: createBitmap(width, height), kind)
    }

    companion object {
        @Volatile var missing: String? = null
    }
}

/** Stands in for the aircraft photos, which belong to their photographers, with a drawing. */
@Implements(Photos::class)
class DrawnPhotos {
    @Implementation
    fun ownerOf(hex: String): String? = null

    @Implementation
    fun registrationOf(hex: String): String? = null

    @Implementation
    fun largeOf(hex: String): LargePhoto? {
        if (hex == WITHOUT) return null
        val picture = createBitmap(1200, 800)
        val canvas = Canvas(picture)
        val sky = LinearGradient(0f, 0f, 0f, 800f, 0xFF3D7EBB.toInt(), 0xFFCFE4F2.toInt(), Shader.TileMode.CLAMP)
        canvas.drawPaint(Paint().apply { shader = sky })
        canvas.rotate(62f, 600f, 400f)
        val plane = RuntimeEnvironment.getApplication().getDrawable(R.drawable.ic_airliner)!!.mutate()
        plane.setBounds(290, 90, 910, 710)
        plane.setTint(Color.WHITE)
        plane.draw(canvas)
        return LargePhoto(picture, Photo("small", "large", "A Photographer", "https://example.com/photo"))
    }

    companion object {
        /** An aircraft that has no photo. */
        const val WITHOUT = "00000f"
    }
}

/** Stands in for the lists of routes, airlines and types, with a few made-up ones. */
@Implements(SavedFiles::class)
class SavedLists {
    @Implementation
    fun read(address: String, name: String): ByteArray? = when (address.substringAfter("/main/")) {
        "routes/schema-01/A/AAA-all.csv" -> "Callsign,AirportCodes\nAAA103,YPPH-YSCB"
        "airports/schema-01/Y/YP.csv" -> "Code,Name,IATA,Location,Latitude,Longitude\nYPPH,Perth Airport,PER,Perth,-31.9403,115.967"
        "airports/schema-01/Y/YS.csv" -> "Code,Name,IATA,Location,Latitude,Longitude\nYSCB,Canberra Airport,CBR,Canberra,-35.3069,149.195"
        "airlines/schema-01/airlines.csv" -> "Name,ICAO\nExample Airlines,AAA"
        "model-type/schema-01/A.csv" -> "ICAO,Engines,EngineTypeCode,SpeciesCode\nA320,2,J,L"
        "code-blocks/schema-01/code-blocks.csv" -> "Bitmask,SignificantBitmask,CountryISO2\n000000,F00000,AU"
        else -> null
    }?.encodeToByteArray()
}

/** Stands in for asking adsb.fi where an aircraft is now. */
@Implements(AdsbFi::class)
class FoundPlanes {
    @Implementation
    fun plane(hex: String): Plane? = there.find { it.hex == hex }

    companion object {
        @Volatile var there = emptyList<Plane>()
    }
}

/** So that how long ago the alerts were is always the same. */
@Implements(Ticker::class)
class StoppedClock {
    @Implementation
    fun times(): Flow<Instant> = flowOf(ScreenshotTest.MORNING)
}

/** Says that the screen is folded across the middle, if a test asks for that. */
@Implements(className = "androidx.window.layout.WindowInfoTrackerImpl", isInAndroidSdk = false)
class Folds {
    @Implementation
    fun windowLayoutInfo(activity: Activity): Flow<WindowLayoutInfo> {
        val fold = state?.let { FoldingFeature(activity, state = it, orientation = FoldingFeature.Orientation.HORIZONTAL) }
        return flowOf(TestWindowLayoutInfo(listOfNotNull(fold)))
    }

    companion object {
        var state: FoldingFeature.State? = null
    }
}
