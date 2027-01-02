package au.buzzmoody.overhead

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something that's being looked up, and whether it's [done]. With no [value] then, there isn't one, or it couldn't be reached. */
private class Lookup<T>(val value: T? = null, val done: Boolean = false, val failed: Boolean = false)

/** Looks something up in the background, again only when the [key] changes. */
@Composable
private fun <T : Any> lookUp(key: Any?, get: () -> T?): Lookup<T> {
    var result by remember(key) { mutableStateOf(Lookup<T>()) }
    LaunchedEffect(key) {
        result = withContext(Dispatchers.IO) {
            try {
                Lookup(get(), done = true)
            } catch (e: IOException) {
                Log.w("Overhead", "Couldn't get all the details", e)
                Lookup(done = true, failed = true)
            }
        }
    }
    return result
}

/** Everything about one aircraft: its photo, where it's going, what it's doing and what it is. */
@Composable
fun DetailsPopup(screen: Screen, details: Details, sheet: Boolean, onMap: () -> Unit) {
    val context = LocalContext.current
    val hex = details.hex
    val photo = lookUp(hex) { Photos.largeOf(hex) }
    val leg = lookUp(hex to details.callsign) { RouteBook.of(context).legFor(details.plane) }
    // One from an earlier alert could be anywhere by now.
    val now = if (details.alert == null) null else lookUp(hex) { AdsbFi.plane(hex) }
    val plane = details.plane.knowing(now?.value)
    val facts = factsAbout(plane)
    val visits = remember(context) { PastAlerts.of(context) }.follow(plane.registration) { allFor(hex, plane.registration) }

    Popup(details.name, sheet, onClose = { screen.showDetails(null) }, under = plane.summary(facts)) {
        Everything(screen, details, plane, photo, leg, now, facts, visits)
        Buttons(details, onMap)
    }
}

@Composable
private fun ColumnScope.Everything(
    screen: Screen,
    details: Details,
    plane: Plane,
    photo: Lookup<LargePhoto>,
    leg: Lookup<Leg>,
    now: Lookup<Plane>?,
    facts: Facts,
    visits: List<PastAlert>?,
) {
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    Column(Modifier.weight(1f, fill = false).verticalScroll(scroll), Arrangement.spacedBy(14.dp)) {
        PhotoOf(details, photo)
        Group("Where it's going") {
            // Only on the line if it's still on that flight.
            val flying = now?.value?.takeIf { it.callsign == details.callsign } ?: details.sighting?.plane
            Route(details, leg, flying)
        }
        val sighting = details.sighting
        if (sighting != null) {
            Group(if (details.current) "Right now" else "When it was last seen") { Facts(sighting.doing()) }
        }
        details.alert?.let { alert ->
            val day = dayOf(alert.at, screen.today).takeUnless { it == "Today" }
            Group("When it alerted · ${listOfNotNull(day, clock(alert.at)).joinToString(", ")}") { Facts(details.alertSaid()) }
        }
        if (visits != null) {
            OtherVisits(screen, details.others(visits, screen.now)) {
                screen.showAlert(it)
                // What the alert said is further up.
                scope.launch { scroll.animateScrollTo(0) }
            }
        }
        if (sighting == null) Group("Right now") { Now(now, screen.nearby?.here) }
        Group("The aircraft") { Facts(plane.identity(facts, screen.today.year)) }
    }
}

@Composable
private fun Buttons(details: Details, onMap: () -> Unit) {
    val links = LocalUriHandler.current
    Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
        if (details.current) QuietButton("Show on the map", Modifier.weight(1f), strong = true, onClick = onMap)
        QuietButton("Open on ADS-B Exchange", Modifier.weight(1f), strong = true) { links.openUri(details.link) }
    }
}

/** With what it sends [now] for whatever the alert didn't say. */
private fun Plane.knowing(now: Plane?) = copy(
    registration = registration ?: now?.registration,
    owner = owner ?: now?.owner,
    typeCode = typeCode ?: now?.typeCode,
    built = built ?: now?.built,
)

@Composable
private fun factsAbout(plane: Plane): Facts {
    val context = LocalContext.current
    val book = remember(context) { FactBook(File(context.cacheDir, "facts")) }
    // One at a time, so that one that can't be reached doesn't hide the rest.
    val airline = lookUp(plane.airline) { plane.airline?.let(book::airline) }
    val engines = lookUp(plane.typeCode) { plane.typeCode?.let(book::engines) }
    val country = lookUp(plane.hex) { book.country(plane.hex) }
    val owner = lookUp(plane.hex) { Photos.ownerOf(plane.hex) }
    return Facts(airline.value, owner.value, engines.value, country.value)
}

@Composable
private fun PhotoOf(details: Details, photo: Lookup<LargePhoto>) {
    val links = LocalUriHandler.current
    val large = photo.value
    if (photo.done && large == null) return
    Column {
        val shape = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        if (large == null) {
            // So that the rest doesn't move down once it's here.
            Box(shape.aspectRatio(USUAL_ASPECT))
        } else {
            val page = large.photo.link
            Image(
                large.picture.asImageBitmap(),
                "Photo of ${details.name}",
                shape
                    .aspectRatio((large.picture.width.toFloat() / large.picture.height).coerceAtLeast(4 / 3f))
                    .clickable(enabled = page != null, onClickLabel = "Open the photo's page") { page?.let(links::openUri) },
                contentScale = ContentScale.Fit,
            )
        }
        if (large != null) PhotoCredit(large.photo, "Photo", Modifier.padding(horizontal = 12.dp))
    }
}

private const val USUAL_ASPECT = 1.5f

