package au.buzzmoody.overhead

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Label
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.util.Locale
import kotlin.math.roundToInt

/** Such as "3 aircraft within 30 km". */
fun Screen.count(noun: String = "aircraft") = "${inRange.size} $noun within ${settings.furthestKm} km"

/** For the top bar of bigger screens. Says why there are no alerts, if the phone is quiet. */
val Screen.barSummary get() = if (quiet) "$QUIET_UNTIL · ${summary("nearby")}" else summary("nearby")

/** How many there are and when it last looked, or why it can't. */
fun Screen.summary(noun: String = "aircraft"): String =
    problem ?: nearby?.let { "${count(noun)} · ${clock(it.checked)}" } ?: "Starting"

// ---- Watching

/** The main card on a phone, with a heading that's yellow while it's watching. */
@Composable
fun Hero(screen: Screen, content: @Composable ColumnScope.() -> Unit) {
    val colours = MaterialTheme.colorScheme
    val on = screen.settings.on
    val quiet = on && screen.quiet
    val lit = on && !quiet
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(colours.surfaceContainerLow)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (lit) colours.primaryContainer else colours.surfaceBright)
                .toggleable(on, enabled = screen.canWatch, role = Role.Switch, onValueChange = screen.watch)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (quiet) Moon(Modifier.padding(end = 12.dp).size(22.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (lit) "Watching" else if (quiet) "Alerts are off" else "Watch for aircraft",
                    color = if (lit) colours.onPrimaryContainer else colours.onSurface,
                    style = title(17),
                )
                val why = if (quiet) QUIET_UNTIL else if (screen.settings.paused) "Paused · Turn on to start again" else null
                if (why != null) {
                    Text(
                        why,
                        Modifier.padding(top = 2.dp),
                        color = colours.onSurfaceVariant,
                        style = text(12),
                    )
                }
            }
            OnOff(on, screen.canWatch)
        }
        if (on) content()
    }
}

private const val QUIET_UNTIL = "Until Do Not Disturb or Bedtime ends"

@Composable
private fun Moon(modifier: Modifier) = Icon(
    painterResource(R.drawable.ic_moon),
    contentDescription = null,
    modifier,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** The same switch, for the top of bigger screens. */
@Composable
fun WatchPill(screen: Screen) {
    val colours = MaterialTheme.colorScheme
    val on = screen.settings.on
    val quiet = on && screen.quiet
    val lit = on && !quiet
    val back = when {
        !lit -> colours.surfaceBright
        isSystemInDarkTheme() -> colours.surfaceContainerHigh
        else -> colours.primaryContainer
    }
    Row(
        Modifier
            .clip(CircleShape)
            .background(back)
            .then(if (lit) Modifier else Modifier.border(1.dp, colours.outlineVariant, CircleShape))
            .toggleable(on, enabled = screen.canWatch, role = Role.Switch, onValueChange = screen.watch)
            .padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        if (quiet) Moon(Modifier.size(16.dp))
        Text(
            if (lit) "Watching" else if (quiet) "Alerts off" else "Paused",
            Modifier.semantics { contentDescription = "Watch for aircraft" },
            color = if (lit) colours.onPrimaryContainer else colours.onSurface,
            style = text(12.5, FontWeight.SemiBold),
        )
        OnOff(on, screen.canWatch)
    }
}

/** Only shows the setting. Whatever it's in is what you tap. */
@Composable
private fun OnOff(on: Boolean, enabled: Boolean = true) {
    val colours = MaterialTheme.colorScheme
    Switch(
        on,
        onCheckedChange = null,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedTrackColor = colours.primary,
            checkedThumbColor = if (isSystemInDarkTheme()) Ink else Yellow,
            uncheckedTrackColor = colours.surfaceContainerHigh,
            uncheckedThumbColor = colours.onSurfaceVariant,
            uncheckedBorderColor = colours.outline,
        ),
    )
}

