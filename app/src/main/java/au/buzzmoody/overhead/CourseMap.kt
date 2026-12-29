package au.buzzmoody.overhead

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import kotlin.math.cos
import kotlin.math.sin

/** A point on the map, in kilometres east and north of you. */
data class Offset(val east: Double, val north: Double)

fun offset(from: Position, to: Position): Offset {
    val km = distanceKm(from, to)
    val angle = Math.toRadians(bearing(from, to))
    return Offset(km * sin(angle), km * cos(angle))
}

/** The distance for the map's outer ring, so that the plane fits inside it. */
fun outerRingKm(distanceKm: Double): Int = RINGS_KM.firstOrNull { it >= distanceKm * 1.1 } ?: RINGS_KM.last()

private val RINGS_KM = listOf(2, 4, 10, 20, 30, 40, 60, 80, 100, 120)

val Shape.icon: Int
    get() = when (this) {
        Shape.AIRLINER -> R.drawable.ic_airliner
        Shape.LIGHT_PLANE -> R.drawable.ic_light_plane
        Shape.HELICOPTER -> R.drawable.ic_helicopter
        Shape.MILITARY -> R.drawable.ic_military
    }

/**
 * Draws planes around you, with you in the middle and north at the top. The map behind them is optional, for when there's
 * no connection: without one, it's plain yellow by day and black at night. Satellite pictures are dark, so they get the
 * same colours by day as at night.
 */
class CourseMap(private val context: Context) {
    private val lettering: Typeface = context.resources.getFont(R.font.b612_bold)

    /** The plane's course, to fill the big space in an alert. */
    fun picture(sighting: Sighting, map: Background?, night: Boolean): Bitmap {
        val bitmap = createBitmap(PICTURE_WIDTH, PICTURE_HEIGHT)
        val ringKm = outerRingKm(sighting.distanceKm)
        Drawing(bitmap, ringKm, map, night).apply {
            credit()
            ring(ringKm / 2.0)
            ring(ringKm.toDouble())
            look(sighting.bearing)
            course(sighting)
            you()
            plane(sighting.plane, offset(sighting.from, sighting.plane.position), size = height / 5f)
            north(ringKm)
            label("$ringKm km", ringKm)
        }
        return bitmap
    }

    /** Small enough for the corner of an alert, so without any writing. */
    fun icon(sighting: Sighting, map: Background?, night: Boolean): Bitmap {
        val bitmap = createBitmap(ICON_SIZE, ICON_SIZE)
        val ringKm = outerRingKm(sighting.distanceKm)
        Drawing(bitmap, ringKm, map, night).apply {
            ring(ringKm.toDouble())
            course(sighting)
            you()
            plane(sighting.plane, offset(sighting.from, sighting.plane.position), size = height / 2.4f)
        }
        return bitmap
    }

    /** Every plane near you, for the app's screen. */
    fun nearby(nearby: Nearby, settings: Settings, map: Background?, night: Boolean): Bitmap {
        val bitmap = createBitmap(NEARBY_SIZE, NEARBY_SIZE)
        val outer = settings.furthestKm
        val inner = minOf(settings.lowKm, settings.highKm)
        Drawing(bitmap, outer, map, night).apply {
            credit()
            ring(inner.toDouble())
            ring(outer.toDouble())
            you()
            // Smaller when there's more sky to fit in, as there are more of them.
            val size = height / (12f + outer / 12f)
            for (plane in nearby.planes) plane(plane, offset(nearby.here, plane.position), size)
            north(outer)
            // Only where it has room between you and the outer ring.
            if (inner in outer * 3 / 10..outer * 17 / 20) label("$inner km", inner)
            label("$outer km", outer)
        }
        return bitmap
    }

    private inner class Drawing(bitmap: Bitmap, ringKm: Int, private val map: Background?, night: Boolean) {
        private val dark = night || map?.kind == MapKind.SATELLITE
        private val plain = map == null && !night
        private val canvas = Canvas(bitmap)
        private val width = bitmap.width.toFloat()
        val height = bitmap.height.toFloat()
        private val scale = pixelsPerKm(bitmap.height, ringKm).toFloat()
        private val front = if (dark) YELLOW else INK
        private val back = if (dark) INK else YELLOW

        /** Around writing, which would be hard to read with yellow so close. */
        private val paper = if (dark) INK else if (map == null) YELLOW else Color.WHITE
        private val thin = height / 200

        init {
            canvas.drawColor(if (night) INK else YELLOW)
            if (map != null) {
                // The corner of an alert shows the middle of the same map.
                val picture = map.picture
                val side = picture.height * bitmap.width / bitmap.height
                val from = Rect((picture.width - side) / 2, 0, (picture.width + side) / 2, picture.height)
                val tone = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    if (map.kind == MapKind.STREETS) colorFilter = if (night) DARK else SOFT
                }
                canvas.drawBitmap(picture, from, RectF(0f, 0f, width, height), tone)
            }
        }

        private fun x(point: Offset) = width / 2 + (point.east * scale).toFloat()
        private fun y(point: Offset) = height / 2 - (point.north * scale).toFloat()

        private fun line(colour: Int, thickness: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = thickness
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = colour
        }

        private fun fill(colour: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour }

        fun ring(km: Double) {
            canvas.drawCircle(width / 2, height / 2, (km * scale).toFloat(), line(front, thin).apply { alpha = 130 })
        }

