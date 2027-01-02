package au.buzzmoody.overhead

import android.content.Context
import java.io.File
import java.io.IOException
import java.time.Duration

/** Lists that anyone may use. */
const val STANDING_DATA = "https://raw.githubusercontent.com/vradarserver/standing-data/main"

/**
 * Looks up routes in Virtual Radar Server's standing data, which anyone may use. It's a small file for each airline and
 * area, so the ones needed are kept on the phone and fetched again once a week.
 */
class RouteBook(folder: File, get: (String) -> ByteArray? = { fetch(it) }) {
    private val files = SavedFiles(folder, KEEP_FOR, get)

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
        return Airport(code, place, Position(lat, lon), row["IATA"]?.ifEmpty { null })
    }

    private fun file(path: String): String =
        files.read("$STANDING_DATA/$path", path.replace('/', '_'))?.decodeToString().orEmpty()

    companion object {
        private val KEEP_FOR: Duration = Duration.ofDays(7)
        @Volatile private var instance: RouteBook? = null

        /** The same one for the service and the screen, so that they don't both write a file at once. */
        fun of(context: Context): RouteBook = instance ?: synchronized(this) {
            instance ?: RouteBook(File(context.cacheDir, "routes")).also { instance = it }
        }
    }
}
