package au.buzzmoody.overhead

import androidx.compose.runtime.Immutable
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** An alert that was sent, with what it said. */
@Immutable
data class PastAlert(
    val at: Instant,
    val hex: String,
    val shape: Shape,
    /** [Kind.OTHER] for alerts that were saved before this was. */
    val kind: Kind,
    val name: String,
    /** Also null for alerts that were saved before this was. */
    val registration: String?,
    val destination: String?,
    val altitudeFt: Int?,
    /** Which way to look, such as NE. */
    val direction: String,
    val km: Int,
    /** Where the aircraft was, within about 10 km. Any closer, and it would give away where you were. */
    val around: Position,
    // The rest is for its details. It isn't always known, and was never saved by older versions.
    val callsign: String? = null,
    val owner: String? = null,
    val typeCode: String? = null,
    val built: Int? = null,
    val speedKnots: Double? = null,
    val climbFtPerMin: Int? = null,
    val track: Double? = null,
) {
    /** Tells it apart from the aircraft's other alerts. */
    val id: String get() = "$hex ${at.epochSecond}"

    /** Where it was at the time, on ADS-B Exchange, which goes by the date in UTC and doesn't find the place by itself. */
    val link: String
        get() = "https://globe.adsbexchange.com/?icao=$hex&lat=${around.lat}&lon=${around.lon}&zoom=10" +
            "&showTrace=${LocalDate.ofInstant(at, ZoneOffset.UTC)}&timestamp=${at.epochSecond}"

    /** What it's found under. */
    val types: Set<AircraftType>
        get() = setOfNotNull(
            when (shape) {
                Shape.AIRLINER -> AircraftType.AIRLINER
                Shape.LIGHT_PLANE -> AircraftType.LIGHT_PLANE
                Shape.HELICOPTER -> AircraftType.HELICOPTER
                Shape.MILITARY -> AircraftType.MILITARY
            },
            AircraftType.MILITARY.takeIf { kind == Kind.MILITARY },
            AircraftType.POLICE.takeIf { kind == Kind.POLICE },
        )

    /** The one of its [types] that says most about it. */
    val mainType: AircraftType get() = types.maxBy { if (it > AircraftType.HELICOPTER) it.ordinal else 0 }

    /** Such as "To Perth · 14,325 ft · W, 12 km". If there's little room, where to look is left out first. */
    fun details(short: Boolean = false): String {
        val look = "$direction, ${if (km < 1) "<1" else km} km"
        return listOfNotNull(destination?.let { "To $it" }, altitudeFt?.let(::feet), look.takeUnless { short && destination != null })
            .joinToString(" · ")
    }

    companion object {
        fun of(sighting: Sighting, at: Instant) = PastAlert(
            at = at,
            hex = sighting.plane.hex,
            shape = sighting.plane.shape,
            kind = sighting.plane.kind,
            name = sighting.plane.title,
            registration = sighting.plane.registration,
            destination = sighting.leg?.to?.place,
            altitudeFt = sighting.plane.altitudeFt,
            direction = compassLetters(sighting.bearing),
            km = if (sighting.distanceKm < 1) 0 else sighting.distanceKm.roundToInt(),
            around = sighting.plane.position.let { Position(it.lat.toTenths(), it.lon.toTenths()) },
            callsign = sighting.plane.callsign,
            owner = sighting.plane.owner,
            typeCode = sighting.plane.typeCode,
            built = sighting.plane.built,
            speedKnots = sighting.plane.speedKnots,
            climbFtPerMin = sighting.plane.climbFtPerMin,
            track = sighting.plane.track,
        )

        private fun Double.toTenths() = (this * 10).roundToInt() / 10.0
    }
}

/** What to look for in the list. An aircraft can be more than one of these, such as a police helicopter. */
enum class AircraftType(val label: String) {
    AIRLINER("Airliners"),
    LIGHT_PLANE("Light planes"),
    HELICOPTER("Helicopters"),
    MILITARY("Military"),
    POLICE("Police"),
}

/** Which past alerts to list, from any day. All of them, if it's empty. */
data class Search(val words: String = "", val types: Set<AircraftType> = emptySet()) {
    val isEmpty get() = words.isBlank() && types.isEmpty()

    /** Each of these has to be somewhere in what [about] gives. */
    val plainWords: List<String> get() = words.split(' ').map(::plain).filter(String::isNotEmpty)