        /** Points from you towards the plane. */
        fun look(bearing: Double) {
            val reach = height * 0.19f
            // Yellow wouldn't show on plain yellow.
            val beam = if (plain) fill(INK).apply { alpha = 60 } else fill(YELLOW).apply { alpha = 170 }
            val box = RectF(width / 2 - reach, height / 2 - reach, width / 2 + reach, height / 2 + reach)
            canvas.drawArc(box, bearing.toFloat() - 90 - LOOK_WIDTH / 2, LOOK_WIDTH, true, beam)
        }

        /** Solid for where it has been, and dots for where it's heading. */
        fun course(sighting: Sighting) {
            val here = offset(sighting.from, sighting.plane.position)
            val been = Path()
            (sighting.trail.map { offset(sighting.from, it) } + here).forEachIndexed { i, point ->
                if (i == 0) been.moveTo(x(point), y(point)) else been.lineTo(x(point), y(point))
            }
            canvas.drawPath(been, line(back, height / 27))
            canvas.drawPath(been, line(front, height / 60))
            val angle = Math.toRadians(sighting.plane.track ?: return)
            val far = (width + height) / scale
            val ahead = Offset(here.east + far * sin(angle), here.north + far * cos(angle))
            for ((colour, thickness) in listOf(back to height / 27, front to height / 60)) {
                val dots = line(colour, thickness).apply {
                    pathEffect = DashPathEffect(floatArrayOf(0.01f, height / 24), 0f)
                }
                canvas.drawLine(x(here), y(here), x(ahead), y(ahead), dots)
            }
        }

        fun you() {
            canvas.drawCircle(width / 2, height / 2, height / 24, fill(back))
            canvas.drawCircle(width / 2, height / 2, height / 38, fill(front))
        }

        fun plane(plane: Plane, at: Offset, size: Float) {
            val half = (size / 2).toInt()
            val drawing = context.getDrawable(plane.shape.icon)!!.mutate()
            drawing.setBounds(-half, -half, half, half)
            canvas.withTranslation(x(at), y(at)) {
                rotate((plane.track ?: 0.0).toFloat())
                // An outline, so that it stands out from the map.
                drawing.setTint(back)
                for (angle in 0 until 360 step 30) {
                    val out = size / 18
                    withTranslation(
                        out * cos(Math.toRadians(angle.toDouble())).toFloat(),
                        out * sin(Math.toRadians(angle.toDouble())).toFloat(),
                    ) { drawing.draw(this) }
                }
                drawing.setTint(front)
                drawing.draw(this)
            }
        }

        fun north(ringKm: Int) = write("N", width / 2, height / 2 - ringKm * scale + textSize * 1.35f)

        fun label(text: String, ringKm: Int) = write(text, width / 2, height / 2 + ringKm * scale - textSize * 0.5f)

        /** The maps are free to use as long as they say where they're from. Drawn first, so that it can't hide a plane. */
        fun credit() {
            val lines = when (map?.kind ?: return) {
                MapKind.STREETS -> STREETS_CREDIT
                MapKind.SATELLITE -> SATELLITE_CREDIT
            }
            val writing = fill(front).apply {
                typeface = lettering
                textSize = 18f
                textAlign = Paint.Align.RIGHT
            }
            val top = height - 18 - lines.size * 24
            // Keeps the map's own names from showing through.
            canvas.drawRect(width - 36 - lines.maxOf(writing::measureText), top, width, height, fill(paper).apply { alpha = 200 })
            lines.forEachIndexed { i, line -> canvas.drawText(line, width - 24, top + 20 + i * 24, writing) }
        }

        private val textSize get() = height / 18

        private fun write(text: String, x: Float, y: Float) {
            for (paint in listOf(line(paper, textSize / 4), fill(front))) {
                paint.typeface = lettering
                paint.textSize = textSize
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(text, x, y, paint)
            }
        }
    }

    companion object {
        const val PICTURE_WIDTH = 960
        const val PICTURE_HEIGHT = 540
        const val NEARBY_SIZE = 960
        private const val ICON_SIZE = 192
        private const val LOOK_WIDTH = 48f

        private val STREETS_CREDIT = listOf("OpenFreeMap © OpenMapTiles", "Data from OpenStreetMap")
        private val SATELLITE_CREDIT = listOf(
            "EOxCloudless by EOX IT Services GmbH",
            "Contains modified Copernicus",
            "Sentinel data 2025",
        ) + STREETS_CREDIT

        /** How far apart things are on a drawing of this height, when its outer ring is this far away. */
        fun pixelsPerKm(height: Int, ringKm: Int): Double = height * 0.45 / ringKm

        private const val INK = 0xFF161616.toInt()
        private const val YELLOW = 0xFFFFCC00.toInt()

        /** Paler, so that the planes stand out, but still with blue water and green parks. */
        private val SOFT = ColorMatrixColorFilter(
            ColorMatrix().apply {
                setSaturation(0.55f)
                postConcat(tone(0.85f, 38f))
            },
        )

        /** Greys, with light and dark swapped. */
        private val DARK = ColorMatrixColorFilter(
            ColorMatrix().apply {
                setSaturation(0f)
                postConcat(tone(-1.05f, 285f))
            },
        )

        private fun tone(times: Float, plus: Float) = ColorMatrix(
            floatArrayOf(
                times, 0f, 0f, 0f, plus,
                0f, times, 0f, 0f, plus,
                0f, 0f, times, 0f, plus,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }
}
