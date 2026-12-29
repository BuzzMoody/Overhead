package au.buzzmoody.overhead

import java.time.Duration
import java.time.Instant

/** What to draw behind the planes. */
enum class MapKind { STREETS, SATELLITE }

data class Settings(
    val on: Boolean = false,
    val lowKm: Int = 10,
    val highKm: Int = 30,
    val nightLowCommercial: Boolean = true,
    val nightMilitary: Boolean = true,
    val nightPolice: Boolean = true,
    val map: MapKind = MapKind.STREETS,
) {
    val furthestKm get() = maxOf(lowKm, highKm)

    val alertsAtNight get() = nightLowCommercial || nightMilitary || nightPolice

    fun allows(plane: Plane, distanceKm: Double, daytime: Boolean): Boolean {
        if (distanceKm > if (plane.isLow) lowKm else highKm) return false
        return daytime || when (plane.kind) {
            Kind.MILITARY -> nightMilitary
            Kind.POLICE -> nightPolice
            Kind.COMMERCIAL -> nightLowCommercial && plane.isLow
            Kind.OTHER -> false
        }
    }
}

/** The planes that are close enough to alert for, whether or not they did. */
data class Nearby(val here: Position, val planes: List<Plane>)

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
}

/** Picks the planes to alert for, once each time they come past. */
class Spotter {
    private val lastSeen = mutableMapOf<String, Instant>()
    private val trails = mutableMapOf<String, Trail>()

    private class Trail(var updated: Instant, val points: MutableList<Position> = mutableListOf())

    fun pick(planes: List<Plane>, from: Position, settings: Settings, now: Instant): List<Sighting> {
        lastSeen.values.removeIf { it < now - FORGET_AFTER }
        val daytime = isDaytime(now, from)
        val sightings = planes.map { Sighting(it, from, trails[it.hex]?.points.orEmpty().toList()) }
        follow(planes, now)
        return sightings
            .filter { settings.allows(it.plane, it.distanceKm, daytime) }
            // Always put, so a plane that circles for an hour still only alerts once.
            .filter { lastSeen.put(it.plane.hex, now) == null }
            .sortedBy { it.distanceKm }
    }

    private fun follow(planes: List<Plane>, now: Instant) {
        // After a gap, the line between the two points could be nothing like where it went.
        trails.values.removeIf { it.updated < now - LONGEST_GAP }
        for (plane in planes) {
            val trail = trails.getOrPut(plane.hex) { Trail(now) }
            trail.updated = now
            trail.points += plane.position
            if (trail.points.size > LONGEST_TRAIL) trail.points.removeAt(0)
        }
    }

    companion object {
        val FORGET_AFTER: Duration = Duration.ofMinutes(30)
        private val LONGEST_GAP = Duration.ofMinutes(5)
        private const val LONGEST_TRAIL = 15
    }
}
