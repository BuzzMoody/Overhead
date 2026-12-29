package au.buzzmoody.overhead

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.IOException
import java.time.Duration

/** Airline logos, from a public collection. They belong to the airlines, so they aren't kept in this repository. */
class Logos(context: Context) {
    private val files = SavedFiles(File(context.cacheDir, "logos"), Duration.ofDays(30))

    /** Gives null for an airline that isn't in the collection. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun of(plane: Plane): Bitmap? {
        val airline = plane.airline ?: return null
        val bytes = files.read("$SOURCE/$airline.png", "$airline.png") ?: return null
        val logo = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        // On white, as some are black.
        val bitmap = createBitmap(SIZE, SIZE)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val scale = SIZE * 0.78f / maxOf(logo.width, logo.height)
        val left = (SIZE - logo.width * scale) / 2
        val top = (SIZE - logo.height * scale) / 2
        canvas.drawBitmap(
            logo,
            null,
            RectF(left, top, SIZE - left, SIZE - top),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
        )
        return bitmap
    }

    private companion object {
        const val SOURCE = "https://raw.githubusercontent.com/Jxck-S/airline-logos/main/flightaware_logos"
        const val SIZE = 192
    }
}
