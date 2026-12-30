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
import kotlin.math.hypot
import kotlin.math.roundToInt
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

/** A map for the app's screen, and what it was drawn for. */
class RadarMap(val background: Background, val at: Position, val pixelsPerKm: Float)

/** Where things go on the app's map, which can be any shape. [dp] is the pixels in one. */
class RadarFrame(val width: Float, val height: Float, val dp: Float, outerKm: Int) {
    val shortest = minOf(width, height)
    val pixelsPerKm = shortest * 0.435f / outerKm
    val planeSize = (shortest * 0.068f).coerceIn(18 * dp, 28 * dp)

    /** Whether the bottom of the outer ring is behind the buttons and credit along the bottom of the map. */
    val isCrowded = width < 440 * dp && (height - shortest * 0.87f) / 2 < 56 * dp

    fun shows(at: Offset): Boolean = x(at) in -planeSize..width + planeSize && y(at) in -planeSize..height + planeSize

    /** The plane under a finger, if there is one. */
    fun planeAt(x: Float, y: Float, nearby: Nearby): Sighting? = nearby.planes
        .map { it to offset(nearby.here, it.plane.position).let { at -> hypot(x(at) - x, y(at) - y) } }
        .filter { (_, away) -> away <= 24 * dp }
        .minByOrNull { (_, away) -> away }
        ?.first

    private fun x(point: Offset) = width / 2 + (point.east * pixelsPerKm).toFloat()
    private fun y(point: Offset) = height / 2 - (point.north * pixelsPerKm).toFloat()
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
        drawing(bitmap, ringKm, map, night).apply {
            credit(map)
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
        drawing(bitmap, ringKm, map, night).apply {
            ring(ringKm.toDouble())
            course(sighting)
            you()
            plane(sighting.plane, offset(sighting.from, sighting.plane.position), size = height / 2.4f)
        }
        return bitmap
    }

    /** Every plane near you, for the app's screen. Ones that are too far away to alert for are faint. */
    fun radar(canvas: Canvas, radar: RadarFrame, nearby: Nearby, settings: Settings, chosen: Sighting?, map: RadarMap?, night: Boolean) {
        val inner = minOf(settings.lowKm, settings.highKm)
        val outer = settings.furthestKm
        val dp = radar.dp
        val dark = night || map?.background?.kind == MapKind.SATELLITE
        val sizes = Sizes(
            ring = 1.4f * dp,
            course = 2.6f * dp,
            outline = 6 * dp,
            gap = 9 * dp,
            you = 8.5f * dp,
            text = (radar.shortest * 0.036f).coerceIn(10.5f * dp, 13.5f * dp),
        )
        Drawing(canvas, radar.width, radar.height, radar.pixelsPerKm, sizes, dark, paper = if (dark) INK else Color.WHITE).apply {
            canvas.drawColor(if (night) NO_MAP_DARK else NO_MAP_LIGHT)
            if (map != null) map(map, nearby.here, night)
            ring(inner.toDouble())
            ring(outer.toDouble())
            if (chosen != null) course(chosen)
            you()
            for (sighting in nearby.planes) {
                val at = offset(nearby.here, sighting.plane.position)
                val picked = sighting.plane.hex == chosen?.plane?.hex
                if (!radar.shows(at)) continue
                if (picked) highlight(at, radar.planeSize * 0.88f, dp)
                sprite(
                    sighting.plane,
                    at,
                    size = radar.planeSize * if (picked) 1.15f else 1f,
                    alpha = if (picked || settings.reaches(sighting)) 1f else 0.34f,
                )
            }
            north(outer)
            // Only where they have room between you and the outer ring, and between each other.
            val gap = (outer - inner) * radar.pixelsPerKm
            if (inner * radar.pixelsPerKm > 28 * dp && gap > 22 * dp) label("$inner km", inner)
            // At the bottom like the other one, unless the buttons and credit on the map would cover it.
            label("$outer km", outer, side = radar.isCrowded)
        }
    }

    /** Drawing the outline takes a while, so each kind of plane is only drawn again when its size or colours change. */
    private val sprites = mutableMapOf<List<Any>, Bitmap>()

    /** For an alert, where everything is as big as the picture allows. */
    private fun drawing(bitmap: Bitmap, ringKm: Int, map: Background?, night: Boolean): Drawing {
        val dark = night || map?.kind == MapKind.SATELLITE
        val height = bitmap.height.toFloat()
        val sizes = Sizes(
            ring = height / 200,
            course = height / 60,
            outline = height / 27,
            gap = height / 24,
            you = height / 24,
            text = height / 18,
        )
        val paper = if (dark) INK else if (map == null) YELLOW else Color.WHITE
        val scale = pixelsPerKm(bitmap.height, ringKm).toFloat()
        return Drawing(Canvas(bitmap), bitmap.width.toFloat(), height, scale, sizes, dark, paper, plain = map == null && !night)
            .apply { fill(map, night) }
    }

    /** How thick or big to draw things, in pixels. */
    private class Sizes(
        val ring: Float,
        val course: Float,
        /** The course's outline, from one side to the other. */
        val outline: Float,
        /** Between the dots of where a plane is heading. */
        val gap: Float,
        val you: Float,
        val text: Float,
    )

