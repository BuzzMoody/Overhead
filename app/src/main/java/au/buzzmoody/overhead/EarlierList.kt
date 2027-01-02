package au.buzzmoody.overhead

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale

const val EARLIER_HEADING = "Earlier"

/** The latest few alerts. Nothing at all if it isn't watching and there haven't been any. */
@Composable
fun Earlier(screen: Screen, most: Int, onShowAll: () -> Unit) {
    if (!screen.hasEarlier) return
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading(EARLIER_HEADING, Modifier.weight(1f).padding(vertical = 3.dp))
            if (screen.earlier.isNotEmpty()) ShowAll(onShowAll)
        }
        val latest = screen.earlier.take(most)
        if (latest.isEmpty() && screen.past != null) Nothing(NO_ALERTS)
        Rows { latest.forEachIndexed { i, visit -> AlertRow(visit, i, latest.size, ago(visit.alert.at, screen.now), onTap = screen.showAlert) } }
    }
}

/** What the list of past alerts shows. It's kept ready while it's closed, so that it never opens empty. */
class Listed(
    val look: Look,
    /** Null for the moment it takes to get them. */
    val day: PastAlerts.Day?,
    val bars: PastAlerts.Bars?,
    val change: (Look) -> Unit,
)

@Composable
fun listed(screen: Screen, look: Look, change: (Look) -> Unit): Listed {
    val context = LocalContext.current
    val past = remember(context) { PastAlerts.of(context) }
    val today = screen.today
    val date = look.day ?: today
    val day = past.follow(date, look.types, screen.stillHere, today) { day(date, look.types, screen.stillHere, today) }
    // It only moves for days that are older than it goes back.
    val last = if (date > today.minusDays(BARS.toLong())) today else date.plusDays(5)
    val bars = past.follow(last, look.types, screen.stillHere, today) { bars(last, look.types, screen.stillHere, today, BARS) }
    return Listed(look, day, bars, change)
}

private const val BARS = 60

/** The heading, with what can be done. While looking for words, they're typed here instead. */
@Composable
fun EarlierTop(listed: Listed, today: LocalDate, modifier: Modifier = Modifier, heading: @Composable (Modifier) -> Unit, onClose: (() -> Unit)? = null) {
    val look = listed.look
    var choosing by rememberSaveable { mutableStateOf(false) }
    Row(modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (look.words != null) {
            SearchField(
                look.words,
                Modifier.fillMaxWidth(),
                onChange = { listed.change(look.copy(words = it)) },
                onClose = { listed.change(look.copy(words = null)) },
            )
            return@Row
        }
        heading(Modifier.weight(1f))
        if (listed.day?.since != null) {
            RoundButton(R.drawable.ic_search, "Search") { listed.change(look.copy(words = "")) }
            RoundButton(R.drawable.ic_calendar, "Choose a day") { choosing = true }
        }
        if (onClose != null) RoundButton(R.drawable.ic_close, "Close", onClose)
    }
    if (choosing) {
        DayPicker(listed.day?.since ?: today, look.day ?: today, today, onClose = { choosing = false }) {
            choosing = false
            listed.change(look.on(it, today))
        }
    }
}

/** One day of them, or the ones that were looked for. It's always as tall as it can be, so that it never changes size. */
@Composable
fun EarlierList(screen: Screen, listed: Listed) {
    val list = rememberLazyListState()
    HideKeyboardOnDrag(list)
    val lines = lines(screen, listed)
    val frames = framesSince(Unit)
    // The sheet itself is enough for the first frame, so the rest starts after it.
    val parts by remember { derivedStateOf { frames.value.coerceAtMost(2) } }
    Column(Modifier.fillMaxSize()) {
        if (listed.look.words == null && listed.day?.since != null) {
            Box(Modifier.height(BAR_HEIGHT)) { if (parts > 0) DayBars(listed, screen.today) }
            Box(Modifier.height(DAY_HEIGHT)) { if (parts > 1) DayRow(listed, screen.today) }
        }
        if (listed.day?.since != null) TypeChips(listed)
        LazyColumn(
            Modifier.weight(1f).padding(top = 4.dp),
            list,
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(GAP),
        ) { lines(lines, screen, most = rowsAfter(frames.value - 2)) }
    }
}

// ---- Which day

