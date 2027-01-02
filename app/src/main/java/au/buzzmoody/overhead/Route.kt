package au.buzzmoody.overhead

import kotlin.math.abs

data class Airport(
    val code: String,
    val place: String,
    val position: Position,
    /** The code on tickets, such as MEL. */
    val ticketCode: String? = null,
)

/** One flight, from one airport to the next. */
data class Leg(val from: Airport, val to: Airport) {
    fun flownKm(at: Position) = distanceKm(from.position, at)

    fun leftKm(at: Position) = distanceKm(at, to.position)

    /** From 0 to 1. */
    fun progress(at: Position): Float = (flownKm(at) / (flownKm(at) + leftKm(at)).coerceAtLeast(1.0)).toFloat()
}

/** The airline and file names use this form of a callsign, without any zeros at the start of the number: QFA001 is QFA1. */
fun flightNumber(callsign: String): String? {
    val (airline, number) = CALLSIGN.matchEntire(callsign)?.destructured ?: return null
    val trimmed = number.trimStart('0')
    return airline + if (trimmed.firstOrNull()?.isDigit() == true) trimmed else "0$trimmed"
}

private val CALLSIGN = Regex("([A-Z]{3})(\\d[A-Z0-9]{0,3})")

/**
 * Works out which leg of a route a plane is on. Gives null if it doesn't seem to be on any, as routes change and the
 * lists can be out of date.
 */
fun currentLeg(stops: List<Airport>, plane: Plane): Leg? = stops
    .zipWithNext(::Leg)
    .filter { it.from.code != it.to.code && it.suits(plane) }
    // On a trip there and back, both legs suit the position, so go by which way it's heading.
    .minByOrNull { leg -> plane.track?.let { turn(it, bearing(plane.position, leg.to.position)) } ?: 0.0 }

private fun Leg.suits(plane: Plane): Boolean {
    val direct = distanceKm(from.position, to.position)
    val flown = distanceKm(from.position, plane.position)
    val left = distanceKm(plane.position, to.position)
    if (flown + left - direct > maxOf(MOST_DETOUR_KM, direct * MOST_DETOUR_SHARE)) return false
    // Planes turn every which way near an airport, but not in between.
    if (plane.track == null || minOf(flown, left) < NEAR_AIRPORT_KM) return true
    return turn(plane.track, bearing(plane.position, to.position)) < 90
}

/** Degrees between two directions, from 0 to 180. */
private fun turn(a: Double, b: Double): Double = 180 - abs(abs(a - b) % 360 - 180)

private const val MOST_DETOUR_KM = 80.0
private const val MOST_DETOUR_SHARE = 0.15
private const val NEAR_AIRPORT_KM = 80.0

/** The rows of a CSV file, by column name. */
internal fun parseCsv(text: String): Sequence<Map<String, String>> {
    val lines = text.removePrefix("\uFEFF").lineSequence().filter(String::isNotBlank)
    val names = lines.firstOrNull()?.let(::splitCsv) ?: return emptySequence()
    return lines.drop(1).map { names.zip(splitCsv(it)).toMap() }
}

private fun splitCsv(line: String): List<String> {
    val fields = mutableListOf(StringBuilder())
    var quoted = false
    for ((i, c) in line.withIndex()) {
        when {
            // Two quotes together, inside quotes, are one that's part of the text.
            c == '"' -> {
                if (!quoted && i > 0 && line[i - 1] == '"') fields.last().append('"')
                quoted = !quoted
            }
            c == ',' && !quoted -> fields.add(StringBuilder())
            else -> fields.last().append(c)
        }
    }
    return fields.map(StringBuilder::toString)
}