/** Under the map on a phone. Opens the list of planes, if there is one. */
@Composable
fun Summary(screen: Screen, onOpen: () -> Unit) {
    val nearby = screen.nearby
    val list = nearby != null && screen.problem == null
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = list, onClickLabel = "Show them", role = Role.Button, onClick = onOpen)
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val words = buildAnnotatedString {
            if (list) {
                append("${screen.count()} · ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(clock(nearby.checked)) }
            } else {
                append(screen.summary())
            }
        }
        Text(words, Modifier.weight(1f), style = text(13, FontWeight.Medium))
        if (list) Next()
    }
}

// ---- Settings

@Composable
fun HowClose(screen: Screen, small: Boolean = false) = Group("How close") { Distances(screen, small) }

@Composable
fun Distances(screen: Screen, small: Boolean) {
    val settings = screen.settings
    Rows {
        // The sliders start again when their limits change, as they only take a new range or distance at the start.
        key(settings.extended) {
            Distance(0, "Low aircraft", "Under 10,000 ft", settings.lowKm, 2..settings.mostLowKm, small) { km ->
                screen.update { it.copy(chosenLowKm = km) }
            }
            Distance(1, "High aircraft", "10,000 ft and up", settings.highKm, 5..settings.mostHighKm, small, canBeOff = true) { km ->
                screen.update { it.copy(chosenHighKm = km) }
            }
        }
        Extended(settings.extended, small) { on -> screen.update { it.copy(extended = on) } }
    }
}

@Composable
private fun Extended(on: Boolean, small: Boolean, onChange: (Boolean) -> Unit) {
    OneRow(2, 3, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
        Column(Modifier.weight(1f)) {
            Text("Extended range", style = text(if (small) 12.5 else 13.5, FontWeight.Medium))
            Text(
                "Up to ${Settings.EXTENDED_LOW_KM} km low and ${Settings.EXTENDED_HIGH_KM} km high",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = text(11),
            )
        }
        OnOff(on)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Distance(
    row: Int,
    label: String,
    height: String,
    km: Int,
    range: IntRange,
    small: Boolean,
    canBeOff: Boolean = false,
    onChange: (Int) -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val shown = if (km == 0) "Off" else "$km km"
    // Off is one stop below the closest, so that there's nothing in between, and one press of an arrow key is enough.
    val first = if (canBeOff) range.first - 1 else range.first
    Column(
        Modifier
            .fillMaxWidth()
            .clip(rowShape(row, 3))
            .background(colours.surfaceBright)
            .padding(horizontal = 14.dp, vertical = if (small) 9.dp else 11.dp),
        Arrangement.spacedBy(if (small) 2.dp else 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = text(if (small) 12.5 else 13.5, FontWeight.Medium))
                Text(height, color = colours.onSurfaceVariant, style = text(11))
            }
            Text(shown, style = title(if (small) 14 else 16))
        }
        val state = rememberSliderState(
            maxOf(km, first).toFloat(),
            // It stops at every kilometre, with a notch at each one between the ends.
            steps = range.last - first - 1,
            trackRange = first.toFloat()..range.last.toFloat(),
        )
        val touch = remember { MutableInteractionSource() }
        // It can still be touched a little above and below.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
            Slider(
                state,
                onValueChange = {
                    state.value = it
                    val stop = it.roundToInt().takeIf { stop -> stop in range } ?: 0
                    // Touching it without moving it keeps a distance that was chosen with Extended range on.
                    if (stop != km) onChange(stop)
                },
                modifier = Modifier.semantics {
                    contentDescription = label
                    // Otherwise it's read out as a percentage.
                    stateDescription = shown
                },
                interactionSource = touch,
                thumb = {
                    Label(
                        label = {
                            PlainTooltip(shape = CircleShape, containerColor = colours.onSurface, contentColor = colours.surface) {
                                Text(shown, style = title(12))
                            }
                        },
                        interactionSource = touch,
                    ) { SliderDefaults.Thumb(touch, thumbSize = DpSize(4.dp, 28.dp)) }
                },
                track = {
                    SliderDefaults.Track(
                        it,
                        Modifier.height(14.dp),
                        // Smaller than usual, as there can be 35 of them.
                        drawTick = { at, colour -> drawCircle(colour, 1.5.dp.toPx(), at) },
                    )
                },
            )
        }
    }
}