/** Both airports, with the plane between them if it's [flying]. */
@Composable
private fun Route(details: Details, lookup: Lookup<Leg>, flying: Plane?) {
    val leg = lookup.value
    if (leg == null) {
        val to = details.alert?.destination
        Nothing(
            when {
                !lookup.done -> "Looking it up"
                to != null -> "To $to"
                lookup.failed -> "Couldn't look up its route"
                details.plane.airline != null -> "No route is listed for ${details.callsign}"
                else -> "It has no published route"
            },
        )
        return
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceBright, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(leg.from.ticketCode ?: leg.from.code, style = title(20))
            Line(flying?.let { leg.progress(it.position) }, details.plane.shape, Modifier.weight(1f).padding(horizontal = 12.dp))
            Text(leg.to.ticketCode ?: leg.to.code, style = title(20))
        }
        Row(Modifier.padding(top = 2.dp), Arrangement.spacedBy(12.dp)) {
            Text(leg.from.place, Modifier.weight(1f), style = text(12.5, FontWeight.Medium))
            Text(leg.to.place, Modifier.weight(1f), textAlign = TextAlign.End, style = text(12.5, FontWeight.Medium))
        }
        if (flying != null) {
            Text(
                leg.soFar(flying),
                Modifier.fillMaxWidth().padding(top = 8.dp),
                color = muted,
                textAlign = TextAlign.Center,
                style = text(11.5),
            )
        }
    }
}

/** Solid as far as it has flown, then dots, like a course on the map. */
@Composable
private fun Line(progress: Float?, shape: Shape, modifier: Modifier) {
    val colour = MaterialTheme.colorScheme.onSurface
    val faint = MaterialTheme.colorScheme.outline
    BoxWithConstraints(modifier.height(PLANE), Alignment.CenterStart) {
        val at = (maxWidth - PLANE) * (progress ?: 0f)
        Canvas(Modifier.fillMaxSize()) {
            val wide = 2.dp.toPx()
            val dots = PathEffect.dashPathEffect(floatArrayOf(0.1f, 3 * wide))
            val middle = size.height / 2
            val gap = 2.dp.toPx()
            val start = if (progress == null) 0f else at.toPx() + PLANE.toPx() + gap
            if (progress != null && at.toPx() > gap) {
                drawLine(colour, Offset(0f, middle), Offset(at.toPx() - gap, middle), wide, StrokeCap.Round)
            }
            if (start < size.width) {
                drawLine(faint, Offset(start, middle), Offset(size.width, middle), wide, StrokeCap.Round, dots)
            }
        }
        if (progress != null) {
            Icon(
                painterResource(shape.icon),
                contentDescription = null,
                Modifier.offset(x = at).size(PLANE).rotate(90f),
                tint = colour,
            )
        }
    }
}

private val PLANE: Dp = 22.dp

/** Where one from an earlier alert is now. */
@Composable
private fun Now(lookup: Lookup<Plane>?, here: Position?) {
    val plane = lookup?.value
    when {
        plane != null -> Facts(plane.doing(here))
        lookup?.done != true -> Nothing("Looking for it")
        lookup.failed -> Nothing("Couldn't check where it is now")
        else -> Nothing("Not in the air, or too far from a receiver")
    }
}

/** The other times it has been over you. Tapping one shows that one instead. */
@Composable
private fun OtherVisits(screen: Screen, others: List<PastAlert>, onTap: (PastAlert) -> Unit) {
    val count = if (others.isEmpty()) "" else " · %,d".format(Locale.ENGLISH, others.size)
    Group("Other times over you$count") {
        if (others.isEmpty()) Nothing("None yet")
        var most by rememberSaveable { mutableIntStateOf(OTHERS_AT_FIRST) }
        val shown = others.take(most)
        val more = minOf(others.size - shown.size, OTHERS_MORE)
        val rows = shown.size + if (more > 0) 1 else 0
        Rows {
            shown.forEachIndexed { i, alert ->
                OneRow(i, rows, Modifier.clickable(onClickLabel = "See what it was doing") { onTap(alert) }) {
                    Column(Modifier.weight(1f)) {
                        Text(dayOf(alert.at, screen.today), style = text(13, FontWeight.SemiBold))
                        Text(
                            alert.details(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = text(11),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(clock(alert.at), style = title(12.5))
                }
            }
            if (more > 0) LinkRow("Show $more more", shown.size, rows) { most += OTHERS_MORE }
        }
    }
}

private const val OTHERS_AT_FIRST = 3
private const val OTHERS_MORE = 50

/** Two to a row. */
@Composable
private fun Facts(facts: List<Fact>) = Rows {
    val rows = facts.inRows()
    rows.forEachIndexed { i, row ->
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(GAP)) {
            row.forEachIndexed { j, fact ->
                Tile(fact, tileShape(top = i == 0, bottom = i == rows.lastIndex, start = j == 0, end = j == row.lastIndex), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Tile(fact: Fact, shape: RoundedCornerShape, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceBright, shape)
            // Read out together.
            .semantics(mergeDescendants = true) { }
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(fact.label, color = muted, style = text(11))
        Text(fact.value, Modifier.padding(top = 1.dp), style = if (fact.wide) text(13.5, FontWeight.SemiBold) else title(14))
        if (fact.note != null) Text(fact.note, Modifier.padding(top = 1.dp), color = muted, style = text(11))
    }
}

/** Rounder in the corners of the whole group than between the tiles. */
private fun tileShape(top: Boolean, bottom: Boolean, start: Boolean, end: Boolean): RoundedCornerShape {
    fun corner(outside: Boolean) = if (outside) 20.dp else 4.dp
    return RoundedCornerShape(corner(top && start), corner(top && end), corner(bottom && end), corner(bottom && start))
}
