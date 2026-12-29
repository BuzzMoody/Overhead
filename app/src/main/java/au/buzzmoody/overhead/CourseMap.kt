package au.buzzmoody.overhead

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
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

private val RINGS_KM = listOf(2, 4, 10, 20, 30, 40, 60, 80, 100)

/** Draws where a plane is, where it has been and where it's heading, with you in the middle and north at the top. */
class CourseMap(private val context: Context) {

    /** Small enough for the corner of an alert, so without any writing. */
    fun icon(sighting: Sighting): Bitmap = draw(sighting, 192, 192, writing = false)

    fun picture(sighting: Sighting): Bitmap = draw(sighting, 960, 480, writing = true)

    private fun draw(sighting: Sighting, width: Int, height: Int, writing: Boolean): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        canvas.drawColor(SKY)

        val ringKm = outerRingKm(sighting.distanceKm)
        val radius = height * 0.44f
        val scale = radius / ringKm
        val x = { point: Offset -> width / 2f + (point.east * scale).toFloat() }
        val y = { point: Offset -> height / 2f - (point.north * scale).toFloat() }

        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = height / 120f
            color = RING
        }
        canvas.drawCircle(width / 2f, height / 2f, radius, line)
        canvas.drawCircle(width / 2f, height / 2f, radius / 2, line)
        if (writing) {
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK
                textSize = height / 18f
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
            val gap = text.textSize * 1.2f
            canvas.drawText("N", width / 2f, height / 2f - radius + gap, text)
            canvas.drawText("$ringKm km", width / 2f, height / 2f + radius - gap / 2, text)
        }

        val here = offset(sighting.from, sighting.plane.position)
        val course = Paint(line).apply {
            color = PLANE
            strokeWidth = height / 60f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val been = Path()
        (sighting.trail.map { offset(sighting.from, it) } + here).forEachIndexed { i, point ->
            if (i == 0) been.moveTo(x(point), y(point)) else been.lineTo(x(point), y(point))
        }
        canvas.drawPath(been, course)
        sighting.plane.track?.let {
            val angle = Math.toRadians(it)
            val ahead = Offset(here.east + ringKm * 3 * sin(angle), here.north + ringKm * 3 * cos(angle))
            course.pathEffect = DashPathEffect(floatArrayOf(height / 60f, height / 25f), 0f)
            canvas.drawLine(x(here), y(here), x(ahead), y(ahead), course)
        }

        val you = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = INK }
        canvas.drawCircle(width / 2f, height / 2f, height / 28f, you)

        val size = if (writing) height / 6 else height / 3
        context.getDrawable(R.drawable.ic_plane)!!.mutate().apply {
            // The drawing already points north-east.
            setTint(PLANE)
            setBounds(-size / 2, -size / 2, size / 2, size / 2)
            canvas.withTranslation(x(here), y(here)) {
                rotate((sighting.plane.track ?: 45.0).toFloat() - 45)
                draw(this)
            }
        }
        return bitmap
    }

    private companion object {
        const val SKY = 0xFF8CCBF2.toInt()
        const val RING = 0x99FFFFFF.toInt()
        const val INK = 0xFF0D1F2D.toInt()
        const val PLANE = 0xFFF2591D.toInt()
    }
}
