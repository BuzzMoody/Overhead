package au.buzzmoody.overhead

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.math.cos
import kotlin.math.log2
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.snapshotter.MapSnapshotter

/** A map to draw planes on. */
class Background(val picture: Bitmap, val kind: MapKind)

/** The zoom at which a kilometre is this many pixels. Zoom 0 fits the whole world in one tile, and each one after doubles it. */
fun zoomFor(at: Position, pixelsPerKm: Double): Double =
    log2(pixelsPerKm * EQUATOR_KM * cos(Math.toRadians(at.lat)) / (TILE * SHARPNESS))

private const val EQUATOR_KM = 40_075.017
private const val TILE = 512

/** Pixels in the picture for each one in the map's design, so that lines and names are sharp and big enough to read. */
private const val SHARPNESS = 2.5f

/**
 * Draws the map on the phone from OpenStreetMap's shapes, or from satellite pictures with names on top. Only the parts in
 * the picture are fetched, and MapLibre keeps them for next time.
 */
class Maps(context: Context) {
    private val app = context.applicationContext

    /** The map with a place in the middle and north at the top. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun around(at: Position, width: Int, height: Int, pixelsPerKm: Double, kind: MapKind): Background {
        val drawn = CompletableFuture<Bitmap>()
        val main = Handler(Looper.getMainLooper())
        var snapshotter: MapSnapshotter? = null
        // MapLibre only works from the main thread, but does the drawing on its own.
        main.post {
            MapLibre.getInstance(app)
            val options = MapSnapshotter.Options((width / SHARPNESS).toInt(), (height / SHARPNESS).toInt())
                .withPixelRatio(SHARPNESS)
                .withStyle(kind.style)
                .withCameraPosition(
                    CameraPosition.Builder().target(LatLng(at.lat, at.lon)).zoom(zoomFor(at, pixelsPerKm)).build(),
                )
                // CourseMap writes the credit, where the rings and planes don't cover it.
                .withLogo(false)
                .withAttribution(false)
            snapshotter = MapSnapshotter(app, options).apply {
                start({ drawn.complete(it.bitmap) }, { drawn.completeExceptionally(IOException(it)) })
            }
        }
        try {
            return Background(drawn.get(TIMEOUT_SECONDS, TimeUnit.SECONDS), kind)
        } catch (e: ExecutionException) {
            throw IOException("Couldn't draw the map", e)
        } catch (e: TimeoutException) {
            main.post { snapshotter?.cancel() }
            throw IOException("The map took too long", e)
        }
    }

    /** The map for the drawing of a plane's course. */
    @Throws(IOException::class)
    fun behind(sighting: Sighting, kind: MapKind): Background = around(
        sighting.from,
        CourseMap.PICTURE_WIDTH,
        CourseMap.PICTURE_HEIGHT,
        CourseMap.pixelsPerKm(CourseMap.PICTURE_HEIGHT, outerRingKm(sighting.distanceKm)),
        kind,
    )

    private val MapKind.style
        get() = when (this) {
            MapKind.STREETS -> "https://tiles.openfreemap.org/styles/liberty"
            MapKind.SATELLITE -> "asset://satellite.json"
        }

    private companion object {
        const val TIMEOUT_SECONDS = 10L
    }
}