/** How busy each day was. The newest is on the right. */
@Composable
fun DayBars(listed: Listed, today: LocalDate) {
    val bars = listed.bars
    if (bars == null || bars.counts.isEmpty()) return
    val chosen = listed.look.day ?: today
    val at = ChronoUnit.DAYS.between(chosen, bars.last).toInt()
    val list = rememberLazyListState((at - 5).coerceAtLeast(0))
    LaunchedEffect(at) {
        val seen = list.layoutInfo.visibleItemsInfo
        if (seen.isNotEmpty() && seen.none { it.index == at && it.offset >= 0 }) list.animateScrollToItem((at - 5).coerceAtLeast(0))
    }
    val most = remember(bars) { bars.counts.max().coerceAtLeast(1) }
    val colours = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val number = text(12, FontWeight.SemiBold)
    val letter = text(10.5)
    // Each one is a single drawing, as these are some of the first things on the screen.
    LazyRow(Modifier.fillMaxWidth().height(BAR_HEIGHT), list, reverseLayout = true) {
        items(bars.counts.size, key = { bars.last.minusDays(it.toLong()).toEpochDay() }) { i ->
            val day = bars.last.minusDays(i.toLong())
            val count = bars.counts[i]
            val on = day == chosen
            Spacer(
                Modifier
                    .size(36.dp, BAR_HEIGHT)
                    .selectable(on, interactionSource = null, indication = null) { listed.change(listed.look.on(day, today)) }
                    .semantics { contentDescription = "${day.named(today)}, ${alerts(count)}" }
                    .drawBehind {
                        val middle = size.width / 2
                        val bar = Size(20.dp.toPx(), (42.dp.toPx() * count / most).coerceAtLeast(3.dp.toPx()))
                        drawRoundRect(
                            if (on) Yellow else colours.outlineVariant,
                            Offset(middle - bar.width / 2, 46.dp.toPx() - bar.height),
                            bar,
                            CornerRadius(5.dp.toPx()),
                        )
                        if (on) drawRoundRect(colours.primary, Offset(middle - 13.dp.toPx(), 50.dp.toPx()), Size(26.dp.toPx(), 20.dp.toPx()), CornerRadius(10.dp.toPx()))
                        fun write(words: String, style: TextStyle, colour: Color, at: Dp) {
                            val drawn = measurer.measure(words, style)
                            drawText(drawn, colour, Offset(middle - drawn.size.width / 2f, at.toPx() - drawn.size.height / 2f))
                        }
                        write(day.dayOfMonth.toString(), number, if (on) colours.onPrimary else colours.onSurface, 60.dp)
                        write(day.dayOfWeek.name.take(1), letter, colours.onSurfaceVariant, 77.dp)
                    },
            )
        }
    }
}

private val BAR_HEIGHT = 86.dp

private fun alerts(count: Int) = if (count == 1) "1 alert" else "${count.written} alerts"

private val Int.written get() = "%,d".format(Locale.ENGLISH, this)

private val DAY_HEIGHT = 48.dp

