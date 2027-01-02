package au.buzzmoody.overhead

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Keeps every alert on the phone, and lets the screen follow them. The database is in [folder]. */
class PastAlerts(context: Context, private val folder: File) :
    SQLiteOpenHelper(context, File(folder, "alerts.db").path, null, 1) {

    private val changed = MutableStateFlow(0)

    /** Goes up each time there's a new one. */
    val changes: StateFlow<Int> = changed

    /** What a [search] found: as many as were asked for, with the newest first. */
    class Found(
        val search: Search,
        val visits: List<Visit>,
        /** How many there are, with the ones that weren't asked for. */
        val matching: Int,
        /** How many there are without a search. */
        val all: Int,
        /** When the first of all of them was. */
        val since: Instant?,
    )

    /** One day of alerts, with the newest first. */
    class Day(
        val date: LocalDate,
        /** Only these, unless there are none. */
        val types: Set<AircraftType>,
        val visits: List<Visit> = emptyList(),
        /** How many there are of any type. */
        val all: Int = 0,
        /** The last day before it with any of the [types]. */
        val earlier: LocalDate? = null,
        /** The first one after it, or today. */
        val later: LocalDate? = null,
        /** The first day of all with an alert. Null if there has never been one. */
        val since: LocalDate? = null,
    )

    /** How many alerts there were on each day, going back from [last]. */
    class Bars(val last: LocalDate, val counts: List<Int> = emptyList())

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE alerts (
                at INTEGER NOT NULL, hex TEXT NOT NULL, shape TEXT NOT NULL, kind TEXT NOT NULL, name TEXT NOT NULL,
                registration TEXT, destination TEXT, altitude_ft INTEGER, direction TEXT NOT NULL, km INTEGER NOT NULL,
                lat REAL NOT NULL, lon REAL NOT NULL, callsign TEXT, owner TEXT, type_code TEXT, built INTEGER,
                speed_knots REAL, climb_ft_per_min INTEGER, track REAL, about TEXT NOT NULL,
                PRIMARY KEY (at, hex)
            ) WITHOUT ROWID
            """,
        )
        db.execSQL("CREATE INDEX by_hex ON alerts (hex)")
        db.execSQL("CREATE INDEX by_registration ON alerts (registration)")
        for (alert in readOldFile()) db.save(alert)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    /** What was in the old file is safely in here by now. */
    override fun onOpen(db: SQLiteDatabase) {
        oldFile.delete()
        db.execSQL("CREATE TABLE IF NOT EXISTS unregistered (hex TEXT PRIMARY KEY) WITHOUT ROWID")
    }

    suspend fun add(alert: PastAlert) {
        ask(Unit) { save(alert) }
        changed.update { it + 1 }
    }

    /**
     * Fills in the registrations of alerts that were saved without one. Most come from a later alert or from the address
     * itself. Any others are looked up with [lookUp], one at a time and only once each. If that fails, it carries on next time.
     */
    suspend fun addRegistrations(lookUp: (String) -> String?) {
        val filled = ask(0) {
            all("SELECT hex, (SELECT MAX(registration) FROM alerts b WHERE b.hex = a.hex) FROM alerts a WHERE $UNREGISTERED GROUP BY hex") {
                getString(0) to (if (isNull(1)) australian(getString(0)) else getString(1))
            }.sumOf { (hex, registration) -> if (registration == null) 0 else register(hex, registration) }
        }
        if (filled > 0) changed.update { it + 1 }
        val unknown = ask(emptyList()) {
            // The latest first.
            all(
                "SELECT hex FROM alerts a WHERE $UNREGISTERED AND hex NOT IN (SELECT hex FROM unregistered) " +
                    "GROUP BY hex ORDER BY MAX(at) DESC",
            ) { getString(0) }
        }
        var found = 0
        try {
            for (hex in unknown) {
                val registration = withContext(Dispatchers.IO) { lookUp(hex) }
                found += ask(0) {
                    if (registration != null) return@ask register(hex, registration)
                    execSQL("INSERT OR IGNORE INTO unregistered VALUES (?)", arrayOf(hex))
                    0
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't look up a registration", e)
        }
        if (found > 0) changed.update { it + 1 }
    }

    /** How many alerts it was added to. */
    private fun SQLiteDatabase.register(hex: String, registration: String): Int =
        compileStatement("UPDATE alerts SET registration = ?, about = about || ' ' || ? WHERE hex = ? AND registration IS NULL").use {
            it.bindString(1, registration)
            it.bindString(2, Search.plain(registration))
            it.bindString(3, hex)
            it.executeUpdateDelete()
        }

    /** At most this many, leaving out the ones with these ids. */
    suspend fun find(search: Search, most: Int, without: Set<String>): Found =
        ask(Found(search, emptyList(), 0, 0, null)) {
            val rest = Where().apply { leaveOut(without) }
            val where = Where(rest).apply { add(search) }
            val all = number("SELECT COUNT(*) FROM alerts a WHERE ${rest.sql}", rest.values)!!.toInt()
            Found(
                search,
                visits = visits(where, "LIMIT $most"),
                matching = if (search.isEmpty) all else number("SELECT COUNT(*) FROM alerts a WHERE ${where.sql}", where.values)!!.toInt(),
                all,
                since = number("SELECT MIN(at) FROM alerts", emptyList())?.let(Instant::ofEpochSecond),
            )
        }

    /** Leaves out the ones with these ids. */
    suspend fun day(date: LocalDate, types: Set<AircraftType>, without: Set<String>, today: LocalDate): Day = ask(Day(date, types)) {
        val rest = Where().apply { leaveOut(without) }
        val typed = Where(rest).apply { add(types) }
        val end = date.plusDays(1).takeIf { date < today }
        val visits = visits(Where(typed).apply { add(date, end) })
        // This stops at the first one it comes to, as they're kept in order.
        fun first(where: Where, order: String = "") =
            all("SELECT at FROM alerts a WHERE ${where.sql} ORDER BY at $order LIMIT 1", where.values) { getLong(0).day() }.firstOrNull()
        Day(
            date,
            types,
            visits,
            all = if (types.isEmpty()) visits.size else Where(rest).apply { add(date, end) }.let {
                number("SELECT COUNT(*) FROM alerts a WHERE ${it.sql}", it.values)!!.toInt()
            },
            earlier = first(Where(typed).apply { add(null, date) }, "DESC"),
            later = end?.let { first(Where(typed).apply { add(it, null) })?.coerceAtMost(today) ?: today },
            since = first(rest),
        )
    }

    /** At most this [many] days, and none from before the first alert. */
    suspend fun bars(last: LocalDate, types: Set<AircraftType>, without: Set<String>, today: LocalDate, many: Int): Bars = ask(Bars(last)) {
        val rest = Where().apply { leaveOut(without) }
        val since = number("SELECT MIN(at) FROM alerts", emptyList())?.day() ?: return@ask Bars(last)
        val days = (ChronoUnit.DAYS.between(since, last) + 1).coerceIn(1, many.toLong()).toInt()
        val where = Where(rest).apply {
            add(types)
            add(last.minusDays(days - 1L), last.plusDays(1).takeIf { last < today })
        }
        val counts = IntArray(days)
        all("SELECT at FROM alerts a WHERE ${where.sql}", where.values) { getLong(0) }
            .forEach { counts[ChronoUnit.DAYS.between(it.day(), last).coerceAtLeast(0).toInt()]++ }
        Bars(last, counts.toList())
    }

    private fun SQLiteDatabase.visits(where: Where, limit: String = ""): List<Visit> =
        all("SELECT a.*, $TIMES FROM alerts a WHERE ${where.sql} ORDER BY at DESC, hex $limit", where.values) {
            // None have been counted for an aircraft that can't be told apart from others.
            Visit(alert(), getInt(getColumnIndexOrThrow("times")).coerceAtLeast(1))
        }

    /** Every alert for the same aircraft, with the newest first. */
    suspend fun allFor(hex: String, registration: String?): List<PastAlert> = ask(emptyList()) {
        val same = Where().apply { addSame(hex, registration) }
        all("SELECT * FROM alerts a WHERE ${same.sql} ORDER BY at DESC", same.values) { alert() }
    }

    /** How many alerts there have been for each of these, by its hex. */
    suspend fun timesFor(planes: List<Plane>): Map<String, Int> = ask(emptyMap()) {
        planes.associate {
            val same = Where().apply { addSame(it.hex, it.registration) }
            it.hex to number("SELECT COUNT(*) FROM alerts a WHERE ${same.sql}", same.values)!!.toInt()
        }
    }

    suspend fun withId(id: String): PastAlert? =
        ask(null) { all("SELECT * FROM alerts a WHERE $ID = ?", listOf(id)) { alert() }.firstOrNull() }

    /** Away from the main thread. If the phone is out of space, for example, it's only logged, and there's nothing. */
    private suspend fun <T> ask(nothing: T, question: SQLiteDatabase.() -> T): T = withContext(Dispatchers.IO) {
        try {
            writableDatabase.question()
        } catch (e: SQLiteException) {
            Log.w(TAG, "Couldn't use the past alerts", e)
            nothing
        }
    }

    private class Where(start: Where? = null) {
        private val parts: MutableList<String> = start?.parts.orEmpty().toMutableList()
        val values: MutableList<String> = start?.values.orEmpty().toMutableList()
        val sql: String get() = if (parts.isEmpty()) "1" else parts.joinToString(" AND ") { "($it)" }

        fun add(part: String, with: Collection<String> = emptyList()) {
            parts += part
            values += with
        }

        fun leaveOut(ids: Set<String>) {
            if (ids.isNotEmpty()) add("$ID NOT IN (${ids.joinToString { "?" }})", ids)
        }

        /** Every word has to be somewhere. */
        fun add(search: Search) {
            for (word in search.plainWords) add("instr(about, ?)", listOf(word))
            add(search.types)
        }

        /** Any of them will do. */
        fun add(types: Set<AircraftType>) {
            if (types.isNotEmpty()) add(types.joinToString(" OR ") { it.sql })
        }

        /** From the start of the [first] day to the start of the [end], if there are any. */
        fun add(first: LocalDate?, end: LocalDate?) {
            fun start(day: LocalDate) = day.atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
            if (first != null) add("at >= ${start(first)}")
            if (end != null) add("at < ${start(end)}")
        }

        /** By either, as alerts from before registrations were saved only have the hex. */
        fun addSame(hex: String, registration: String?) {
            val same = mapOf("hex" to hex.takeUnless { it.startsWith('~') }, "registration" to registration).filterValues { it != null }
            add(if (same.isEmpty()) "0" else same.keys.joinToString(" OR ") { "$it = ?" }, same.values.filterNotNull())
        }

        private val AircraftType.sql
            get() = when (this) {
                AircraftType.AIRLINER -> "shape = '${Shape.AIRLINER}'"
                AircraftType.LIGHT_PLANE -> "shape = '${Shape.LIGHT_PLANE}'"
                AircraftType.HELICOPTER -> "shape = '${Shape.HELICOPTER}'"
                AircraftType.MILITARY -> "shape = '${Shape.MILITARY}' OR kind = '${Kind.MILITARY}'"
                AircraftType.POLICE -> "kind = '${Kind.POLICE}'"
            }
    }

    /** The date of a time in seconds, where you are. */
    private fun Long.day() = LocalDate.ofInstant(Instant.ofEpochSecond(this), ZoneId.systemDefault())

    private fun <T> SQLiteDatabase.all(sql: String, values: List<String> = emptyList(), read: Cursor.() -> T): List<T> =
        rawQuery(sql, values.toTypedArray()).use { rows -> buildList { while (rows.moveToNext()) add(rows.read()) } }

    private fun SQLiteDatabase.number(sql: String, values: List<String>): Long? =
        all(sql, values) { if (isNull(0)) null else getLong(0) }.single()

    private fun SQLiteDatabase.save(alert: PastAlert) {
        val row = ContentValues().apply {
            put("at", alert.at.epochSecond)
            put("hex", alert.hex)
            put("shape", alert.shape.name)
            put("kind", alert.kind.name)
            put("name", alert.name)
            put("registration", alert.registration)
            put("destination", alert.destination)
            put("altitude_ft", alert.altitudeFt)
            put("direction", alert.direction)
            put("km", alert.km)
            put("lat", alert.around.lat)
            put("lon", alert.around.lon)
            put("callsign", alert.callsign)
            put("owner", alert.owner)
            put("type_code", alert.typeCode)
            put("built", alert.built)
            put("speed_knots", alert.speedKnots)
            put("climb_ft_per_min", alert.climbFtPerMin)
            put("track", alert.track)
            put("about", Search.about(alert))
        }
        insertWithOnConflict("alerts", null, row, SQLiteDatabase.CONFLICT_IGNORE)
    }

    private fun Cursor.alert(): PastAlert {
        fun <T> get(column: String, read: (Int) -> T): T? = getColumnIndexOrThrow(column).let { if (isNull(it)) null else read(it) }
        return PastAlert(
            at = Instant.ofEpochSecond(get("at", ::getLong)!!),
            hex = get("hex", ::getString)!!,
            shape = shape(get("shape", ::getString)),
            kind = kind(get("kind", ::getString)),
            name = get("name", ::getString)!!,
            registration = get("registration", ::getString),
            destination = get("destination", ::getString),
            altitudeFt = get("altitude_ft", ::getInt),
            direction = get("direction", ::getString)!!,
            km = get("km", ::getInt)!!,
            around = Position(get("lat", ::getDouble)!!, get("lon", ::getDouble)!!),
            callsign = get("callsign", ::getString),
            owner = get("owner", ::getString),
            typeCode = get("type_code", ::getString),
            built = get("built", ::getInt),
            speedKnots = get("speed_knots", ::getDouble),
            climbFtPerMin = get("climb_ft_per_min", ::getInt),
            track = get("track", ::getDouble),
        )
    }

    // ---- What versions up to 1.1.1 kept, which was only the last day

    private val oldFile get() = File(folder, "alerts.json")

    private fun readOldFile(): List<PastAlert> = try {
        if (oldFile.exists()) parse(oldFile.readText()) else emptyList()
    } catch (e: IOException) {
        Log.w(TAG, "Couldn't read the old past alerts", e)
        emptyList()
    } catch (e: JSONException) {
        Log.w(TAG, "Couldn't read the old past alerts", e)
        emptyList()
    }

    private fun parse(json: String): List<PastAlert> {
        val list = JSONArray(json)
        return (0 until list.length()).map { list.getJSONObject(it) }.map {
            fun <T> ifThere(key: String, read: JSONObject.(String) -> T): T? = if (it.has(key)) it.read(key) else null
            PastAlert(
                at = Instant.ofEpochSecond(it.getLong("at")),
                hex = it.getString("hex"),
                shape = shape(it.getString("shape")),
                kind = kind(it.optString("kind")),
                name = it.getString("name"),
                registration = ifThere("reg", JSONObject::getString),
                destination = ifThere("to", JSONObject::getString),
                altitudeFt = ifThere("ft", JSONObject::getInt),
                direction = it.getString("look"),
                km = it.getInt("km"),
                around = Position(it.getDouble("lat"), it.getDouble("lon")),
                callsign = ifThere("call", JSONObject::getString),
                owner = ifThere("owner", JSONObject::getString),
                typeCode = ifThere("type", JSONObject::getString),
                built = ifThere("built", JSONObject::getInt),
                speedKnots = ifThere("knots", JSONObject::getDouble),
                climbFtPerMin = ifThere("climb", JSONObject::getInt),
                track = ifThere("track", JSONObject::getDouble),
            )
        }
    }

    private fun shape(name: String?) = Shape.entries.find { it.name == name } ?: Shape.AIRLINER

    private fun kind(name: String?) = Kind.entries.find { it.name == name } ?: Kind.OTHER

    companion object {
        private const val TAG = "Overhead"

        /** The same as [PastAlert.id]. */
        private const val ID = "a.hex || ' ' || a.at"

        /** Receivers make up the addresses that start with ~, and use them again for other aircraft. */
        private const val TIMES = "(SELECT COUNT(*) FROM alerts b " +
            "WHERE (b.hex = a.hex AND a.hex NOT LIKE '~%') OR b.registration = a.registration) AS times"

        private const val UNREGISTERED = "registration IS NULL AND hex NOT LIKE '~%'"

        /** Australia gives out addresses in the order of the registrations, from VH-AAA on. Null for anywhere else's. */
        internal fun australian(hex: String): String? {
            val place = (hex.toIntOrNull(16) ?: return null) - 0x7c0000
            // There's room for digits after each letter.
            val letters = listOf(place / (36 * 36), place / 36 % 36, place % 36)
            return if (place >= 0 && letters.all { it < 26 }) letters.joinToString("", "VH-") { "${'A' + it}" } else null
        }

        @Volatile private var instance: PastAlerts? = null

        /** Not in the phone's backups, as it says roughly where you've been, and when. */
        fun of(context: Context): PastAlerts {
            val folder = context.noBackupFilesDir
            // It's only ever another one in the tests, which each start with no alerts.
            fun ready() = instance?.takeIf { it.folder == folder }
            return ready() ?: synchronized(this) {
                ready() ?: PastAlerts(context.applicationContext, folder).also { instance = it }
            }
        }
    }
}

/**
 * What [find] gives, again after each new alert or when one of the [keys] changes. Null until there's an answer, and then
 * the old one until there's a new one.
 */
@Composable
fun <T : Any> PastAlerts.follow(vararg keys: Any?, find: suspend PastAlerts.() -> T): T? {
    val changes by changes.collectAsStateWithLifecycle()
    var found by remember { mutableStateOf<T?>(null) }
    LaunchedEffect(changes, *keys) { found = find() }
    return found
}
