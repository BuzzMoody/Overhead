package au.buzzmoody.overhead

import java.io.IOException
import java.util.Locale
import kotlin.math.ceil
import org.json.JSONException

/** Somewhere to get planes from. Any service with replies in ADS-B Exchange's version 2 format is easy to add. */
interface PlaneSource {
    /** Blocks until there's an answer, so call it off the main thread. */
    @Throws(IOException::class)
    fun planesNear(position: Position, radiusKm: Int): List<Plane>

    /** The plane with this address, wherever it is. Null if it isn't in the air, or nothing can hear it. Blocks too. */
    @Throws(IOException::class)
    fun plane(hex: String): Plane?
}

/** adsb.fi's open data: free for personal use, up to one request a second, credited with a link in the app. */
object AdsbFi : PlaneSource {
    override fun planesNear(position: Position, radiusKm: Int): List<Plane> = ask(address(position, radiusKm))

    override fun plane(hex: String): Plane? {
        // Addresses that start with ~ are made up by a receiver, and change.
        if (!hex.matches(Regex("[0-9a-f]{6}"))) return null
        return ask("https://opendata.adsb.fi/api/v2/hex/$hex").firstOrNull()
    }

    private fun ask(address: String): List<Plane> {
        val reply = fetch(address) ?: throw IOException("adsb.fi has moved")
        return try {
            Plane.parseAll(reply.decodeToString())
        } catch (e: JSONException) {
            throw IOException("adsb.fi's answer made no sense", e)
        }
    }

    /** Only asks about the nearest hundredth of a degree, about 1 km, so it never learns exactly where you are. */
    internal fun address(position: Position, radiusKm: Int): String {
        val nauticalMiles = ceil((radiusKm + 1) / 1.852).toInt()
        return String.format(
            Locale.ROOT,
            "https://opendata.adsb.fi/api/v3/lat/%.2f/lon/%.2f/dist/%d",
            position.lat,
            position.lon,
            nauticalMiles,
        )
    }
}
