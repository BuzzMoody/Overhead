package au.buzzmoody.overhead

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import java.io.IOException
import java.net.URI
import java.util.Collections
import org.json.JSONException
import org.json.JSONObject

/** Where a plane's photo is, in two sizes, and who to credit. hexdb.io's own photos don't say who took them. */
data class Photo(val small: String, val large: String, val photographer: String?, val link: String?) {
    /** Such as "Photo: A Person", or where it's from if it isn't known who took it. */
    fun credit(label: String): String =
        if (photographer != null) "$label: $photographer" else "$label from ${link?.let { URI(it).host } ?: "hexdb.io"}"
}

/** A photo for the card over the map. */
class LargePhoto(val picture: Bitmap, val photo: Photo)

/**
 * Finds photos with hexdb.io, which is free for a project only you use. Photos belong to their photographers: show them
 * as they are, with credit and a link, and never save them. The credit for an alert's is in the app, once it's tapped.
 */
object Photos {
    private const val MOST_REMEMBERED = 500
    private const val LARGEST = 5_000_000

    /** Android has room for a wide photo in the corner of an alert, but not for a bigger one. */
    private const val SMALL = 340

    /** Sharp on the card on most screens, without taking up much memory. */
    private const val LARGE = 1280

    private val found = Collections.synchronizedMap(
        object : LinkedHashMap<String, Known>() {
            override fun removeEldestEntry(eldest: Map.Entry<String, Known>) = size > MOST_REMEMBERED
        },
    )

    /** Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun of(hex: String): Photo? = known(hex)?.photo

    /** Who owns a plane, as far as hexdb.io knows. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun ownerOf(hex: String): String? = known(hex)?.owner

    /** As far as hexdb.io knows. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun registrationOf(hex: String): String? = known(hex)?.registration

    /** One at a time, as the map's card and the details can ask about the same plane at once. */
    @Synchronized
    private fun known(hex: String): Known? {
        // Addresses that start with ~ are made up by a receiver, so nothing is known about them.
        if (!hex.matches(Regex("[0-9a-f]{6}"))) return null
        if (hex !in found) found[hex] = Known.from(fetch("https://hexdb.io/api/v2/aircraft/$hex")?.decodeToString())
        return found[hex]
    }

    /** A plane's photo, small enough for the corner of an alert. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun pictureOf(plane: Plane): Bitmap? = of(plane.hex)?.let { picture(it.small, SMALL) }

    /** A plane's photo, for the card over the map and for its details. Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun largeOf(hex: String): LargePhoto? = synchronized(gettingLarge) {
        latest(hex)?.let { return it }
        val photo = of(hex) ?: return null
        LargePhoto(picture(photo.large, LARGE) ?: return null, photo).also { latest = hex to it }
    }

    private val gettingLarge = Any()

    /** In memory only, so that unfolding the phone doesn't fetch the same one again. */
    @Volatile private var latest: Pair<String, LargePhoto>? = null

    /** The plane's large photo, if it was the last one that was shown. */
    fun latest(hex: String): LargePhoto? = latest?.takeIf { it.first == hex }?.second

    private fun picture(address: String, widest: Int): Bitmap? {
        val bytes = fetch(address, LARGEST) ?: return null
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var shrink = 1
        while (size.outWidth / (shrink * 2) >= widest) shrink *= 2
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = shrink })
            ?: return null
        return if (picture.width > widest) picture.scale(widest, picture.height * widest / picture.width) else picture
    }

    private class Known(val photo: Photo?, val owner: String?, val registration: String?) {
        companion object {
            fun from(json: String?) =
                Known(json?.let(::parse), json?.let { parse(it, "registered_owner") }, json?.let { parse(it, "registration") })
        }
    }

    internal fun parse(json: String, key: String): String? = read(json).run {
        if (isNull(key)) null else getString(key).trim().ifEmpty { null }
    }

    private fun read(json: String): JSONObject = try {
        JSONObject(json)
    } catch (e: JSONException) {
        throw IOException("hexdb.io's answer made no sense", e)
    }

    internal fun parse(json: String): Photo? {
        val images = read(json).optJSONObject("images") ?: return null
        fun text(key: String) = if (images.isNull(key)) null else images.optString(key).ifBlank { null }
        fun address(key: String) = text(key)?.takeIf { it.startsWith("https://") }
        val small = address("thumbnail")
        val large = address("full")
        return Photo(
            small = small ?: large ?: return null,
            large = large ?: small ?: return null,
            photographer = text("photographer"),
            link = address("link"),
        )
    }
}
