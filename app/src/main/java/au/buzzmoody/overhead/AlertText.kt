package au.buzzmoody.overhead

import java.util.Locale
import kotlin.math.roundToInt

private const val KM_PER_NAUTICAL_MILE = 1.852

/** The words of an alert. Plain text, with the most useful parts first, so that it also reads well on a watch. */
data class AlertText(val title: String, val short: String, val full: String)

fun Sighting.toText(): AlertText {
    val name = plane.name
    val label = when (plane.kind) {
        Kind.MILITARY -> "Military: "
        Kind.POLICE -> "Police: "
        else -> ""
    }.takeIf { plane.type != null }.orEmpty()

    val destination = leg?.let { " to ${it.to.place}" }.orEmpty()
    val away = if (distanceKm < 1) "under 1 km" else "${distanceKm.roundToInt()} km"
    val up = degreesUp?.let { " ${it.roundToInt()}° up," }.orEmpty()
    val look = "Look ${compass(bearing)},$up $away away"

    val altitude = plane.height
    val speed = plane.speedKnots?.let { "${(it * KM_PER_NAUTICAL_MILE).roundToInt()} km/h" }
    val climb = plane.climbFtPerMin?.let {
        when {
            it > 300 -> "climbing"
            it < -300 -> "descending"
            else -> null
        }
    }
    val height = listOfNotNull(altitude, climb).joinToString(" and ").ifEmpty { null }
    val movement = sentence(height, speed)
    val course = sentence(leg?.let { "from ${it.from.place}" }, plane.track?.let { "heading ${compass(it)}" })
    // Small planes use their registration as their callsign, often without the start: VH-EXV is EXV.
    val callsign = plane.callsign?.takeUnless { plane.registration?.replace("-", "")?.endsWith(it) == true }
    val identity = sentence(callsign, plane.registration, plane.owner)
    // Android only shows the first two lines of these, and the watch can show more.
    val full = listOf(look, movement, course, identity).filter(String::isNotEmpty).joinToString("\n")
    // An alert that isn't opened out has one short line, so this is only what fits: "SW" instead of "south-west".
    val direction = compass(bearing).let { if ('-' in it) compassLetters(bearing) else it }
    val short = listOfNotNull(sentence("$direction,$up $away"), altitude).joinToString(". ")

    return AlertText(label + name + destination, short, full)
}

val Plane.name: String
    get() = type ?: when (kind) {
        Kind.MILITARY -> "Military aircraft"
        Kind.POLICE -> "Police aircraft"
        else -> "Aircraft"
    }

private val Plane.height get() = altitudeFt?.let { String.format(Locale.ENGLISH, "%,d ft", it) }

/** For the app's list, such as "NE · 3° up · 1,600 ft". */
val Sighting.whereToLook: String
    get() = listOfNotNull(compassLetters(bearing), degreesUp?.let { "${it.roundToInt()}° up" }, plane.height)
        .joinToString(" · ")

val Sighting.away: String get() = if (distanceKm < 1) "<1 km" else "${distanceKm.roundToInt()} km"

private fun sentence(vararg parts: String?) =
    parts.filterNotNull().joinToString(", ").replaceFirstChar(Char::uppercase)

/** The plane's page on ADS-B Exchange. */
val Plane.link get() = "https://globe.adsbexchange.com/?icao=$hex"