private val SOUNDS =
    listOf(AlertSound.GLASS to "Glass", AlertSound.CABIN_CHIME to "Cabin Chime", AlertSound.VIBRATE to "Vibrate")

@Composable
fun Sounds(screen: Screen) {
    val context = LocalContext.current
    Group("Alert sound") {
        OneOf(SOUNDS, screen.settings.sound) { sound ->
            screen.update { it.copy(sound = sound) }
            Alerts(context.applicationContext).choose(sound)
        }
    }
}

/** Buttons that belong together. The chosen one is rounder. */
@Composable
fun <T> OneOf(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(GAP)) {
        options.forEachIndexed { i, (option, label) ->
            val on = option == chosen
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                ToggleButton(
                    checked = on,
                    onCheckedChange = { onChoose(option) },
                    modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes(RoundedCornerShape(20.dp, 6.dp, 6.dp, 20.dp))
                        options.lastIndex ->
                            ButtonGroupDefaults.connectedTrailingButtonShapes(RoundedCornerShape(6.dp, 20.dp, 20.dp, 6.dp))
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes(RoundedCornerShape(6.dp))
                    },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = colours.surfaceBright,
                        contentColor = colours.onSurface,
                        checkedContainerColor = colours.primary,
                        checkedContentColor = colours.onPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                ) {
                    Text(
                        label,
                        textAlign = TextAlign.Center,
                        style = text(13, if (on) FontWeight.SemiBold else FontWeight.Medium),
                    )
                }
            }
        }
    }
}

/** A smaller one, for beside or on top of something else. It's taller than it looks, so that it's easy to tap. */
@Composable
fun <T> SmallOneOf(options: List<Pair<T, String>>, chosen: T, back: Color, shadow: Dp = 0.dp, onChoose: (T) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Box(Modifier.height(48.dp), Alignment.Center) {
        Box(Modifier.matchParentSize().padding(vertical = 7.dp).shadow(shadow, CircleShape).background(back, CircleShape))
        Row(Modifier.padding(horizontal = 3.dp).selectableGroup()) {
            for ((option, label) in options) {
                val on = option == chosen
                Box(
                    Modifier
                        .height(48.dp)
                        .selectable(on, interactionSource = null, indication = null, role = Role.RadioButton) { onChoose(option) },
                    Alignment.Center,
                ) {
                    Text(
                        label,
                        Modifier
                            .background(if (on) colours.primary else Color.Transparent, CircleShape)
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        color = if (on) colours.onPrimary else colours.onSurface,
                        style = text(12, if (on) FontWeight.SemiBold else FontWeight.Medium),
                    )
                }
            }
        }
    }
}

@Composable
fun AfterSunset(screen: Screen) {
    val settings = screen.settings
    Group("After sunset, only alert for") {
        Rows {
            Toggle(0, "Low commercial", Shape.AIRLINER, settings.nightLowCommercial) { on ->
                screen.update { it.copy(nightLowCommercial = on) }
            }
            Toggle(1, "Military", Shape.MILITARY, settings.nightMilitary) { on ->
                screen.update { it.copy(nightMilitary = on) }
            }
            Toggle(2, "Police", Shape.HELICOPTER, settings.nightPolice) { on ->
                screen.update { it.copy(nightPolice = on) }
            }
        }
    }
}

@Composable
private fun Toggle(row: Int, label: String, shape: Shape, on: Boolean, onChange: (Boolean) -> Unit) {
    OneRow(row, 3, Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange)) {
        Icon(painterResource(shape.icon), contentDescription = null, Modifier.size(20.dp))
        Text(label, Modifier.weight(1f), style = text(13.5, FontWeight.Medium))
        OnOff(on)
    }
}

// ---- Planes in range

/** What tapping one in a list does. */
const val SEE_DETAILS = "See its details"

/** All of them, and it scrolls. */
@Composable
fun PlaneList(screen: Screen, modifier: Modifier = Modifier) =
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(GAP)) { inRange(screen) }

fun LazyListScope.inRange(screen: Screen) {
    val planes = screen.inRange
    if (planes.isEmpty()) item { NoPlanes() }
    itemsIndexed(planes, key = { _, it -> it.plane.hex }) { i, plane -> PlaneRow(screen, plane, i, planes.size, small = false) }
}

