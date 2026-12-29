package au.buzzmoody.overhead

import java.time.Duration
import java.time.Instant

data class Settings(
    val on: Boolean = false,
    val lowKm: Int = 10,
    val highKm: Int = 30,
    val nightLowCommercial: Boolean = true,
    val nightMilitary: Boolean = true,
    val nightPolice: Boolean = true,
) {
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

data class Sighting(val plane: Plane, val distanceKm: Double, val bearing: Double)

/** Picks the planes to alert for, once each time they come past. */
class Spotter {
    private val lastSeen = mutableMapOf<String, Instant>()

    fun pick(planes: List<Plane>, from: Position, settings: Settings, now: Instant): List<Sighting> {
        lastSeen.values.removeIf { it < now - FORGET_AFTER }
        val daytime = isDaytime(now, from)
        return planes
            .map { Sighting(it, distanceKm(from, it.position), bearing(from, it.position)) }
            .filter { settings.allows(it.plane, it.distanceKm, daytime) }
            // Always put, so a plane that circles for an hour still only alerts once.
            .filter { lastSeen.put(it.plane.hex, now) == null }
            .sortedBy { it.distanceKm }
    }

    companion object {
        val FORGET_AFTER: Duration = Duration.ofMinutes(30)
    }
}
