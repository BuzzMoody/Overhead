package au.buzzmoody.overhead

import java.util.Locale
import kotlin.math.roundToInt

private const val KM_PER_NAUTICAL_MILE = 1.852

/** From knots, such as "685 km/h". */
fun kmh(knots: Double): String = "${(knots * KM_PER_NAUTICAL_MILE).roundToInt()} km/h"

/** The words of an alert. Plain text, with the most useful parts first, so that it also reads well on a watch. */
data class AlertText(val title: String, val short: String, val full: String)

fun Sighting.toText(): AlertText {
    val destination = leg?.let { " to ${it.to.place}" }.orEmpty()
    val away = if (distanceKm < 1) "under 1 km" else "${distanceKm.roundToInt()} km"
    val up = degreesUp?.let { " ${it.roundToInt()}° up," }.orEmpty()
    val look = "Look ${compass(bearing)},$up $away away"

    val altitude = plane.height
    val speed = plane.speedKnots?.let(::kmh)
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
    val callsign = plane.callsign.takeUnless { plane.usesRegistration }
    val identity = sentence(callsign, plane.registration, plane.owner)
    // Android only shows the first two lines of these, and the watch can show more.
    val full = listOf(look, movement, course, identity).filter(String::isNotEmpty).joinToString("\n")
    // An alert that isn't opened out has one short line, so this is only what fits: "SW" instead of "south-west".
    val direction = compass(bearing).let { if ('-' in it) compassLetters(bearing) else it }
    val short = listOfNotNull(sentence("$direction,$up $away"), altitude).joinToString(". ")

    return AlertText(plane.title + destination, short, full)
}

val Plane.name: String
    get() = type ?: when (kind) {
        Kind.MILITARY -> "Military aircraft"
        Kind.POLICE -> "Police aircraft"
        else -> "Aircraft"
    }

/** With what kind it is, if its name doesn't already say. */
val Plane.title: String
    get() = when {
        type == null -> ""
        kind == Kind.MILITARY -> "Military: "
        kind == Kind.POLICE -> "Police: "
        else -> ""
    } + name

/** Small planes use their registration as their callsign, often without the start: VH-EXV is EXV. */
val Plane.usesRegistration: Boolean
    get() = callsign != null && registration?.replace("-", "")?.endsWith(callsign) == true

private val Plane.height get() = altitudeFt?.let(::feet)

/** Such as "14,325 ft". */
fun feet(height: Int): String = String.format(Locale.ENGLISH, "%,d ft", height)

/** For the app's list, such as "NE · 3° up · 1,600 ft". */
val Sighting.whereToLook: String
    get() = listOfNotNull(compassLetters(bearing), degreesUp?.let { "${it.roundToInt()}° up" }, plane.height)
        .joinToString(" · ")

val Sighting.away: String get() = if (distanceKm < 1) "<1 km" else "${distanceKm.roundToInt()} km"

private fun sentence(vararg parts: String?) =
    parts.filterNotNull().joinToString(", ").replaceFirstChar(Char::uppercase)

/** The plane's page on ADS-B Exchange. */
val Plane.link: String get() = "https://globe.adsbexchange.com/?icao=$hex"
