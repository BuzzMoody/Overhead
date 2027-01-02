package au.buzzmoody.overhead

import java.time.Instant
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/** A plane to show everything about: one that's near you, or one that an alert was for. */
class Details private constructor(
    val sighting: Sighting?,
    val alert: PastAlert?,
    /** Whether the [sighting] is from the last check. */
    val current: Boolean,
) {
    /** One that's near you, or that was until a moment ago. */
    constructor(sighting: Sighting, current: Boolean) : this(sighting, null, current)

    constructor(alert: PastAlert) : this(null, alert, current = false)

    val hex: String = sighting?.plane?.hex ?: alert!!.hex
    val name: String = sighting?.plane?.title ?: alert!!.name
    val callsign: String? = if (alert != null) alert.callsign else sighting?.plane?.callsign
    val link: String = sighting?.plane?.link ?: alert!!.link

    /** As much as is known about it without asking, such as to find its route. */
    val plane: Plane = sighting?.plane ?: alert!!.run {
        Plane(
            hex = hex,
            position = around,
            callsign = callsign,
            registration = registration,
            owner = owner,
            altitudeFt = altitudeFt,
            climbFtPerMin = climbFtPerMin,
            speedKnots = speedKnots,
            track = track,
            typeCode = typeCode,
            built = built,
            military = alert.kind == Kind.MILITARY,
        )
    }
}

/** What's left of the alerts for this aircraft without the one that this is about, or the one for a plane that's here now. */
fun Details.others(visits: List<PastAlert>, now: Instant): List<PastAlert> =
    visits.filter { if (alert != null) it.id != alert.id else it.at <= now - Spotter.FORGET_AFTER }

/** Something to say about a plane. */
data class Fact(
    val label: String,
    val value: String,
    /** Smaller, under the [value]. */
    val note: String? = null,
    /** Gets a row to itself. */
    val wide: Boolean = false,
)

/** In rows of two. Any that would be alone in a row fills it. */
fun List<Fact>.inRows(): List<List<Fact>> = fold(emptyList()) { rows, fact ->
    val last = rows.lastOrNull()
    if (last != null && last.size == 1 && !last.single().wide && !fact.wide) {
        rows.dropLast(1) + listOf(last + fact)
    } else {
        rows + listOf(listOf(fact))
    }
}

/** What a plane that's near you is doing. */
fun Sighting.doing(): List<Fact> = listOf(
    Fact("Where to look", listOfNotNull(compassLetters(bearing), degreesUp?.let { "${it.roundToInt()}° up" }).joinToString(", "), "$away away"),
) + plane.doing()

/** What it was doing when its alert was sent. */
fun Details.alertSaid(): List<Fact> =
    listOf(Fact("Where it was", alert!!.direction, "${if (alert.km < 1) "<1" else alert.km} km away")) + plane.doing()

/** What a plane is doing, wherever it is. With [here], also how far it is from you. */
fun Plane.doing(here: Position?): List<Fact> = listOfNotNull(
    here?.let {
        Fact("Where it is", "${distanceKm(it, position).roundToInt()} km", "${compass(bearing(it, position))} of you".sentence())
    },
) + doing()

private fun Plane.doing(): List<Fact> = listOfNotNull(
    emergency?.let { Fact("Emergency", it, "Squawk $squawk", wide = true) },
    altitudeFt?.let { Fact("Altitude", feet(it), climb) },
    speedKnots?.let { Fact("Speed", kmh(it), sensibleMach?.let { mach -> "Mach %.2f".format(Locale.ENGLISH, mach) }) },
    track?.let { Fact("Heading", compass(it).sentence(), "${it.roundToInt() % 360}°") },
    setAltitudeFt?.let { Fact("Set altitude", feet(it), "What the pilots have chosen") },
    windKnots?.let { Fact("Wind up there", kmh(it), windFrom?.let { from -> "From the ${compass(from)}" }) },
    outsideC?.let { Fact("Outside", "${if (it < 0) "\u2212" else ""}${it.absoluteValue} °C") },
    squawk?.takeIf { emergency == null }?.let { Fact("Squawk", it, if (it == "1200") "Flying by sight" else "Its air traffic control code") },
)

/** Some old transponders send one that's far too high for how fast they're going. Mach 1 is about 1,100 km/h. */
private val Plane.sensibleMach: Double?
    get() = mach?.takeIf { it > 0 && speedKnots != null && speedKnots * 1.852 / it in 700.0..1_600.0 }

private val Plane.climb: String?
    get() = climbFtPerMin?.let {
        when {
            it > 300 -> "Climbing ${feet(it)} a minute"
            it < -300 -> "Descending ${feet(-it)} a minute"
            else -> "Level"
        }
    }

/** What its squawk says is wrong, if anything. */
internal val Plane.emergency: String?
    get() = when (squawk) {
        "7500" -> "Hijacking"
        "7600" -> "Radio failure"
        "7700" -> "General emergency"
        else -> null
    }

/** What has to be looked up. Null for anything that isn't known. */
data class Facts(val airline: String? = null, val owner: String? = null, val engines: String? = null, val country: String? = null)

/** Under its name, such as "Qantas · QFA771 · VH-VXU". Most small planes use their registration as their callsign. */
fun Plane.summary(facts: Facts): String =
    listOfNotNull(facts.airline, callsign.takeUnless { usesRegistration }, registration).joinToString(" · ")

/** What a plane is, whatever it's doing. */
fun Plane.identity(facts: Facts, year: Int): List<Fact> = listOfNotNull(
    callsign?.let { Fact(if (airline != null) "Flight" else "Callsign", it, facts.airline) },
    registration?.let { Fact("Registration", it, facts.country) },
    (owner ?: facts.owner)?.let { Fact("Owner", it, wide = true) },
    built?.let { Fact("Built", "$it", age(it, year)) },
    facts.engines?.let { Fact("Engines", it) },
    typeCode?.let { Fact("Type code", it) },
    Fact("Transponder", hex.uppercase(), "Its own address, in every signal"),
)

private fun age(built: Int, year: Int): String? = when (val years = year - built) {
    in Int.MIN_VALUE..-1 -> null
    0 -> "This year"
    1 -> "1 year old"
    else -> "$years years old"
}

/** Such as "1,204 km flown · 1,496 km to go, about 1 h 50 min". In a straight line, and at the speed it's going now. */
fun Leg.soFar(plane: Plane): String {
    val left = leftKm(plane.position)
    val kmPerMinute = (plane.speedKnots ?: 0.0) * 1.852 / 60
    val time = if (kmPerMinute < SLOWEST_TO_TIME) "" else ", about ${duration(left / kmPerMinute)}"
    return "${km(flownKm(plane.position))} flown · ${km(left)} to go$time"
}

/** About 180 km/h. Below that, it's on its way down, and the time would be far too long. */
private const val SLOWEST_TO_TIME = 3.0

private fun km(distance: Double) = "%,d km".format(Locale.ENGLISH, distance.roundToInt())

/** To the nearest 5 minutes, as it's only a guess. */
internal fun duration(minutes: Double): String {
    val rounded = (minutes / 5).roundToInt().coerceAtLeast(1) * 5
    val (hours, rest) = rounded / 60 to rounded % 60
    return listOfNotNull("$hours h".takeIf { hours > 0 }, "$rest min".takeIf { rest > 0 }).joinToString(" ")
}

private fun String.sentence() = replaceFirstChar(Char::uppercase)
