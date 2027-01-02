package au.buzzmoody.overhead

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The map, or a card that says it's paused. */
@Composable
fun RadarOrPaused(screen: Screen, modifier: Modifier, corners: Dp, tall: Boolean) {
    if (screen.settings.on) {
        Radar(screen, modifier, corners)
        return
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val plane = @Composable { size: Dp ->
        Icon(painterResource(R.drawable.ic_airliner), contentDescription = null, Modifier.size(size).rotate(-52f), tint = muted)
    }
    val title = @Composable { Text("Watching is paused", style = title(18)) }
    Surface(modifier, RoundedCornerShape(corners), MaterialTheme.colorScheme.surfaceBright) {
        if (tall) {
            Column(
                Modifier.padding(32.dp),
                Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                plane(42.dp)
                title()
                Text(
                    "Turn the switch on in the top bar to look for aircraft again.",
                    Modifier.widthIn(max = 240.dp),
                    color = muted,
                    textAlign = TextAlign.Center,
                    style = text(13),
                )
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                plane(36.dp)
                title()
            }
        }
    }
}

/**
 * You in the middle, with the planes around you. Tap one to see more about it. While its photo is open, you're in the
 * middle of what's left of the map. With an [aspect], the map's height comes from its width, and it grows for the photo.
 */
@Composable
fun Radar(screen: Screen, modifier: Modifier, corners: Dp, aspect: Float? = null) {
    val nearby = screen.nearby
    val settings = screen.settings
    val night = isSystemInDarkTheme()
    val context = LocalContext.current
    val courses = remember(context) { CourseMap(context) }
    val hex = screen.chosen?.plane?.hex ?: screen.gone?.hex
    val large = largePhotoOf(hex)
    var header by remember { mutableIntStateOf(0) }
    // Still needed while the map goes back to how it was, when the plane may not be picked any more.
    val room = remember { LastRoom() }
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current.density
        val width = constraints.maxWidth.toFloat()
        val height = if (aspect == null) constraints.maxHeight.toFloat() else width / aspect
        val credit = creditHeight()
        val place = large?.let {
            val shape = it.picture.width.toFloat() / it.picture.height
            PhotoPlace.of(width / density, height / density, header / density, shape, credit, grows = aspect != null)
        }
        val open = screen.photoOpen && place != null
        val opened by animateFloatAsState(if (open) 1f else 0f, tween(350), label = "photo")

        val usual = RadarFrame(width, height, density, settings.furthestKm)
        if (open) {
            room.frame = RadarFrame(
                width,
                height + place.growth * density,
                density,
                settings.furthestKm,
                usual.shortest,
                youX = place.freeX * density,
                youY = place.freeY * density,
            )
        }
        val making = room.frame ?: usual
        val radar = if (opened == 0f) usual else RadarFrame(
            width,
            lerp(usual.height, making.height, opened),
            density,
            settings.furthestKm,
            usual.shortest,
            youX = lerp(usual.youX, making.youX, opened),
            youY = lerp(usual.youY, making.youY, opened),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height((radar.height / density).dp)
                .clip(RoundedCornerShape(corners))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            var credited: MapKind? = null
            if (nearby != null) {
                val maps = mapsFor(if (open) making else usual, nearby.here, settings.map)
                // So that a tap always finds the planes that are showing now.
                val planeAt by rememberUpdatedState { x: Float, y: Float -> radar.planeAt(x, y, nearby)?.plane?.hex }
                val chosen by rememberUpdatedState(screen.chosen?.plane?.hex)
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = "Map of ${screen.count()} of you" }
                        .pointerInput(Unit) {
                            detectTapGestures { at -> screen.choose(planeAt(at.x, at.y).takeIf { it != chosen }) }
                        },
                ) {
                    drawIntoCanvas { courses.radar(it.nativeCanvas, radar, nearby, settings, screen.chosen, maps, night) }
                }
                credited = maps.lastOrNull()?.background?.kind
            }
            if (hex != null) {
                val photo = if (place == null) null else CardPhoto(large, place, open, opened, screen.openPhoto)
                // Its photo was in the alert without a credit, so that's here even if it isn't opened.
                val alerted = hex == Alerts.EXAMPLE.plane.hex || screen.past.orEmpty().any { it.alert.hex == hex }
                val credit = large?.photo?.takeIf { alerted && !open && it.link != null }
                val onClose = { screen.choose(null) }
                val onHeader = { tall: Int -> header = tall }
                screen.chosen?.let {
                    val details = listOfNotNull(it.plane.callsign, it.whereToLook).joinToString(" · ")
                    Chosen(it.plane.shape, it.plane.name, it.away, details, it.plane.link, { screen.showDetails(it.plane.hex) }, photo, credit, onHeader, onClose)
                }
                screen.gone?.let {
                    Chosen(it.shape, it.name, away = null, it.why, it.link, it.alert?.let { past -> { screen.showAlert(past) } }, photo, credit, onHeader, onClose)
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
                SmallOneOf(MAPS, settings.map, floating(), shadow = 3.dp) { kind -> screen.update { it.copy(map = kind) } }
                Box(Modifier.weight(1f).padding(bottom = 8.dp), Alignment.BottomEnd) { credited?.let { Credit(it) } }
            }
        }
    }
}

private class LastRoom(var frame: RadarFrame? = null)

