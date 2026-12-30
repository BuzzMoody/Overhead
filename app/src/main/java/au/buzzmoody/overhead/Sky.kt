package au.buzzmoody.overhead

import java.time.Instant
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class Position(val lat: Double, val lon: Double)

private const val EARTH_KM = 6371.0

fun distanceKm(from: Position, to: Position): Double {
    val dLat = Math.toRadians(to.lat - from.lat)
    val dLon = Math.toRadians(to.lon - from.lon)
    val a = sin(dLat / 2).squared() +
        cos(Math.toRadians(from.lat)) * cos(Math.toRadians(to.lat)) * sin(dLon / 2).squared()
    return 2 * EARTH_KM * asin(sqrt(a))
}

/** Degrees clockwise from north. */
fun bearing(from: Position, to: Position): Double {
    val lat1 = Math.toRadians(from.lat)
    val lat2 = Math.toRadians(to.lat)
    val dLon = Math.toRadians(to.lon - from.lon)
    val degrees = Math.toDegrees(
        atan2(sin(dLon) * cos(lat2), cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)),
    )
    return (degrees + 360) % 360
}

private val COMPASS =
    listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")

fun compass(degrees: Double): String = COMPASS[(degrees / 45).roundToInt().mod(8)]

/** Such as NE. */
fun compassLetters(degrees: Double): String = compass(degrees).split("-").joinToString("") { it.take(1) }.uppercase()

/** Whether any of the sun is above the horizon. Good to about a minute. */
fun isDaytime(at: Instant, where: Position): Boolean = sunAltitude(at, where) > -0.833

/** Degrees above the horizon, from the Astronomical Almanac's low-precision formula. */
internal fun sunAltitude(at: Instant, where: Position): Double {
    val days = at.epochSecond / 86_400.0 - 10_957.5 // Since midday on 1 January 2000
    val anomaly = Math.toRadians(357.528 + 0.9856003 * days)
    val longitude = Math.toRadians(280.460 + 0.9856474 * days + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
    val tilt = Math.toRadians(23.439 - 0.0000004 * days)
    val declination = asin(sin(tilt) * sin(longitude))
    val rightAscension = atan2(cos(tilt) * sin(longitude), cos(longitude))
    val siderealTime = Math.toRadians(280.46062 + 360.98564737 * days + where.lon)
    val lat = Math.toRadians(where.lat)
    return Math.toDegrees(
        asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(siderealTime - rightAscension)),
    )
}

private fun Double.squared() = this * this
