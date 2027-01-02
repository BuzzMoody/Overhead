package au.buzzmoody.overhead

import java.io.File
import java.io.IOException
import java.time.Duration
import java.util.Locale

/**
 * Looks up airlines, engines and countries in Virtual Radar Server's standing data, which anyone may use. Like the routes,
 * the lists are kept on the phone, and fetched again after a month.
 */
class FactBook(folder: File, get: (String) -> ByteArray? = { fetch(it) }) {
    private val files = SavedFiles(folder, KEEP_FOR, get)

    /** The name of the airline that a flight is for. Like the rest here, it blocks, so call it off the main thread. */
    @Throws(IOException::class)
    fun airline(callsign: String): String? {
        val code = callsign.take(3)
        return rows("airlines/schema-01/airlines.csv").firstOrNull { it["ICAO"] == code }?.get("Name")
    }

    /** Such as "2 jet engines", for a type such as B738. */
    @Throws(IOException::class)
    fun engines(typeCode: String): String? {
        if (!typeCode.matches(Regex("[A-Z][A-Z0-9]{1,3}"))) return null
        val type = rows("model-type/schema-01/${typeCode.first()}.csv").firstOrNull { it["ICAO"] == typeCode } ?: return null
        val count = type["Engines"]?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val kind = when (type["EngineTypeCode"]) {
            "J" -> "jet"
            "P" -> "piston"
            // A turboprop turns a propeller, and a helicopter doesn't have one.
            "T" -> if (type["SpeciesCode"] == "H") "turbine" else "turboprop"
            "E" -> "electric"
            "R" -> "rocket"
            else -> return null
        }
        return "$count $kind ${if (count == 1) "engine" else "engines"}"
    }

    /** Where a plane is registered. Each country has its own range of addresses. */
    @Throws(IOException::class)
    fun country(hex: String): String? {
        val address = hex.toIntOrNull(16) ?: return null
        return rows("code-blocks/schema-01/code-blocks.csv")
            .filter { it["CountryISO2"] != UNKNOWN }
            .filter { row ->
                val mask = row["SignificantBitmask"]?.toIntOrNull(16)
                mask != null && address and mask == row["Bitmask"]?.toIntOrNull(16)
            }
            // Ranges can be inside others, so go by the smallest.
            .maxByOrNull { it["SignificantBitmask"].orEmpty().uppercase() }
            ?.get("CountryISO2")
            ?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.ENGLISH) }
    }

    private fun rows(path: String): Sequence<Map<String, String>> =
        parseCsv(files.read("$STANDING_DATA/$path", path.replace('/', '_'))?.decodeToString().orEmpty())

    private companion object {
        val KEEP_FOR: Duration = Duration.ofDays(30)

        /** For addresses that don't belong to a country. */
        const val UNKNOWN = "ZZ"
    }
}
