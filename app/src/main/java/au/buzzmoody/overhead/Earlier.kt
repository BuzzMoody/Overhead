package au.buzzmoody.overhead

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.Normalizer
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** An alert that was sent, with what it said. */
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

/** Which past alerts to list. All of them, if it's empty. */
data class Search(val words: String = "", val types: Set<AircraftType> = emptySet()) {
    val isEmpty get() = words.isBlank() && types.isEmpty()

    /** Any of the types will do, but every word has to be somewhere. Hyphens and accents don't matter, so VHVXU finds VH-VXU. */
    fun finds(alert: PastAlert): Boolean {
        if (types.isNotEmpty() && types.none { it in alert.types }) return false
        val about = (listOfNotNull(alert.name, alert.registration, alert.destination) + alert.types.map { it.label }).map(::plain)
        return words.split(' ').map(::plain).all { word -> about.any { word in it } }
    }

    private fun plain(words: String) =
        Normalizer.normalize(words, Normalizer.Form.NFD).filter(Char::isLetterOrDigit).lowercase(Locale.ROOT)
}

/** Such as "9 min ago". */
fun ago(at: Instant, now: Instant): String {
    val minutes = Duration.between(at, now).toMinutes()
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        else -> "${minutes / 60} h ago"
    }
}

/** The ones from the last [hours]. Any that are still [inRange] are left out, as the app already lists those. */
fun List<PastAlert>.earlier(hours: Int, inRange: List<Sighting>, now: Instant): List<PastAlert> {
    val here = inRange.map { it.plane.hex }.toMutableSet()
    // Only the newest for each, as it may have come past before too.
    return filterNot { here.remove(it.hex) }.filter { it.at > now - Duration.ofHours(hours.toLong()) }
}

/** Newest first, under "Today" and "Yesterday". */
fun List<PastAlert>.byDay(now: Instant, zone: ZoneId = ZoneId.systemDefault()): Map<String, List<PastAlert>> {
    val today = LocalDate.ofInstant(now, zone)
    return groupBy { if (LocalDate.ofInstant(it.at, zone) < today) "Yesterday" else "Today" }
}

/** Keeps the alerts from the last day in a file, and lets the screen follow them. */
class PastAlerts(private val file: File, now: Instant = Instant.now()) {
    private val state = MutableStateFlow(read().since(now))

    /** Newest first. */
    val all: StateFlow<List<PastAlert>> = state

    suspend fun add(alert: PastAlert) {
        state.update { (listOf(alert) + it).since(alert.at) }
        save()
    }

    suspend fun forgetOld(now: Instant) {
        val before = state.value
        state.update { it.since(now) }
        if (state.value.size < before.size) save()
    }

    private fun List<PastAlert>.since(now: Instant) = filter { it.at > now - KEEP_FOR }

    private fun read(): List<PastAlert> = try {
        if (file.exists()) parse(file.readText()) else emptyList()
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read past alerts", e)
        emptyList()
    } catch (e: JSONException) {
        Log.w(TAG, "Couldn't read past alerts", e)
        emptyList()
    }

    private suspend fun save() = withContext(Dispatchers.IO) { write() }

    @Synchronized
    private fun write() {
        try {
            // So that the old one is still whole if this is stopped halfway.
            val new = File(file.path + ".new")
            new.writeText(JSONArray(state.value.map(::write)).toString())
            if (!new.renameTo(file)) throw IOException("Couldn't replace $file")
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save past alerts", e)
        }
    }

    private fun write(alert: PastAlert) = JSONObject()
        .put("at", alert.at.epochSecond)
        .put("hex", alert.hex)
        .put("shape", alert.shape.name)
        .put("kind", alert.kind.name)
        .put("name", alert.name)
        // Left out if they're null.
        .put("reg", alert.registration)
        .put("to", alert.destination)
        .put("ft", alert.altitudeFt)
        .put("look", alert.direction)
        .put("km", alert.km)
        .put("lat", alert.around.lat)
        .put("lon", alert.around.lon)
        .put("call", alert.callsign)
        .put("owner", alert.owner)
        .put("type", alert.typeCode)
        .put("built", alert.built)
        .put("knots", alert.speedKnots)
        .put("climb", alert.climbFtPerMin)
        .put("track", alert.track)

    private fun parse(json: String): List<PastAlert> {
        val list = JSONArray(json)
        return (0 until list.length()).map { list.getJSONObject(it) }.map {
            PastAlert(
                at = Instant.ofEpochSecond(it.getLong("at")),
                hex = it.getString("hex"),
                shape = Shape.entries.find { shape -> shape.name == it.getString("shape") } ?: Shape.AIRLINER,
                kind = Kind.entries.find { kind -> kind.name == it.optString("kind") } ?: Kind.OTHER,
                name = it.getString("name"),
                registration = if (it.has("reg")) it.getString("reg") else null,
                destination = if (it.has("to")) it.getString("to") else null,
                altitudeFt = if (it.has("ft")) it.getInt("ft") else null,
                direction = it.getString("look"),
                km = it.getInt("km"),
                around = Position(it.getDouble("lat"), it.getDouble("lon")),
                callsign = if (it.has("call")) it.getString("call") else null,
                owner = if (it.has("owner")) it.getString("owner") else null,
                typeCode = if (it.has("type")) it.getString("type") else null,
                built = if (it.has("built")) it.getInt("built") else null,
                speedKnots = if (it.has("knots")) it.getDouble("knots") else null,
                climbFtPerMin = if (it.has("climb")) it.getInt("climb") else null,
                track = if (it.has("track")) it.getDouble("track") else null,
            )
        }
    }

    companion object {
        private const val TAG = "Overhead"
        private val KEEP_FOR = Duration.ofHours(24)
        @Volatile private var instance: PastAlerts? = null

        /** Not in the phone's backups, as it's only good for a day. */
        fun of(context: Context): PastAlerts = instance ?: synchronized(this) {
            instance ?: PastAlerts(File(context.noBackupFilesDir, "alerts.json")).also { instance = it }
        }
    }
}

/** The time, for as long as the screen follows it. */
class Ticker {
    fun times(): Flow<Instant> = flow {
        while (true) {
            emit(Instant.now())
            delay(15.seconds)
        }
    }
}
