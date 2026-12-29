package au.buzzmoody.overhead

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.ceil

/** Somewhere to get planes from. Any service with replies in ADS-B Exchange's version 2 format is easy to add. */
interface PlaneSource {
    /** Blocks until there's an answer, so call it off the main thread. */
    @Throws(IOException::class)
    fun planesNear(position: Position, radiusKm: Int): List<Plane>
}

/** adsb.fi's open data: free for personal use, up to one request a second, credited with a link in the app. */
object AdsbFi : PlaneSource {
    private const val TIMEOUT_MS = 15_000

    override fun planesNear(position: Position, radiusKm: Int): List<Plane> {
        val connection = URL(address(position, radiusKm)).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != 200) throw IOException("adsb.fi answered ${connection.responseCode}")
            val reply = connection.inputStream.bufferedReader().use { it.readText() }
            return try {
                Plane.parseAll(reply)
            } catch (e: org.json.JSONException) {
                throw IOException("adsb.fi's answer made no sense", e)
            }
        } finally {
            connection.disconnect()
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
