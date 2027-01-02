package au.buzzmoody.overhead

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature

enum class Arranged {
    /** One column that scrolls. */
    PHONE,

    /** The map on the left half and the settings on the right, such as on an open Fold. */
    BOOK,

    /** A Fold that's half open on a table: the map stands up, and the settings lie flat. */
    TABLETOP,

    /** The map, with the settings and the list taking turns beside it. */
    WIDE,

    /** The list, the map and the settings side by side. */
    WIDEST,

    /** The map across the top, and the rest in two columns under it. */
    TALL,
}

/** Sizes are in dp. */
fun arranged(width: Float, height: Float, folds: Boolean, standing: Boolean): Arranged = when {
    width < 600 -> Arranged.PHONE
    standing -> Arranged.TABLETOP
    folds || width / height in 0.8f..1.25f -> Arranged.BOOK
    height > width -> Arranged.TALL
    width >= 1200 -> Arranged.WIDEST
    else -> Arranged.WIDE
}

/** What opens over the screen. */
private enum class Opened { SOURCES, NEARBY, EARLIER }

@Composable
fun Layouts(screen: Screen, fold: FoldingFeature?) {
    var opened by rememberSaveable { mutableStateOf<Opened?>(null) }
    val showSources = { opened = Opened.SOURCES }
    val showNearby = { opened = Opened.NEARBY }
    // Kept here so that it's still there after folding or unfolding.
    var look by rememberSaveable(stateSaver = LookSaver) { mutableStateOf(Look()) }
    val listed = listed(screen, look) { look = it }
    val showEarlier = {
        look = Look()
        opened = Opened.EARLIER
    }
    // So that it doesn't cover the map.
    LaunchedEffect(screen.tapped) { if (screen.tapped != null) opened = null }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints {
            val standing = fold?.state == FoldingFeature.State.HALF_OPENED &&
                fold.orientation == FoldingFeature.Orientation.HORIZONTAL
            val arranged = arranged(maxWidth.value, maxHeight.value, fold != null, standing)
            val edges = WindowInsets.safeDrawing
            Box(Modifier.windowInsetsPadding(edges.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))) {
                val bottom = edges.asPaddingValues().calculateBottomPadding().coerceAtLeast(16.dp)
                when (arranged) {
                    Arranged.PHONE -> Phone(screen, bottom, showNearby, showEarlier, showSources)
                    Arranged.BOOK -> Book(screen, bottom, showNearby, showEarlier, showSources)
                    Arranged.TABLETOP -> {
                        val top = edges.asPaddingValues().calculateTopPadding()
                        val crease = with(LocalDensity.current) { (fold?.bounds?.centerY() ?: 0).toDp() }
                        Tabletop(screen, bottom, crease - top, showEarlier, showSources)
                    }
                    Arranged.WIDE -> Wide(screen, bottom, listed, showSources)
                    Arranged.WIDEST -> Widest(screen, bottom, listed, showSources)
                    Arranged.TALL -> Tall(screen, bottom, showNearby, showEarlier, showSources)
                }
            }
            when (opened) {
                Opened.SOURCES -> Popup(SOURCES_HEADING, sheet = arranged == Arranged.PHONE, { opened = null }) { SourceList() }
                Opened.NEARBY -> Popup(
                    "In range · ${screen.inRange.size}",
                    sheet = arranged == Arranged.PHONE,
                    onClose = { opened = null },
                ) {
                    PlaneList(screen)
                    Hint("Tap an aircraft to see its details.")
                }
                Opened.EARLIER -> Popup(
                    EARLIER_HEADING,
                    sheet = arranged == Arranged.PHONE,
                    onClose = { opened = null },
                    top = {
                        EarlierTop(listed, screen.today, heading = {
                            Text(EARLIER_HEADING, it.padding(start = 4.dp).semantics { heading() }, style = title(18))
                        }) { opened = null }
                    },
                ) { EarlierList(screen, listed) }
                null -> {}
            }
            // Over the list it's from, so that closing it goes back there.
            screen.details?.let { details ->
                key(details.hex) {
                    DetailsPopup(screen, details, sheet = arranged == Arranged.PHONE, onMap = {
                        opened = null
                        if (screen.chosen?.plane?.hex != details.hex) screen.choose(details.hex)
                        screen.showDetails(null)
                    })
                }
            }
        }
    }
}

