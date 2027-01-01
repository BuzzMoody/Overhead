package au.buzzmoody.overhead

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import kotlin.math.atan2

/** What to draw behind the planes. */
enum class MapKind { STREETS, SATELLITE }

/** What an alert sounds like, or a quick vibration with no sound. */
enum class AlertSound { GLASS, CABIN_CHIME, VIBRATE }

data class Settings(
    val on: Boolean = false,
    /** It was turned off with Pause, so the notification stays to turn it on again. Never true while it's [on]. */
    val paused: Boolean = false,
    /** As far as the slider was last set, which can be further than the limit. Everything else goes by [lowKm]. */
    val chosenLowKm: Int = NORMAL_LOW_KM,
    /** The same for [highKm]. 0 when they're off. */
    val chosenHighKm: Int = NORMAL_HIGH_KM,
    /** Raises both limits. */
    val extended: Boolean = false,
    val nightLowCommercial: Boolean = true,
    val nightMilitary: Boolean = true,
    val nightPolice: Boolean = true,
    val map: MapKind = MapKind.STREETS,
    val sound: AlertSound = AlertSound.GLASS,
    /** How far back the list of past alerts goes. */
    val earlierHours: Int = 24,
) {
    val mostLowKm get() = if (extended) EXTENDED_LOW_KM else NORMAL_LOW_KM
    val mostHighKm get() = if (extended) EXTENDED_HIGH_KM else NORMAL_HIGH_KM

    val lowKm get() = minOf(chosenLowKm, mostLowKm)

    /** 0 when they're off. */
    val highKm get() = minOf(chosenHighKm, mostHighKm)

    val furthestKm get() = maxOf(lowKm, highKm)

    val alertsAtNight get() = nightLowCommercial || nightMilitary || nightPolice

    fun rangeKm(plane: Plane) = if (plane.isLow) lowKm else highKm

    fun reaches(sighting: Sighting) = sighting.distanceKm <= rangeKm(sighting.plane)

    fun allows(plane: Plane, distanceKm: Double, daytime: Boolean): Boolean {
        if (distanceKm > rangeKm(plane)) return false
        return daytime || when (plane.kind) {
            Kind.MILITARY -> nightMilitary
            Kind.POLICE -> nightPolice
            Kind.COMMERCIAL -> nightLowCommercial && plane.isLow
            Kind.OTHER -> false
        }
    }

    companion object {
        const val NORMAL_LOW_KM = 10
        const val NORMAL_HIGH_KM = 20
        const val EXTENDED_LOW_KM = 20
        const val EXTENDED_HIGH_KM = 40
    }
}

/** The sky at the last check, including planes that are too far away to alert for. */
data class Nearby(val here: Position, val planes: List<Sighting>, val checked: LocalTime) {
    /** The planes that are close enough to alert for, whether or not they did, with the closest first. */
    fun inRange(settings: Settings): List<Sighting> = planes.filter(settings::reaches).sortedBy { it.distanceKm }
}

data class Sighting(
    val plane: Plane,
    /** Where you are. */
    val from: Position,
    /** Where the plane has been, oldest first. */
    val trail: List<Position> = emptyList(),
    val leg: Leg? = null,
) {
    val distanceKm = distanceKm(from, plane.position)
    val bearing = bearing(from, plane.position)

    /** How far above the horizon to look. Null if it doesn't send its altitude. */
    val degreesUp = plane.altitudeFt?.let { Math.toDegrees(atan2(it * METRES_PER_FOOT, distanceKm * 1000)) }

    /** Whether a house or a tree is likely to be in the way. */
    val isNearHorizon get() = degreesUp != null && degreesUp < CLEAR_OF_HORIZON

    private companion object {
        const val METRES_PER_FOOT = 0.3048
        const val CLEAR_OF_HORIZON = 2.0
    }
}

/** Picks the planes to alert for, once each time they come past, and says when they've gone. */
class Spotter {
    private val lastSeen = mutableMapOf<String, Instant>()
    private val trails = mutableMapOf<String, MutableList<Seen>>()

    private val alerted = mutableMapOf<String, Alerted>()
    private val gone = mutableSetOf<String>()

    /** A plane that has an alert, and when it was last in range. */
    private class Alerted(plane: Plane, var inRange: Instant) {
        private var low = plane.isLow
        private var high = !plane.isLow

        /**
         * How close it has to stay. One that was high could still be on its way here to land. It only alerts once, so
         * clearing it when it gets low would mean that it flies over with nothing to say so.
         */
        fun withinKm(plane: Plane, settings: Settings): Int {
            if (plane.isLow) low = true else high = true
            return maxOf(if (low) settings.lowKm else 0, if (high) settings.highKm else 0)
        }
    }

    private class Seen(val position: Position, val at: Instant)

    fun pick(planes: List<Plane>, from: Position, settings: Settings, now: Instant): List<Sighting> {
        lastSeen.values.removeIf { it < now - FORGET_AFTER }
        val daytime = isDaytime(now, from)
        val sightings = follow(planes, from)
        remember(planes, now)
        for (sighting in sightings) {
            val hex = sighting.plane.hex
            val alert = alerted[hex] ?: continue
            // A little further than for a new alert, so that one near the edge doesn't vanish as soon as it's shown.
            if (sighting.distanceKm <= alert.withinKm(sighting.plane, settings) * STAYS_UNTIL) {
                alert.inRange = now
            } else {
                alerted -= hex
                gone += hex
            }
        }
        return sightings
            .filter { settings.allows(it.plane, it.distanceKm, daytime) }
            // Not marked as seen, so it alerts at a later check if it gets higher. One that has already alerted stays seen.
            .filter { it.plane.hex in lastSeen || !it.isNearHorizon }
            // Always put, so a plane that circles for an hour still only alerts once.
            .filter { lastSeen.put(it.plane.hex, now) == null }
            .onEach {
                alerted[it.plane.hex] = Alerted(it.plane, now)
                gone -= it.plane.hex
            }
            .sortedBy { it.distanceKm }
    }

    /** The planes with where they've been, for the app's map. */
    fun follow(planes: List<Plane>, from: Position): List<Sighting> =
        planes.map { Sighting(it, from, trails[it.hex].orEmpty().map(Seen::position)) }

    /**
     * The planes whose alerts are out of date, once each. That's any that have flown out of range, or haven't been seen
     * for a few minutes, such as after landing or when there's no connection.
     */
    fun takeGone(now: Instant): Set<String> {
        val lost = alerted.filterValues { it.inRange < now - LOST_AFTER }.keys.toSet()
        alerted -= lost
        return (gone + lost).also { gone.clear() }
    }

    /** Only where the planes are, for the app's map. [pick] does this too. */
    fun remember(planes: List<Plane>, now: Instant) {
        // After a gap, the line between the two points could be nothing like where it went.
        trails.values.removeIf { it.last().at < now - LONGEST_GAP }
        // By time, as checks are closer together while the app is open.
        for (trail in trails.values) trail.removeIf { it.at <= now - LONGEST_TRAIL }
        for (plane in planes) trails.getOrPut(plane.hex) { mutableListOf() } += Seen(plane.position, now)
    }

    companion object {
        val FORGET_AFTER: Duration = Duration.ofMinutes(30)
        private val LONGEST_GAP = Duration.ofMinutes(5)
        private val LONGEST_TRAIL = Duration.ofMinutes(15)
        private const val STAYS_UNTIL = 1.2
        private val LOST_AFTER = Duration.ofMinutes(3)
    }
}