/** The day, between arrows to the next ones that have any. */
@Composable
fun DayRow(listed: Listed, today: LocalDate) {
    val day = listed.day ?: return
    if (day.since == null) return
    Row(Modifier.fillMaxWidth().height(DAY_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        fun go(to: LocalDate?) = { if (to != null) listed.change(listed.look.on(to, today)) }
        Arrow("Earlier day", back = true, day.earlier != null, go(day.earlier))
        Row(Modifier.weight(1f), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            Text(day.date.named(today), Modifier.alignByBaseline().semantics { heading() }, style = title(16))
            Text(
                if (day.types.isEmpty()) alerts(day.all) else "${day.visits.size} of ${alerts(day.all)}",
                Modifier.alignByBaseline(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = text(12),
                maxLines = 1,
            )
        }
        Arrow("Later day", back = false, day.later != null, go(day.later))
    }
}

@Composable
private fun Arrow(label: String, back: Boolean, enabled: Boolean, onClick: () -> Unit) = IconButton(onClick, enabled = enabled) {
    Icon(painterResource(R.drawable.ic_next), label, Modifier.rotate(if (back) 180f else 0f))
}

@Composable
fun TypeChips(listed: Listed) {
    val frames = framesSince(Unit)
    // One at a time, once there's a screenful of rows.
    val built by remember { derivedStateOf { (frames.value - FRAMES_OF_ROWS).coerceAtLeast(0) } }
    Row(Modifier.fillMaxWidth().height(40.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        for (type in AircraftType.entries.take(built)) {
            Chip(type.label, type in listed.look.types, type.icon) { listed.change(listed.look.tap(type)) }
        }
    }
}

/** A calendar to choose a day on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPicker(first: LocalDate, chosen: LocalDate, today: LocalDate, onClose: () -> Unit, onChoose: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = chosen.utcMillis(),
        yearRange = first.year..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis.utcDay() in first..today
        },
    )
    DatePickerDialog(
        onClose,
        confirmButton = {
            TextButton({ state.selectedDateMillis?.let { onChoose(it.utcDay()) } }, enabled = state.selectedDateMillis != null) { Text("Show") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    ) { DatePicker(state, title = null, headline = null, showModeToggle = false) }
}

/** The calendar counts days in UTC, wherever you are. */
private fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.utcDay(): LocalDate = LocalDate.ofInstant(Instant.ofEpochMilli(this), ZoneOffset.UTC)

// ---- What's under it

/** What's in the list, from the top down. The ones with a [row] are in a group of rows, which has rounder ends. */
sealed interface Line {
    val key: Any

    class OfDay(val name: String) : Line {
        override val key = name
    }

    class OfHour(val hour: Hour, val open: Boolean, val row: Int, val onTap: () -> Unit) : Line {
        override val key = hour.hour
    }

    class OfAlert(val visit: Visit, val row: Int) : Line {
        override val key = visit.alert.id
    }

    /** That there's nothing, or how much it looks through. */
    class OfWords(val words: String, val button: String? = null, val onTap: () -> Unit = {}) : Line {
        override val key = "words"
    }

    class OfMore(val onTap: () -> Unit) : Line {
        override val key = "more"
    }
}

/** Every line of the list, and how many of them to build so far. */
class Lines(val all: List<Line>, private val frames: State<Int>) {
    val built: Int get() = minOf(all.size, rowsAfter(frames.value))
}

/** Two more each frame, so that building them never holds up what's moving. After a screenful, only the ones in view are built. */
private fun rowsAfter(frames: Int) = if (frames >= FRAMES_OF_ROWS) Int.MAX_VALUE else 2 * frames.coerceAtLeast(0)

private const val FRAMES_OF_ROWS = 10

/** Goes up by one each time the screen is drawn, for as long as anything needs to know. */
@Composable
private fun framesSince(key: Any?): State<Int> {
    val frames = remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key) { while (frames.intValue < FRAMES_OF_ROWS + AircraftType.entries.size) withFrameNanos { frames.intValue++ } }
    return frames
}

@Composable
fun lines(screen: Screen, listed: Listed): Lines {
    val look = listed.look
    val today = screen.today
    if (look.words != null) {
        val found = found(screen, Search(look.words, look.types))
        val all = remember(found, today) { found?.let { (found, more) -> found.lines(today, more) }.orEmpty() }
        return Lines(all, framesSince(found?.first?.search))
    }
    val day = listed.day
    val shown = day?.let { it.date to it.types }
    val hours = remember(day) { day?.visits?.byHour().orEmpty() }
    // It stays the same when there's a new alert, so that an hour doesn't close while you're reading it.
    val from = remember(shown, hours.isEmpty()) { hours.openFrom() }
    val all = remember(day, look, from) { day?.lines(hours, from, today, listed).orEmpty() }
    return Lines(all, framesSince(shown))
}

private fun PastAlerts.Day.lines(hours: List<Hour>, from: Int?, today: LocalDate, listed: Listed): List<Line> = when {
    since == null -> listOf(Line.OfWords(NO_ALERTS))
    visits.isEmpty() -> listOf(
        Line.OfWords(
            if (types.isEmpty()) "No alerts on this day" else "None of these on this day",
            earlier?.let { "Go back to ${it.named(today)}" },
        ) { earlier?.let { listed.change(listed.look.on(it, today)) } },
    )
    hours.isEmpty() -> visits.rows()
    else -> buildList {
        for (hour in hours) {
            val open = (from != null && hour.hour >= from) != (hour.hour in listed.look.tapped)
            add(Line.OfHour(hour, open, row = if (isEmpty()) FIRST else if (hour == hours.last() && !open) LAST else MIDDLE) {
                listed.change(listed.look.tap(hour.hour))
            })
            if (open) hour.visits.forEachIndexed { i, visit ->
                add(Line.OfAlert(visit, if (hour == hours.last() && i == hour.visits.lastIndex) LAST else MIDDLE))
            }
        }
    }
}

private fun PastAlerts.Found.lines(today: LocalDate, more: () -> Unit): List<Line> = when {
    search.isEmpty -> listOf(
        Line.OfWords(if (since == null) NO_ALERTS else "Looks through all ${alerts(all)}, back to ${dayOf(since, today).replaceFirstChar(Char::lowercase)}"),
    )
    visits.isEmpty() -> listOf(Line.OfWords("No alerts match"))
    else -> buildList {
        for ((day, visits) in visits.byDay(today)) {
            add(Line.OfDay(day))
            addAll(visits.rows())
        }
        if (matching > visits.size) add(Line.OfMore(more))
    }
}

private fun List<Visit>.rows() = mapIndexed { i, visit -> Line.OfAlert(visit, if (size == 1) ONLY else if (i == 0) FIRST else if (i == lastIndex) LAST else MIDDLE) }

/** Where a row is in its group. With only these, a row isn't drawn again because of how many others there are. */
private const val FIRST = 0
private const val MIDDLE = 1
private const val LAST = 2
private const val ONLY = -1

/** The newest alerts with these words in them, from any day, and a way to get more of them. */
@Composable
private fun found(screen: Screen, search: Search): Pair<PastAlerts.Found, () -> Unit>? {
    val context = LocalContext.current
    var most by rememberSaveable(search) { mutableIntStateOf(AT_ONCE) }
    val more = { most += AT_ONCE }
    return remember(context) { PastAlerts.of(context) }.follow(search, most, screen.stillHere) { find(search, most, screen.stillHere) }
        ?.let { found -> remember(found) { found to more } }
}

private const val AT_ONCE = 50

/** At [most] this many so far. With [narrow], there's only room for one time, and that goes under the name. */
fun LazyListScope.lines(lines: Lines, screen: Screen, narrow: Boolean = false, most: Int = Int.MAX_VALUE) {
    items(minOf(lines.built, most), key = { lines.all[it].key }, contentType = { lines.all[it]::class }) {
        when (val line = lines.all[it]) {
            is Line.OfDay -> Heading(line.name, Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp))
            is Line.OfHour -> HourRow(line)
            is Line.OfAlert -> {
                val at = line.visit.alert.at
                AlertRow(
                    line.visit,
                    if (line.row == ONLY) 0 else line.row,
                    if (line.row == ONLY) 1 else LAST + 1,
                    ago(at, screen.now).takeIf { at > screen.now - Duration.ofDays(1) },
                    clock(at),
                    narrow,
                    screen.showAlert,
                )
            }
            is Line.OfWords -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Nothing(line.words)
                if (line.button != null) TextButton(line.onTap) { Text(line.button) }
            }
            is Line.OfMore -> QuietButton("Show $AT_ONCE more", Modifier.fillMaxWidth().padding(top = 6.dp), onClick = line.onTap)
        }
    }
}