/** Only the closest. */
@Composable
fun ShortPlaneList(screen: Screen, most: Int) {
    val planes = screen.inRange.take(most)
    if (planes.isEmpty()) NoPlanes()
    Rows { planes.forEachIndexed { i, plane -> PlaneRow(screen, plane, i, planes.size, small = true) } }
}

@Composable
private fun NoPlanes() = Nothing("No aircraft in range right now")

/** Where a list would be, if there were anything in it. */
@Composable
fun Nothing(words: String) = OneRow(0, 1) {
    Text(
        words,
        Modifier.weight(1f).padding(vertical = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        style = text(12.5),
    )
}

@Composable
private fun PlaneRow(screen: Screen, sighting: Sighting, row: Int, of: Int, small: Boolean) {
    val hex = sighting.plane.hex
    val on = screen.chosen?.plane?.hex == hex
    val show = {
        // Also on the map, for when its details are closed. Picking it again would close its photo there.
        if (!on) screen.choose(hex)
        screen.showDetails(hex)
    }
    OneRow(row, of, Modifier.clickable(onClickLabel = SEE_DETAILS, onClick = show), chosen = on) {
        Icon(painterResource(sighting.plane.shape.icon), contentDescription = null, Modifier.size(if (small) 17.dp else 19.dp))
        Column(Modifier.weight(1f)) {
            NameAndRegistration(
                sighting.plane.name,
                sighting.plane.registration,
                text(if (small) 12 else 13, FontWeight.SemiBold),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    sighting.whereToLook,
                    Modifier.weight(1f, fill = false),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = text(11),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // There's more room here than after the name.
                TimesOver(screen.times[hex] ?: 0)
            }
        }
        Text(sighting.away, style = title(if (small) 12.5 else 13.5))
    }
}

/** Such as "Boeing 737-800 · VH-VXU". The name stands out more, but if there's little room, it's cut short. */
@Composable
fun NameAndRegistration(name: String, registration: String?, style: TextStyle, times: Int = 0) = Row(
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f, fill = false), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (registration != null) Text(" · $registration", fontWeight = FontWeight.Normal, style = style, maxLines = 1)
    TimesOver(times)
}

/** How many alerts an aircraft has had, if that's more than one. */
@Composable
private fun TimesOver(times: Int) {
    if (times < 2) return
    Text(
        "%,d×".format(Locale.ENGLISH, times),
        Modifier
            .padding(start = 6.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .padding(horizontal = 6.dp)
            .semantics { contentDescription = "Over you $times times" },
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        style = text(10.5, FontWeight.SemiBold),
        maxLines = 1,
    )
}

@Composable
fun ShowAll(onClick: () -> Unit, modifier: Modifier = Modifier) {
    // It can still be touched a little above and below.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
        TextButton(
            onClick,
            modifier.height(32.dp),
            contentPadding = PaddingValues(start = 10.dp, end = 6.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) {
            Text("Show all", style = text(12, FontWeight.SemiBold))
            Icon(painterResource(R.drawable.ic_next), contentDescription = null, Modifier.size(16.dp))
        }
    }
}

// ---- Where it comes from

const val SOURCES_HEADING = "Where it comes from"

private val SOURCES = listOf(
    Triple("Aircraft", "adsb.fi", "https://adsb.fi"),
    Triple("Streets", "OpenFreeMap", "https://openfreemap.org"),
    Triple("Map shapes", "© OpenMapTiles", "https://www.openmaptiles.org"),
    Triple("Map data", "© OpenStreetMap contributors", "https://www.openstreetmap.org/copyright"),
    Triple("Satellite", "EOxCloudless by EOX", "https://cloudless.eox.at"),
    Triple("Photos", "hexdb.io", "https://hexdb.io"),
    Triple("Routes, airlines and engines", "Virtual Radar Server", "https://github.com/vradarserver/standing-data"),
)

/** The credits for everything the app uses. */
@Composable
fun SourceList() {
    val links = LocalUriHandler.current
    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(GAP)) {
        SOURCES.forEachIndexed { i, (what, who, address) ->
            OneRow(i, SOURCES.size, Modifier.clickable(role = Role.Button) { links.openUri(address) }) {
                Column(Modifier.weight(1f)) {
                    Text(what, style = text(13.5, FontWeight.Medium))
                    Text(who, color = MaterialTheme.colorScheme.onSurfaceVariant, style = text(11.5))
                }
                Icon(
                    painterResource(R.drawable.ic_open),
                    contentDescription = "Opens a website",
                    Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Comes up from the bottom of a phone, and sits in the middle of anything bigger. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Popup(
    heading: String,
    sheet: Boolean,
    onClose: () -> Unit,
    under: String = "",
    top: @Composable () -> Unit = { PopupTop(heading, under, onClose) },
    content: @Composable ColumnScope.() -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    val inside = @Composable { modifier: Modifier ->
        Column(modifier) {
            top()
            content()
        }
    }
    if (sheet) {
        ModalBottomSheet(
            onDismissRequest = onClose,
            sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
            containerColor = colours.surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = colours.outlineVariant) },
        ) { inside(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp)) }
    } else {
        Dialog(onClose) {
            val tallest = LocalWindowInfo.current.containerDpSize.height * 0.86f
            Surface(Modifier.widthIn(max = 440.dp).heightIn(max = tallest), RoundedCornerShape(28.dp), colours.surface) {
                inside(Modifier.padding(18.dp))
            }
        }
    }
}

@Composable
private fun PopupTop(heading: String, under: String, onClose: () -> Unit) {
    Row(Modifier.padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(heading, Modifier.semantics { heading() }, style = title(18))
            if (under.isNotEmpty()) Text(under, color = MaterialTheme.colorScheme.onSurfaceVariant, style = text(12.5))
        }
        RoundButton(R.drawable.ic_close, "Close", onClose)
    }
}

@Composable
fun RoundButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick) {
        Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), Alignment.Center) {
            Icon(painterResource(icon), label, Modifier.size(16.dp))
        }
    }
}

