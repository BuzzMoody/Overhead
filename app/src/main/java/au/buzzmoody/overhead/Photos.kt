package au.buzzmoody.overhead

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.IOException
import java.util.Collections
import org.json.JSONException
import org.json.JSONObject

/** Where a plane's photo is, and who to credit. hexdb.io's own photos don't say who took them. */
data class Photo(val address: String, val photographer: String?, val link: String?)

/**
 * Finds photos with hexdb.io, which is free for a project only you use. Photos belong to their photographers: show them
 * as they are, with credit and a link, and never save them. The credit is in the app, once the alert is tapped.
 */
object Photos {
    private const val MOST_REMEMBERED = 500
    private const val LARGEST = 5_000_000

    /** Android has room for a wide photo in the corner of an alert, but not for a bigger one. */
    private const val WIDTH = 340

    private val found = Collections.synchronizedMap(
        object : LinkedHashMap<String, Photo?>() {
            override fun removeEldestEntry(eldest: Map.Entry<String, Photo?>) = size > MOST_REMEMBERED
        },
    )

    /** Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun of(plane: Plane): Photo? {
        // Addresses that start with ~ are made up by a receiver, so nothing is known about them.
        if (!plane.hex.matches(Regex("[0-9a-f]{6}"))) return null
        if (plane.hex !in found) {
            found[plane.hex] = fetch("https://hexdb.io/api/v2/aircraft/${plane.hex}")?.let { parse(it.decodeToString()) }
        }
        return found[plane.hex]
    }

    /** The photo that was found for a plane's alert, if there was one. */
    fun found(hex: String): Photo? = found[hex]

    /** A plane's photo, small enough for the corner of an alert. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun pictureOf(plane: Plane): Bitmap? {
        val bytes = fetch((of(plane) ?: return null).address, LARGEST) ?: return null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var shrink = 1
        while (size.outWidth / (shrink * 2) >= WIDTH) shrink *= 2
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = shrink })
            ?: return null
        return if (picture.width > WIDTH) picture.scale(WIDTH, picture.height * WIDTH / picture.width) else picture
    }

    internal fun parse(json: String): Photo? {
        val images = try {
            JSONObject(json).optJSONObject("images")
        } catch (e: JSONException) {
            throw IOException("hexdb.io's answer made no sense", e)
        } ?: return null
        fun text(key: String) = if (images.isNull(key)) null else images.optString(key).ifBlank { null }
        fun address(key: String) = text(key)?.takeIf { it.startsWith("https://") }
        return Photo(
            address = address("thumbnail") ?: address("full") ?: return null,
            photographer = text("photographer"),
            link = address("link"),
        )
    }
}
