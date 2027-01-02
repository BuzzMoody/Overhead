package au.buzzmoody.overhead

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.ZoneId

const val EARLIER_HEADING = "Earlier"

/** The latest few alerts. Nothing at all if it isn't watching and there haven't been any. */
@Composable
fun Earlier(screen: Screen, most: Int, onShowAll: () -> Unit) {
    if (!screen.hasEarlier) return
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Heading(EARLIER_HEADING, Modifier.weight(1f).padding(vertical = 3.dp))
            // Also when there are none in the last 12 hours, as that's where to change it to 24.
            if (screen.past.isNotEmpty()) ShowAll(onShowAll)
        }
        val latest = screen.earlier.take(most)
        if (latest.isEmpty()) NoAlerts(screen)
        Rows { latest.forEachIndexed { i, alert -> AlertRow(screen, alert, i, latest.size) } }
    }
}

/** All of them, or the ones that were looked for, and it scrolls. */
@Composable
fun EarlierList(screen: Screen, search: Search, onSearch: (Search) -> Unit) {
    val list = rememberLazyListState()
    HideKeyboardOnDrag(list)
    // While looking for something, it stays as tall as it was, so that what's being tapped doesn't move.
    var tallest by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    Column {
        if (screen.past.isNotEmpty()) {
            SearchBox(search) {
                onSearch(it)
                // Otherwise it stays at the alert that was at the top.
                list.requestScrollToItem(0)
            }
        }
        Hours(screen, "${screen.count(search)} ${if (screen.earlier.size == 1) "alert" else "alerts"}")
        LazyColumn(
            Modifier
                .onSizeChanged { if (search.isEmpty) tallest = maxOf(tallest, with(density) { it.height.toDp() }) }
                .heightIn(min = if (search.isEmpty) 0.dp else tallest),
            list,
            verticalArrangement = Arrangement.spacedBy(GAP),
        ) { earlier(screen, search) }
    }
}

/** Such as "13", or "2 of 13" while looking for something. */
fun Screen.count(search: Search) =
    if (search.isEmpty) "${earlier.size}" else "${earlier.count(search::finds)} of ${earlier.size}"

/** What to look for, in words or by type. */
@Composable
fun SearchBox(search: Search, modifier: Modifier = Modifier, onSearch: (Search) -> Unit) {
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        SearchField(search.words) { onSearch(search.copy(words = it)) }
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
            for (type in AircraftType.entries) {
                val on = type in search.types
                TypeChip(type, on) { onSearch(search.copy(types = if (on) search.types - type else search.types + type)) }
            }
        }
    }
}

@Composable
private fun SearchField(words: String, onChange: (String) -> Unit) {
    val colours = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val typed = rememberTextFieldState(words)
    val change by rememberUpdatedState { new: String -> if (new != words) onChange(new) }
    LaunchedEffect(typed) { snapshotFlow { typed.text.toString() }.collect { change(it) } }
    BasicTextField(
        typed,
        Modifier.fillMaxWidth().semantics { contentDescription = "Search past alerts" },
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
                if (typed.text.isNotEmpty()) {
                    IconButton({ typed.clearText() }) { Icon(painterResource(R.drawable.ic_close), "Clear", Modifier.size(18.dp)) }
                }
            }
        },
    )
}

@Composable
private fun TypeChip(type: AircraftType, on: Boolean, onClick: () -> Unit) {
    val colours = MaterialTheme.colorScheme
    // It can still be touched a little above and below.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
        FilterChip(
            on,
            onClick,
            label = { Text(type.label, style = text(12.5, if (on) FontWeight.SemiBold else FontWeight.Medium)) },
            leadingIcon = { Icon(painterResource(type.icon), contentDescription = null, Modifier.size(16.dp)) },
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
val SearchSaver = listSaver<Search, String>(
    save = { search -> listOf(search.words) + search.types.map { it.name } },
    restore = { saved -> Search(saved.first(), saved.drop(1).map(AircraftType::valueOf).toSet()) },
)

/** What to call the list, and how far back it goes. */
@Composable
fun Hours(screen: Screen, heading: String) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Heading(heading, Modifier.weight(1f))
        SmallOneOf(HOURS, screen.settings.earlierHours, MaterialTheme.colorScheme.surfaceBright) { hours ->
            screen.update { it.copy(earlierHours = hours) }
        }
    }
}

private val HOURS = listOf(12 to "12 h", 24 to "24 h")

/** With [narrow], there's only room for how long ago they were, and that goes under the name. */
fun LazyListScope.earlier(screen: Screen, search: Search, narrow: Boolean = false) {
    val found = screen.earlier.filter(search::finds)
    if (found.isEmpty()) item { if (screen.earlier.isEmpty()) NoAlerts(screen) else Nothing("No alerts match") }
    for ((day, alerts) in found.byDay(screen.now)) {
        item(key = day) { Heading(day, Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp)) }
        itemsIndexed(alerts, key = { _, it -> "${it.hex} ${it.at}" }) { i, alert ->
            AlertRow(screen, alert, i, alerts.size, clock = !narrow, narrow)
        }
    }
}

@Composable
private fun NoAlerts(screen: Screen) = Nothing("No alerts in the last ${screen.settings.earlierHours} hours")

/** With the [clock], it also says what time the alert was. */
@Composable
private fun AlertRow(screen: Screen, alert: PastAlert, row: Int, of: Int, clock: Boolean = false, narrow: Boolean = false) {
    val links = LocalUriHandler.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ago = ago(alert.at, screen.now)
    OneRow(row, of, Modifier.clickable(onClickLabel = "Open on ADS-B Exchange") { links.openUri(alert.link) }) {
        Icon(painterResource(alert.shape.icon), contentDescription = null, Modifier.size(19.dp))
        Column(Modifier.weight(1f)) {
            NameAndRegistration(alert.name, alert.registration, text(13, FontWeight.SemiBold))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    alert.details(short = narrow),
                    Modifier.weight(1f).alignByBaseline(),
                    color = muted,
                    style = text(11),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (narrow) Text(ago, Modifier.alignByBaseline(), style = title(12))
            }
        }
        if (!narrow) Column(horizontalAlignment = Alignment.End) {
            Text(ago, style = title(12.5))
            if (clock) {
                Text(clock(LocalTime.ofInstant(alert.at, ZoneId.systemDefault())), color = muted, style = text(11))
            }
        }
    }
}