// ---- Building blocks

val GAP = 2.dp

@Composable
fun Heading(words: String, modifier: Modifier = Modifier) = Text(
    words,
    modifier.semantics { heading() },
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = text(12, FontWeight.SemiBold),
)

@Composable
fun Group(heading: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Heading(heading, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp))
        content()
    }
}

@Composable
fun Rows(content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(GAP), content = content)

/** Rounder on the outside of a group of rows than between them. */
private fun rowShape(row: Int, of: Int): RoundedCornerShape {
    val top = if (row == 0) 20.dp else 4.dp
    val bottom = if (row == of - 1) 20.dp else 4.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

/** What happens when it's tapped is in [modifier]. A [chosen] row has a yellow edge. One that's [high] stands out a little. */
@Composable
fun OneRow(
    row: Int,
    of: Int,
    modifier: Modifier = Modifier,
    chosen: Boolean = false,
    high: Boolean = chosen,
    content: @Composable RowScope.() -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(rowShape(row, of))
            .background(if (high) colours.surfaceContainerHigh else colours.surfaceBright)
            .drawWithContent {
                drawContent()
                if (chosen) drawRect(Yellow, size = Size(3.dp.toPx(), size.height))
            }
            .then(modifier)
            .heightIn(min = 46.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
        content,
    )
}

@Composable
fun LinkRow(label: String, row: Int = 0, of: Int = 1, enabled: Boolean = true, onClick: () -> Unit) {
    OneRow(row, of, Modifier.clickable(enabled, role = Role.Button, onClick = onClick)) {
        val colour = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)
        Text(label, Modifier.weight(1f), color = colour, style = text(13.5, FontWeight.Medium))
        Next()
    }
}

@Composable
private fun Next() = Icon(
    painterResource(R.drawable.ic_next),
    contentDescription = null,
    Modifier.size(18.dp),
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun QuietButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    strong: Boolean = false,
    onClick: () -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    Button(
        onClick,
        modifier.heightIn(min = 42.dp),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (strong) colours.surfaceContainerHigh else colours.surfaceBright,
            contentColor = colours.onSurface,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp),
    ) { Text(label, style = text(12.5, if (strong) FontWeight.SemiBold else FontWeight.Medium)) }
}
