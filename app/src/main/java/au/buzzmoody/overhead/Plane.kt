package au.buzzmoody.overhead

import org.json.JSONObject

enum class Kind { MILITARY, POLICE, COMMERCIAL, OTHER }

/** What it looks like from below. */
enum class Shape { AIRLINER, LIGHT_PLANE, HELICOPTER, MILITARY }

data class Plane(
    val hex: String,
    val position: Position,
    val callsign: String? = null,
    val registration: String? = null,
    val type: String? = null,
    val owner: String? = null,
    val altitudeFt: Int? = null,
    val climbFtPerMin: Int? = null,
    val speedKnots: Double? = null,
    val track: Double? = null,
    val military: Boolean = false,
    /** What the plane says it is, such as A1 for a light plane. */
    val category: String? = null,
) {
    val kind: Kind
        get() = when {
            // A state force's own aircraft can also be marked as military.
            callsign?.matches(POLICE_CALLSIGN) == true || owner?.contains("police", ignoreCase = true) == true ->
                Kind.POLICE
            military -> Kind.MILITARY
            callsign?.matches(AIRLINE_CALLSIGN) == true -> Kind.COMMERCIAL
            else -> Kind.OTHER
        }

    val shape: Shape
        get() = when {
            category == "A7" -> Shape.HELICOPTER
            military -> Shape.MILITARY
            category == "A1" -> Shape.LIGHT_PLANE
            kind == Kind.COMMERCIAL || category in LARGER -> Shape.AIRLINER
            else -> Shape.LIGHT_PLANE
        }

    /** The three letters of the airline it's flying for, such as QFA. */
    val airline: String? get() = callsign?.takeIf { kind == Kind.COMMERCIAL }?.take(3)

    /** Unknown counts as low, as it's mostly small planes that don't send their altitude. */
    val isLow: Boolean get() = altitudeFt == null || altitudeFt < LOW_BELOW_FT

    companion object {
        const val LOW_BELOW_FT = 10_000
        private val LARGER = setOf("A2", "A3", "A4", "A5")
        private const val OLDEST_POSITION_SECONDS = 60.0

        /** Like POL30, which Australian police aircraft use. */
        private val POLICE_CALLSIGN = Regex("POL(AIR)?\\d+")

        /** An airline's three letters and a flight number, like QFA771 or QLK12D. */
        private val AIRLINE_CALLSIGN = Regex("[A-Z]{3}\\d[A-Z0-9]{0,3}")

        /** Reads the planes that are in the air from a reply in ADS-B Exchange's version 2 format. */
        fun parseAll(json: String): List<Plane> {
            val list = JSONObject(json).getJSONArray("ac")
            return (0 until list.length()).mapNotNull { parse(list.getJSONObject(it)) }
        }

        private fun parse(o: JSONObject): Plane? {
            if (!o.has("lat") || !o.has("lon") || o.opt("alt_baro") == "ground") return null
            // Airport vehicles and masts, which send positions too.
            if (o.optString("category").startsWith("C") || o.optString("t") in setOf("GND", "TWR")) return null
            if (o.optDouble("seen_pos", 0.0) > OLDEST_POSITION_SECONDS) return null
            return Plane(
                hex = o.getString("hex"),
                position = Position(o.getDouble("lat"), o.getDouble("lon")),
                callsign = o.text("flight"),
                registration = o.text("r"),
                type = (o.text("desc") ?: o.text("t"))?.let(::tidyName),
                owner = o.text("ownOp")?.let(::tidyName),
                altitudeFt = (o.number("alt_baro") ?: o.number("alt_geom"))?.toInt(),
                climbFtPerMin = (o.number("baro_rate") ?: o.number("geom_rate"))?.toInt(),
                speedKnots = o.number("gs"),
                track = o.number("track"),
                military = o.optInt("dbFlags") and 1 != 0,
                category = o.text("category"),
            )
        }

        private fun JSONObject.text(key: String) = optString(key).trim().ifEmpty { null }

        private fun JSONObject.number(key: String) = optDouble(key).takeUnless { it.isNaN() }
    }
}

private val COMPANY_ENDING = Regex(" (PTY|LTD|LIMITED|PTY LTD|PTY LIMITED)\\b\\.?", RegexOption.IGNORE_CASE)
private val WORD = Regex("[\\p{L}\\d'.&-]+")

/**
 * Turns "BOEING 737-800" into "Boeing 737-800", and leaves out "PTY LTD". Short words and those with digits are left as
 * they are, as in "ATR 72" or "NSW".
 */
internal fun tidyName(name: String): String = WORD.replace(name.replace(COMPANY_ENDING, "")) {
    val word = it.value
    if (word.length <= 3 || word.any { c -> c.isDigit() || c.isLowerCase() }) {
        word
    } else {
        word.lowercase().replaceFirstChar(Char::uppercase)
    }
}
