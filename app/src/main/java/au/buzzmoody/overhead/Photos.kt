package au.buzzmoody.overhead

import java.io.IOException
import java.util.Collections
import org.json.JSONException
import org.json.JSONObject

/** Where a plane's photo is, and who to credit. */
data class Photo(val address: String, val photographer: String?, val link: String?)

/**
 * Finds photos with hexdb.io, which is free for a project only you use. Photos belong to their photographers: show them
 * as they are, with credit and a link, and never save them.
 */
object Photos {
    private const val MOST_REMEMBERED = 500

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

    internal fun parse(json: String): Photo? {
        val images = try {
            JSONObject(json).optJSONObject("images")
        } catch (e: JSONException) {
            throw IOException("hexdb.io's answer made no sense", e)
        } ?: return null
        fun text(key: String) = if (images.isNull(key)) null else images.optString(key).ifBlank { null }
        fun address(key: String) = text(key)?.takeIf { it.startsWith("https://") }
        return Photo(
            address = address("full") ?: address("thumbnail") ?: return null,
            photographer = text("photographer"),
            link = address("link"),
        )
    }
}