    companion object {
        /** What the words of a search are looked for in. Hyphens and accents don't matter, so VHVXU finds VH-VXU. */
        fun about(alert: PastAlert): String =
            (listOfNotNull(alert.name, alert.registration, alert.destination) + alert.types.map { it.label }).joinToString(" ", transform = ::plain)

        fun plain(words: String) =
            Normalizer.normalize(words, Normalizer.Form.NFD).filter(Char::isLetterOrDigit).lowercase(Locale.ROOT)
    }
}

/** An alert, and how many [times] there has been one for the same aircraft, with this one. */
@Immutable
data class Visit(val alert: PastAlert, val times: Int)

/** Such as "9 min ago". */
fun ago(at: Instant, now: Instant): String {
    val minutes = Duration.between(at, now).toMinutes()
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < A_DAY -> "${minutes / 60} h ago"
        minutes < 2 * A_DAY -> "1 day ago"
        else -> "${minutes / A_DAY} days ago"
    }
}

private const val A_DAY = 24 * 60

/**
 * The alerts for aircraft that are still [inRange], which the app already lists. Only from this time past, not ones from
 * when they've been here before. None alerts twice in that long.
 */
fun List<Visit>.stillHere(inRange: List<Sighting>, now: Instant): Set<String> {
    val here = inRange.map { it.plane.hex }.toSet()
    return map { it.alert }.filter { it.hex in here && it.at > now - Spotter.FORGET_AFTER }.map { it.id }.toSet()
}

/** Such as "Today", "Yesterday" or "Wed 30 Dec". */
fun dayOf(at: Instant, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String = LocalDate.ofInstant(at, zone).named(today)

fun LocalDate.named(today: LocalDate): String = when {
    // Also if the clock has been put back.
    this >= today -> "Today"
    this == today.minusDays(1) -> "Yesterday"
    else -> written("EEE d MMM", today)
}

/** With the year, unless it's this one. */
private fun LocalDate.written(pattern: String, today: LocalDate): String =
    format(DateTimeFormatter.ofPattern(if (year == today.year) pattern else "$pattern yyyy", Locale.ENGLISH))

/** Newest first, under the day that they were on. */
fun List<Visit>.byDay(today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Map<String, List<Visit>> =
    groupBy { dayOf(it.alert.at, today, zone) }

/** What's picked in the list of past alerts. */
data class Look(
    /** Null for today, also once it's tomorrow. */
    val day: LocalDate? = null,
    val types: Set<AircraftType> = emptySet(),
    /** Null unless it's looking for words, which it does on every day. */
    val words: String? = null,
    /** The hours that were tapped, so they're open if they'd be closed, or the other way around. */
    val tapped: Set<Int> = emptySet(),
) {
    fun on(day: LocalDate, today: LocalDate) = copy(day = day.takeIf { it < today }, tapped = emptySet())

    fun tap(hour: Int) = copy(tapped = if (hour in tapped) tapped - hour else tapped + hour)

    fun tap(type: AircraftType) = copy(types = if (type in types) types - type else types + type, tapped = emptySet())
}

/** The alerts from one hour of a day, such as from 6 pm. */
class Hour(val hour: Int, val visits: List<Visit>) {
    /** How many there are of each type, with each alert only under the one that says most about it. */
    val types: List<Pair<AircraftType, Int>> =
        visits.groupingBy { it.alert.mainType }.eachCount().toList().sortedBy { it.first }
}

/** Newest first. With only a few, they don't need hours, and there are none. */
fun List<Visit>.byHour(zone: ZoneId = ZoneId.systemDefault()): List<Hour> =
    if (size <= A_FEW) emptyList() else groupBy { it.alert.at.atZone(zone).hour }.map { (hour, visits) -> Hour(hour, visits) }

private const val A_FEW = 12

/** The latest hours are open, until there are enough aircraft in them. This is the first of those. */
fun List<Hour>.openFrom(): Int? {
    var visits = 0
    return firstOrNull { hour ->
        visits += hour.visits.size
        visits >= ENOUGH
    }?.hour ?: lastOrNull()?.hour
}

private const val ENOUGH = 5

/** The time, for as long as the screen follows it. */
class Ticker {
    fun times(): Flow<Instant> = flow {
        while (true) {
            emit(Instant.now())
            delay(15.seconds)
        }
    }
}
