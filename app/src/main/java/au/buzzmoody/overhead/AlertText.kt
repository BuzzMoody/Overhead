package au.buzzmoody.overhead

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.roundToInt

private const val KM_PER_NAUTICAL_MILE = 1.852
private const val METRES_PER_FOOT = 0.3048

/** The words of an alert. Plain text, with the most useful parts first, so that it also reads well on a watch. */
data class AlertText(val title: String, val short: String, val full: String)

fun Sighting.toText(): AlertText {
    val name = plane.type ?: when (plane.kind) {
        Kind.MILITARY -> "Military aircraft"
        Kind.POLICE -> "Police aircraft"
        else -> "Aircraft"
    }
    val label = when (plane.kind) {
        Kind.MILITARY -> "Military: "
        Kind.POLICE -> "Police: "
        else -> ""
    }.takeIf { plane.type != null }.orEmpty()

    val destination = leg?.let { " to ${it.to.place}" }.orEmpty()
    val altitude = plane.altitudeFt?.let { String.format(Locale.ENGLISH, "%,d ft", it) }
    val speed = plane.speedKnots?.let { "${(it * KM_PER_NAUTICAL_MILE).roundToInt()} km/h" }
    val distance = if (distanceKm < 1) "under 1 km" else "${distanceKm.roundToInt()} km"
    val short = listOfNotNull(altitude, speed, "$distance ${compass(bearing)}").joinToString(" · ")

    val look = plane.altitudeFt?.let {
        val angle = Math.toDegrees(atan2(it * METRES_PER_FOOT, distanceKm * 1000)).roundToInt()
        "Look ${compass(bearing)}, about $angle° up"
    } ?: "Look ${compass(bearing)}"
    val heading = plane.track?.let { "heading ${compass(it)}" }
    val climb = plane.climbFtPerMin?.let {
        when {
            it > 300 -> "climbing"
            it < -300 -> "descending"
            else -> null
        }
    }
    val movement = listOfNotNull(climb, heading).joinToString(", ").replaceFirstChar(Char::uppercase)
    // Small planes use their registration as their callsign, often without the start: VH-EXV is EXV.
    val callsign = plane.callsign?.takeUnless { plane.registration?.replace("-", "")?.endsWith(it) == true }
    val identity = listOfNotNull(callsign, plane.registration, plane.owner).joinToString(" · ")
    val route = leg?.let { "From ${it.from.place}" }.orEmpty()
    val full = listOf(short, look, movement, route, identity).filter(String::isNotEmpty).joinToString("\n")

    return AlertText(label + name + destination, short, full)
}

/** The plane's page on ADS-B Exchange. */
val Plane.link get() = "https://globe.adsbexchange.com/?icao=$hex"