private const val NO_ALERTS = "No alerts yet"

/** An hour, and what flew over in it. */
@Composable
private fun HourRow(line: Line.OfHour) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    OneRow(
        line.row,
        LAST + 1,
        Modifier
            .clickable(onClickLabel = if (line.open) "Close" else "Open", role = Role.Button, onClick = line.onTap)
            .semantics { stateDescription = if (line.open) "Open" else "Closed" },
        high = line.open,
    ) {
        Text(hourOf(line.hour.hour), Modifier.width(48.dp), style = title(13.5))
        Row(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
            for ((type, count) in line.hour.types) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(type.icon), type.label, Modifier.size(15.dp), muted)
                    Text("$count", color = muted, style = text(12, FontWeight.Medium))
                }
            }
        }
        Text("${line.hour.visits.size}", style = text(13, FontWeight.SemiBold))
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, Modifier.size(18.dp).rotate(if (line.open) -90f else 90f), muted)
    }
}

/** An alert, with how long [ago] it was, the time on the [clock], or both. */
@Composable
private fun AlertRow(
    visit: Visit,
    row: Int,
    of: Int,
    ago: String?,
    clock: String? = null,
    narrow: Boolean = false,
    onTap: (PastAlert) -> Unit,
) {
    val alert = visit.alert
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val time = ago ?: clock.orEmpty()
    OneRow(row, of, Modifier.clickable(onClickLabel = SEE_DETAILS) { onTap(alert) }) {
        Icon(painterResource(alert.shape.icon), contentDescription = null, Modifier.size(19.dp))
        Column(Modifier.weight(1f)) {
            NameAndRegistration(alert.name, alert.registration, text(13, FontWeight.SemiBold), visit.times)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    alert.details(short = narrow),
                    Modifier.weight(1f).alignByBaseline(),
                    color = muted,
                    style = text(11),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (narrow) Text(time, Modifier.alignByBaseline(), style = title(12))
            }
        }
        if (!narrow) Column(horizontalAlignment = Alignment.End) {
            Text(time, style = title(12.5))
            if (ago != null && clock != null) Text(clock, color = muted, style = text(11))
        }
    }
}

