package au.buzzmoody.overhead

import java.io.File
import java.io.IOException
import java.time.Duration

/**
 * Looks up routes in Virtual Radar Server's standing data, which anyone may use. It's a small file for each airline and
 * area, so the ones needed are kept on the phone and fetched again once a week.
 */
class RouteBook(private val folder: File, private val get: (String) -> ByteArray? = { fetch(it) }) {

    /** Blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun legFor(plane: Plane): Leg? {
        val flight = plane.callsign?.let(::flightNumber) ?: return null
        val airline = flight.take(3)
        val codes = parseCsv(file("routes/schema-01/${airline.first()}/$airline-all.csv"))
            .firstOrNull { it["Callsign"] == flight }
            ?.get("AirportCodes")
            ?: return null
        // If one isn't known, a leg either side of it could be missed, so don't guess.
        val stops = codes.split("-").map { airport(it) ?: return null }
        return currentLeg(stops, plane)
    }

    private fun airport(code: String): Airport? {
        if (!code.matches(Regex("[A-Z0-9]{3,4}"))) return null
        val row = parseCsv(file("airports/schema-01/${code.first()}/${code.take(2)}.csv"))
            .firstOrNull { it["Code"] == code }
            ?: return null
        val lat = row["Latitude"]?.toDoubleOrNull() ?: return null
        val lon = row["Longitude"]?.toDoubleOrNull() ?: return null
        val place = row["Location"].orEmpty().ifEmpty { row["Name"].orEmpty() }.ifEmpty { code }
        return Airport(code, place, Position(lat, lon))
    }

    @Synchronized
    private fun file(path: String): String {
        val saved = File(folder, path.replace('/', '_'))
        val age = Duration.ofMillis(System.currentTimeMillis() - saved.lastModified())
        if (saved.exists() && age < KEEP_FOR) return saved.readText()
        val bytes = try {
            // An empty file remembers that there isn't one, so it isn't asked for again each time.
            get("$SOURCE/$path") ?: ByteArray(0)
        } catch (e: IOException) {
            if (saved.exists()) return saved.readText()
            throw e
        }
        folder.mkdirs()
        saved.writeBytes(bytes)
        return bytes.decodeToString()
    }

    private companion object {
        const val SOURCE = "https://raw.githubusercontent.com/vradarserver/standing-data/main"
        val KEEP_FOR: Duration = Duration.ofDays(7)
    }
}