    private inner class Drawing(
        private val canvas: Canvas,
        private val width: Float,
        val height: Float,
        private val scale: Float,
        private val sizes: Sizes,
        dark: Boolean,
        /** Around writing, which would be hard to read with yellow so close. */
        private val paper: Int,
        private val plain: Boolean = false,
    ) {
        private val front = if (dark) YELLOW else INK
        private val back = if (dark) INK else YELLOW

        fun fill(map: Background?, night: Boolean) {
            canvas.drawColor(if (night) INK else YELLOW)
            if (map == null) return
            // The corner of an alert shows the middle of the same map.
            val picture = map.picture
            val side = (picture.height * width / height).toInt()
            val from = Rect((picture.width - side) / 2, 0, (picture.width + side) / 2, picture.height)
            canvas.drawBitmap(picture, from, RectF(0f, 0f, width, height), map.tone(night))
        }

        /** The map may have been drawn for other distances or somewhere else, if there's a better one on its way. */
        fun map(map: RadarMap, here: Position, night: Boolean) {
            val picture = map.background.picture
            val zoom = scale / map.pixelsPerKm
            val middle = offset(here, map.at)
            val across = picture.width * zoom / 2
            val down = picture.height * zoom / 2
            val to = RectF(x(middle) - across, y(middle) - down, x(middle) + across, y(middle) + down)
            canvas.drawBitmap(picture, null, to, map.background.tone(night))
        }

        private fun Background.tone(night: Boolean) = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            if (kind == MapKind.STREETS) colorFilter = if (night) DARK else SOFT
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
            canvas.drawCircle(width / 2, height / 2, (km * scale).toFloat(), line(front, sizes.ring).apply { alpha = 130 })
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
            canvas.drawPath(been, line(back, sizes.outline))
            canvas.drawPath(been, line(front, sizes.course))
            val angle = Math.toRadians(sighting.plane.track ?: return)
            val far = (width + height) / scale
            val ahead = Offset(here.east + far * sin(angle), here.north + far * cos(angle))
            for ((colour, thickness) in listOf(back to sizes.outline, front to sizes.course)) {
                val dots = line(colour, thickness).apply {
                    pathEffect = DashPathEffect(floatArrayOf(0.01f, sizes.gap), 0f)
                }
                canvas.drawLine(x(here), y(here), x(ahead), y(ahead), dots)
            }
        }

        fun you() {
            canvas.drawCircle(width / 2, height / 2, sizes.you, fill(back))
            canvas.drawCircle(width / 2, height / 2, sizes.you * 0.63f, fill(front))
        }

        fun highlight(at: Offset, radius: Float, dp: Float) {
            canvas.drawCircle(x(at), y(at), radius, line(YELLOW, 2.4f * dp))
            canvas.drawCircle(x(at), y(at), radius + 1.8f * dp, line(INK, dp))
        }

        /** The same as [plane], but quick enough to draw a whole sky again while a slider moves. */
        fun sprite(plane: Plane, at: Offset, size: Float, alpha: Float) {
            // Room for the outline.
            val side = (size * 1.2f).roundToInt()
            val picture = sprites.getOrPut(listOf(plane.shape, side, front)) {
                createBitmap(side, side).also { drawPlane(Canvas(it).apply { translate(side / 2f, side / 2f) }, plane.shape, size) }
            }
            canvas.withTranslation(x(at), y(at)) {
                rotate((plane.track ?: 0.0).toFloat())
                val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = (alpha * 255).toInt() }
                drawBitmap(picture, -side / 2f, -side / 2f, paint)
            }
        }

        fun plane(plane: Plane, at: Offset, size: Float) = canvas.withTranslation(x(at), y(at)) {
            rotate((plane.track ?: 0.0).toFloat())
            drawPlane(this, plane.shape, size)
        }

        private fun drawPlane(canvas: Canvas, shape: Shape, size: Float) {
            val half = (size / 2).toInt()
            val drawing = context.getDrawable(shape.icon)!!.mutate()
            drawing.setBounds(-half, -half, half, half)
            // An outline, so that it stands out from the map.
            drawing.setTint(back)
            for (angle in 0 until 360 step 30) {
                val out = size / 18
                canvas.withTranslation(
                    out * cos(Math.toRadians(angle.toDouble())).toFloat(),
                    out * sin(Math.toRadians(angle.toDouble())).toFloat(),
                ) { drawing.draw(this) }
            }
            drawing.setTint(front)
            drawing.draw(canvas)
        }

        fun north(ringKm: Int) = write("N", width / 2, height / 2 - ringKm * scale + sizes.text * 1.35f)

        /** At the bottom of a ring, or on its top right [side]. */
        fun label(text: String, ringKm: Int, side: Boolean = false) {
            val reach = ringKm * scale
            if (side) {
                val across = reach * cos(Math.toRadians(45.0)).toFloat()
                write(text, width / 2 + across, height / 2 - across + sizes.text * 0.35f)
            } else {
                write(text, width / 2, height / 2 + reach - sizes.text * 0.5f)
            }
        }

        /** The maps are free to use as long as they say where they're from. Drawn first, so that it can't hide a plane. */
        fun credit(map: Background?) {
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

        private fun write(text: String, x: Float, y: Float) {
            for (paint in listOf(line(paper, sizes.text / 4), fill(front))) {
                paint.typeface = lettering
                paint.textSize = sizes.text
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(text, x, y, paint)
            }
        }
    }

    companion object {
        const val PICTURE_WIDTH = 960
        const val PICTURE_HEIGHT = 540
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

        /** Close to the colour of the land, for before the map has arrived. */
        private const val NO_MAP_LIGHT = 0xFFF3F2EE.toInt()
        private const val NO_MAP_DARK = 0xFF1E2022.toInt()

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