@Composable
private fun Phone(screen: Screen, bottom: Dp, showNearby: () -> Unit, showEarlier: () -> Unit, showSources: () -> Unit) {
    val scroll = rememberScrollState()
    // Up to the map.
    LaunchedEffect(screen.tapped) { if (screen.tapped != null) scroll.animateScrollTo(0) }
    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 10.dp),
            Arrangement.SpaceBetween,
            Alignment.CenterVertically,
        ) {
            Text("Overhead", style = title(24))
            Mark(26.dp)
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(start = 14.dp, end = 14.dp, bottom = bottom + 12.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            screen.notices()
            Hero(screen) {
                Radar(screen, Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp).fillMaxWidth(), 22.dp, aspect = 4 / 3f)
                Summary(screen, showNearby)
            }
            Earlier(screen, most = 3, showEarlier)
            HowClose(screen, small = true)
            Sounds(screen)
            AfterSunset(screen)
            Rows {
                LinkRow("Send an example alert", 0, 2, enabled = screen.canAlert, onClick = screen.sendExample)
                LinkRow(SOURCES_HEADING, 1, 2, onClick = showSources)
            }
        }
    }
}

@Composable
private fun Book(screen: Screen, bottom: Dp, showNearby: () -> Unit, showEarlier: () -> Unit, showSources: () -> Unit) {
    Column {
        TopBar(screen, example = false)
        // The halves are the same width, so that the gap is where the screen folds.
        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = bottom), Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(12.dp)) {
                RadarOrPaused(screen, Modifier.weight(1f).fillMaxWidth(), 24.dp, tall = true)
                if (screen.settings.on) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 10.dp),
                            Arrangement.SpaceBetween,
                            Alignment.CenterVertically,
                        ) {
                            Heading("In range · ${screen.inRange.size}", Modifier.weight(1f))
                            ShowAll(showNearby)
                        }
                        ShortPlaneList(screen, most = 2)
                    }
                }
            }
            Settled(
                Modifier.weight(1f),
                bottom = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuietButton("Example alert", Modifier.weight(1f), screen.canAlert, strong = true, onClick = screen.sendExample)
                        QuietButton("Sources", Modifier.weight(1f), onClick = showSources)
                    }
                },
            ) {
                screen.notices()
                HowClose(screen)
                Sounds(screen)
                AfterSunset(screen)
                Earlier(screen, most = 4, showEarlier)
            }
        }
    }
}

@Composable
private fun Tabletop(screen: Screen, bottom: Dp, crease: Dp, showEarlier: () -> Unit, showSources: () -> Unit) {
    Column {
        Column(Modifier.height(crease - CREASE / 2)) {
            TopBar(screen, example = true, small = true)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp)) {
                RadarOrPaused(screen, Modifier.weight(1f).fillMaxWidth(), 22.dp, tall = false)
                if (screen.settings.on) UnderMap(screen, strong = true)
            }
        }
        Spacer(Modifier.height(CREASE))
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottom), Arrangement.spacedBy(14.dp)) {
            Settled(Modifier.weight(1f), gap = 10.dp) {
                screen.notices()
                Sounds(screen)
                Distances(screen, small = true)
            }
            Settled(Modifier.weight(1f), gap = 10.dp, bottom = { LinkRow(SOURCES_HEADING, onClick = showSources) }) {
                AfterSunset(screen)
                Earlier(screen, most = 2, showEarlier)
            }
        }
    }
}

/** Kept clear, as it's hard to touch. */
private val CREASE = 22.dp

@Composable
private fun Wide(screen: Screen, bottom: Dp, listed: Listed, showSources: () -> Unit) {
    var side by rememberSaveable { mutableStateOf(Side.RULES) }
    Column {
        TopBar(screen, example = true)
        Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = bottom), Arrangement.spacedBy(18.dp)) {
            RadarOrPaused(screen, Modifier.weight(1f).fillMaxHeight(), 24.dp, tall = false)
            Column(Modifier.width(SIDE), Arrangement.spacedBy(12.dp)) {
                OneOf(
                    listOf(
                        Side.RULES to "Rules",
                        Side.NEARBY to "In range · ${screen.inRange.size}",
                        Side.EARLIER to EARLIER_HEADING,
                    ),
                    side,
                ) { side = it }
                when (side) {
                    Side.NEARBY -> PlaneList(screen)
                    Side.EARLIER -> Column {
                        EarlierTop(listed, screen.today, heading = { Heading(EARLIER_HEADING, it.padding(start = 12.dp)) })
                        EarlierList(screen, listed)
                    }
                    Side.RULES -> Settled(gap = 14.dp) {
                        screen.notices()
                        Distances(screen, small = true)
                        Sounds(screen)
                        AfterSunset(screen)
                        LinkRow(SOURCES_HEADING, onClick = showSources)
                    }
                }
            }
        }
    }
}

/** What's beside the map when there's only room for one thing. */
private enum class Side { RULES, NEARBY, EARLIER }

/** Wide enough for the settings, however wide the screen is. */
private val SIDE = 324.dp