/**
 * The map for behind the planes. Until it's ready, that's the last one, or none if there hasn't been one. The one with you
 * in the middle stays under it, for when a photo closes and the map goes back.
 */
@Composable
private fun mapsFor(radar: RadarFrame, here: Position, kind: MapKind): List<RadarMap> {
    val context = LocalContext.current
    var maps by remember { mutableStateOf(emptyList<RadarMap>()) }
    val at = here.plus(radar.middle)
    LaunchedEffect(at, radar.width, radar.height, radar.pixelsPerKm, kind) {
        // Wait for the slider to stop, or the phone to finish unfolding.
        delay(300.milliseconds)
        val map = withContext(Dispatchers.IO) {
            try {
                val scale = radar.pixelsPerKm
                val width = radar.width.roundToInt()
                RadarMap(Maps(context).around(at, width, radar.height.roundToInt(), scale.toDouble(), kind), at, scale)
            } catch (e: IOException) {
                Log.w("Overhead", "Couldn't get the map", e)
                null
            }
        } ?: return@LaunchedEffect
        val usual = maps.lastOrNull { it.at == here && it.background.kind == kind }
        maps = if (at == here) listOf(map) else listOfNotNull(usual, map)
    }
    return maps
}

private val MAPS = listOf(MapKind.STREETS to "Streets", MapKind.SATELLITE to "Satellite")

/** The maps are free to use as long as they say where they're from. */
@Composable
private fun Credit(kind: MapKind) = Text(
    when (kind) {
        MapKind.STREETS -> "OpenFreeMap © OpenMapTiles\nData from OpenStreetMap"
        MapKind.SATELLITE -> "EOxCloudless by EOX IT Services GmbH. Contains modified Copernicus Sentinel data 2025. " +
            "Names: OpenFreeMap © OpenMapTiles, data from OpenStreetMap."
    },
    Modifier
        .background(floating(), RoundedCornerShape(8.dp))
        .padding(horizontal = 7.dp, vertical = 3.dp),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.End,
    style = text(9),
)

/** The plane that was picked, over the top of the map. Its photo drops down from it, if there is one. */
@Composable
private fun Chosen(
    shape: Shape,
    name: String,
    away: String?,
    details: String,
    link: String,
    onDetails: (() -> Unit)?,
    photo: CardPhoto?,
    credit: Photo?,
    onHeader: (height: Int) -> Unit,
    onClose: () -> Unit,
) {
    val links = LocalUriHandler.current
    val colours = MaterialTheme.colorScheme
    var header by remember { mutableIntStateOf(0) }
    val outline = Dropped(header.toFloat(), (photo?.place?.width ?: 0f).dp, corners = 16.dp)
    Column(
        Modifier
            .padding(PhotoPlace.MARGIN.dp)
            .shadow(3.dp, outline)
            .background(floating(), outline),
    ) {
        Row(
            Modifier
                .onSizeChanged {
                    header = it.height
                    onHeader(it.height)
                }
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .keepsTaps()
                .then(
                    if (photo == null) Modifier else Modifier.clickable(onClickLabel = photo.action) { photo.onOpen(!photo.open) },
                )
                .padding(start = 12.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(32.dp).background(Yellow, RoundedCornerShape(10.dp)), Alignment.Center) {
                Icon(painterResource(shape.icon), contentDescription = null, Modifier.size(18.dp), tint = Ink)
            }
            Column(Modifier.weight(1f).padding(start = 10.dp, top = 6.dp, bottom = 6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        name,
                        Modifier.weight(1f).alignByBaseline(),
                        style = text(12.5, FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (away != null) Text(away, Modifier.alignByBaseline(), style = title(12))
                }
                Text(
                    details,
                    color = colours.onSurfaceVariant,
                    style = text(11),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (credit != null) PhotoCredit(credit, "Alert photo")
            }
            if (photo != null) {
                IconButton({ photo.onOpen(!photo.open) }, Modifier.size(width = 36.dp, height = 44.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_expand),
                        photo.action,
                        Modifier.size(20.dp).rotate(180 * photo.opened),
                        tint = colours.onSurface,
                    )
                }
            }
            IconButton(onDetails ?: { links.openUri(link) }, Modifier.size(width = if (photo == null) 44.dp else 36.dp, height = 44.dp)) {
                Box(Modifier.size(28.dp).background(colours.surfaceContainerHigh, CircleShape), Alignment.Center) {
                    if (onDetails != null) {
                        Icon(painterResource(R.drawable.ic_info), SEE_DETAILS, Modifier.size(20.dp), tint = colours.onSurface)
                    } else {
                        Icon(painterResource(R.drawable.ic_open), "Open on ADS-B Exchange", Modifier.size(15.dp), tint = colours.onSurface)
                    }
                }
            }
            IconButton(onClose, Modifier.size(width = 36.dp, height = 44.dp)) {
                Icon(painterResource(R.drawable.ic_close), "Close", Modifier.size(16.dp), tint = colours.onSurfaceVariant)
            }
        }
        if (photo != null && photo.opened > 0) Box(Modifier.keepsTaps()) { DroppedPhoto(photo, name) }
    }
}

/** So that a tap on the card doesn't pick an aircraft that's behind it. */
private fun Modifier.keepsTaps() = pointerInput(Unit) { detectTapGestures { } }

/** For things on top of the map. */
@Composable
private fun floating() = MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.94f)
