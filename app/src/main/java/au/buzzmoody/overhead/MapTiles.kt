package au.buzzmoody.overhead

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.IOException
import java.time.Duration
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.tan

/** Where a place is on OpenStreetMap's square map of the world, from 0 to 1 across and down. */
data class WorldPoint(val x: Double, val y: Double)

fun worldPoint(at: Position) = WorldPoint(
    x = (at.lon + 180) / 360,
    y = (1 - asinh(tan(Math.toRadians(at.lat))) / PI) / 2,
)

/** How many pixels wide the whole world would be there, for a kilometre to be this many. */
fun worldWidth(at: Position, pixelsPerKm: Double): Double =
    pixelsPerKm * EQUATOR_KM * cos(Math.toRadians(at.lat))

/** The most detailed zoom at which the names on the map are still big enough to read. */
fun zoomFor(worldWidth: Double): Int = floor(log2(worldWidth / (TILE * LEAST_ENLARGED))).toInt().coerceIn(1, 17)

private const val EQUATOR_KM = 40_075.017
private const val TILE = 256
private const val LEAST_ENLARGED = 1.5

/**
 * Map backgrounds from OpenStreetMap. Its free tiles are for looking at, not for downloading areas, so this only fetches
 * the ones a picture needs and keeps them for a week: https://operations.osmfoundation.org/policies/tiles/
 */
class MapTiles(context: Context) {
    private val files = SavedFiles(File(context.cacheDir, "map"), Duration.ofDays(7))

    /** The map with a place in the middle and north at the top. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun around(at: Position, width: Int, height: Int, pixelsPerKm: Double): Bitmap {
        val world = worldWidth(at, pixelsPerKm)
        val zoom = zoomFor(world)
        val across = 1 shl zoom
        val size = world / across
        val middle = worldPoint(at)
        val left = middle.x * world - width / 2.0
        val top = middle.y * world - height / 2.0

        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        for (row in tiles(top, height, size)) {
            if (row !in 0 until across) continue
            for (column in tiles(left, width, size)) {
                val name = "$zoom/${column.mod(across)}/$row.png"
                val bytes = files.read("$SOURCE/$name", name.replace('/', '-')) ?: continue
                val tile = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Not a map tile")
                val x = (column * size - left).toFloat()
                val y = (row * size - top).toFloat()
                canvas.drawBitmap(tile, null, RectF(x, y, x + size.toFloat(), y + size.toFloat()), smooth)
            }
        }
        return bitmap
    }

    /** The map for the drawing of a plane's course. */
    @Throws(IOException::class)
    fun behind(sighting: Sighting): Bitmap = around(
        sighting.from,
        CourseMap.PICTURE_WIDTH,
        CourseMap.PICTURE_HEIGHT,
        CourseMap.pixelsPerKm(CourseMap.PICTURE_HEIGHT, outerRingKm(sighting.distanceKm)),
    )

    private fun tiles(start: Double, length: Int, size: Double) =
        floor(start / size).toInt()..floor((start + length) / size).toInt()

    private companion object {
        const val SOURCE = "https://tile.openstreetmap.org"
    }
}