@Composable
private fun Widest(screen: Screen, bottom: Dp, listed: Listed, showSources: () -> Unit) {
    Column {
        TopBar(screen, example = true)
        Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = bottom), Arrangement.spacedBy(18.dp)) {
            if (screen.hasEarlier) {
                val list = rememberLazyListState()
                HideKeyboardOnDrag(list)
                val lines = lines(screen, listed)
                LazyColumn(Modifier.width(262.dp).fillMaxHeight(), list, verticalArrangement = Arrangement.spacedBy(GAP)) {
                    if (screen.settings.on) {
                        item { Heading("In range · ${screen.inRange.size}", Modifier.padding(start = 12.dp, bottom = 8.dp)) }
                        inRange(screen)
                    }
                    item { EarlierTop(listed, screen.today, heading = { Heading(EARLIER_HEADING, it.padding(start = 12.dp)) }) }
                    if (listed.look.words == null) {
                        item { DayBars(listed, screen.today) }
                        item { DayRow(listed, screen.today) }
                    }
                    if (listed.day?.since != null) item { TypeChips(listed) }
                    lines(lines, screen, narrow = true)
                }
            }
            RadarOrPaused(screen, Modifier.weight(1f).fillMaxHeight(), 26.dp, tall = true)
            Settled(Modifier.width(SIDE), gap = 15.dp, bottom = { LinkRow(SOURCES_HEADING, onClick = showSources) }) {
                screen.notices()
                HowClose(screen)
                Sounds(screen)
                AfterSunset(screen)
            }
        }
    }
}

@Composable
private fun Tall(screen: Screen, bottom: Dp, showNearby: () -> Unit, showEarlier: () -> Unit, showSources: () -> Unit) {
    Column {
        TopBar(screen, example = true, small = true)
        Column(Modifier.weight(0.45f).padding(start = 18.dp, end = 18.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
            RadarOrPaused(screen, Modifier.weight(1f).fillMaxWidth(), 24.dp, tall = false)
            if (screen.settings.on) UnderMap(screen, strong = false)
        }
        Column(
            Modifier
                .weight(0.55f)
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottom),
            Arrangement.spacedBy(14.dp),
        ) {
            screen.notices()
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) {
                    HowClose(screen, small = true)
                    Sounds(screen)
                    LinkRow(SOURCES_HEADING, onClick = showSources)
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(14.dp)) {
                    AfterSunset(screen)
                    if (screen.settings.on) {
                        Group("In range · ${screen.inRange.size}") {
                            ShortPlaneList(screen, most = 3)
                            if (screen.inRange.size > 3) ShowAll(showNearby, Modifier.align(Alignment.End))
                        }
                    }
                    Earlier(screen, most = 5, showEarlier)
                }
            }
        }
    }
}

/** Scrolls if it has to. What's in [bottom] stays at the bottom of the screen if there's room. */
@Composable
private fun Settled(
    modifier: Modifier = Modifier,
    gap: Dp = 16.dp,
    bottom: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxHeight()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            Arrangement.SpaceBetween,
        ) {
            Column(Modifier.padding(bottom = gap), Arrangement.spacedBy(gap), content = content)
            bottom()
        }
    }
}

@Composable
private fun TopBar(screen: Screen, example: Boolean, small: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(if (small) PaddingValues(16.dp, 6.dp, 16.dp, 10.dp) else PaddingValues(20.dp, 8.dp, 20.dp, 12.dp)),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Text("Overhead", style = title(if (small) 22 else 24))
        Mark(22.dp)
        // The small bar has this under the map instead.
        val summary = if (small || !screen.settings.on) "" else screen.barSummary
        Text(
            summary,
            Modifier.weight(1f).padding(start = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = text(12),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (example) QuietButton("Example alert", enabled = screen.canAlert, strong = true, onClick = screen.sendExample)
        WatchPill(screen)
    }
}

/** Leans the same way as the one in the README's banner. */
@Composable
private fun Mark(size: Dp) = Icon(painterResource(R.drawable.ic_airliner), contentDescription = null, Modifier.size(size).rotate(-52f))

@Composable
private fun UnderMap(screen: Screen, strong: Boolean) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        val nearby = screen.nearby
        if (nearby == null || screen.problem != null) {
            Text(screen.summary(), color = muted, style = text(12))
        } else {
            Text(
                screen.count(),
                color = if (strong) MaterialTheme.colorScheme.onSurface else muted,
                style = if (strong) title(13.5) else text(12),
            )
            Text("Checked at ${clock(nearby.checked)}", color = muted, style = text(if (strong) 12.5 else 12))
        }
    }
}

@Composable
private fun Hint(words: String) = Text(
    words,
    Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = text(11, FontWeight.Normal),
)