// ---- Looking for something

@Composable
private fun SearchField(words: String, modifier: Modifier, onChange: (String) -> Unit, onClose: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val typed = rememberTextFieldState(words)
    val change by rememberUpdatedState { new: String -> if (new != words) onChange(new) }
    val keyboard = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (typed.text.isEmpty()) keyboard.requestFocus() }
    LaunchedEffect(typed) { snapshotFlow { typed.text.toString() }.collect { change(it) } }
    BasicTextField(
        typed,
        modifier.focusRequester(keyboard).semantics { contentDescription = "Search past alerts" },
        textStyle = text(14).copy(color = colours.onSurface),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        // It has already looked, so this only makes room for the list.
        onKeyboardAction = { focus.clearFocus() },
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colours.primary),
        decorator = { field ->
            Row(
                Modifier.height(44.dp).background(colours.surfaceBright, CircleShape).padding(start = 14.dp),
                Arrangement.spacedBy(10.dp),
                Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = null, Modifier.size(19.dp), colours.onSurfaceVariant)
                Box(Modifier.weight(1f)) {
                    if (typed.text.isEmpty()) {
                        Text(
                            "Type, registration or place",
                            color = colours.onSurfaceVariant,
                            style = text(14),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    field()
                }
                IconButton({ if (typed.text.isEmpty()) onClose() else typed.clearText() }) {
                    Icon(painterResource(R.drawable.ic_close), if (typed.text.isEmpty()) "Close search" else "Clear", Modifier.size(18.dp))
                }
            }
        },
    )
}

@Composable
private fun Chip(label: String, on: Boolean, @DrawableRes icon: Int? = null, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    // It can still be touched a little above and below.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
        FilterChip(
            on,
            onClick,
            label = { Text(label, style = text(12.5, if (on) FontWeight.SemiBold else FontWeight.Medium)) },
            leadingIcon = icon?.let { { Icon(painterResource(it), contentDescription = null, Modifier.size(16.dp)) } },
            shape = CircleShape,
            colors = FilterChipDefaults.filterChipColors(
                containerColor = colours.surfaceBright,
                labelColor = colours.onSurface,
                iconColor = colours.onSurface,
                selectedContainerColor = colours.primary,
                selectedLabelColor = colours.onPrimary,
                selectedLeadingIconColor = colours.onPrimary,
            ),
            border = null,
        )
    }
}

@get:DrawableRes
private val AircraftType.icon
    get() = when (this) {
        AircraftType.AIRLINER -> Shape.AIRLINER.icon
        AircraftType.LIGHT_PLANE -> Shape.LIGHT_PLANE.icon
        AircraftType.HELICOPTER -> Shape.HELICOPTER.icon
        AircraftType.MILITARY -> Shape.MILITARY.icon
        AircraftType.POLICE -> R.drawable.ic_police
    }

/** The keyboard covers the end of a list, so it goes away as soon as the list is moved. */
@Composable
fun HideKeyboardOnDrag(list: LazyListState) {
    val dragged by list.interactionSource.collectIsDraggedAsState()
    val focus = LocalFocusManager.current
    LaunchedEffect(dragged) { if (dragged) focus.clearFocus() }
}

/** So that it's still there after the screen is turned or the app has been closed for a while. */
val LookSaver = listSaver<Look, String>(
    save = { look ->
        listOf(look.day?.toString().orEmpty(), look.words?.let { "=$it" }.orEmpty(), look.tapped.joinToString(" ")) + look.types.map { it.name }
    },
    restore = { saved ->
        val (day, words, tapped) = saved
        Look(
            day.takeIf(String::isNotEmpty)?.let(LocalDate::parse),
            saved.drop(3).map(AircraftType::valueOf).toSet(),
            words.takeIf(String::isNotEmpty)?.drop(1),
            tapped.split(' ').filter(String::isNotEmpty).map(String::toInt).toSet(),
        )
    },
)
