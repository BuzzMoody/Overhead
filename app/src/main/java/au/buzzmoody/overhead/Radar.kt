package au.buzzmoody.overhead

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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

/** You in the middle, with the planes around you. Tap one to see more about it. */
@Composable
fun Radar(screen: Screen, modifier: Modifier, corners: Dp) {
    val nearby = screen.nearby
    val settings = screen.settings
    val night = isSystemInDarkTheme()
    val context = LocalContext.current
    val courses = remember(context) { CourseMap(context) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier
            .clip(RoundedCornerShape(corners))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .onSizeChanged { size = it },
    ) {
        var credited: MapKind? = null
        if (nearby != null && size != IntSize.Zero) {
            val density = LocalDensity.current.density
            val radar = RadarFrame(size.width.toFloat(), size.height.toFloat(), density, settings.furthestKm)
            val map = mapFor(radar, nearby.here, settings.map)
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
                drawIntoCanvas { courses.radar(it.nativeCanvas, radar, nearby, settings, screen.chosen, map, night) }
            }
            credited = map?.background?.kind
        }
        screen.chosen?.let { Chosen(it, onClose = { screen.choose(null) }) }
        Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            MapKinds(settings.map) { kind -> screen.update { it.copy(map = kind) } }
            Box(Modifier.weight(1f).padding(bottom = 8.dp), Alignment.BottomEnd) { credited?.let { Credit(it) } }
        }
    }
}

/** The map for behind the planes. Until it's ready, that's the last one, or null if there hasn't been one. */
@Composable
private fun mapFor(radar: RadarFrame, here: Position, kind: MapKind): RadarMap? {
    val context = LocalContext.current
    var map by remember { mutableStateOf<RadarMap?>(null) }
    LaunchedEffect(here, radar.width, radar.height, radar.pixelsPerKm, kind) {
        // Wait for the slider to stop, or the phone to finish unfolding.
        delay(300.milliseconds)
        map = withContext(Dispatchers.IO) {
            try {
                val scale = radar.pixelsPerKm
                val width = radar.width.roundToInt()
                RadarMap(Maps(context).around(here, width, radar.height.roundToInt(), scale.toDouble(), kind), here, scale)
            } catch (e: IOException) {
                Log.w("Overhead", "Couldn't get the map", e)
                null
            }
        } ?: map
    }
    return map
}

private val MAPS = listOf(MapKind.STREETS to "Streets", MapKind.SATELLITE to "Satellite")

/** Taller than it looks, so that it's easy to tap. */
@Composable
private fun MapKinds(chosen: MapKind, onChoose: (MapKind) -> Unit) {
    val colours = MaterialTheme.colorScheme
    Box(Modifier.height(48.dp), Alignment.Center) {
        Box(Modifier.matchParentSize().padding(vertical = 7.dp).shadow(3.dp, CircleShape).background(floating(), CircleShape))
        Row(Modifier.padding(horizontal = 3.dp).selectableGroup()) {
            for ((kind, label) in MAPS) {
                val on = kind == chosen
                Box(
                    Modifier
                        .height(48.dp)
                        .selectable(on, interactionSource = null, indication = null, role = Role.RadioButton) { onChoose(kind) },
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

/** The plane that was picked, over the top of the map. */
@Composable
private fun Chosen(sighting: Sighting, onClose: () -> Unit) {
    val links = LocalUriHandler.current
    val colours = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(10.dp)
            .widthIn(max = 330.dp)
            .fillMaxWidth()
            .shadow(3.dp, RoundedCornerShape(16.dp))
            .background(floating(), RoundedCornerShape(16.dp))
            .padding(start = 12.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).background(Yellow, RoundedCornerShape(10.dp)), Alignment.Center) {
            Icon(painterResource(sighting.plane.shape.icon), contentDescription = null, Modifier.size(18.dp), tint = Ink)
        }
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    sighting.plane.name,
                    Modifier.weight(1f).alignByBaseline(),
                    style = text(12.5, FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(sighting.away, Modifier.alignByBaseline(), style = title(12))
            }
            Text(
                listOfNotNull(sighting.plane.callsign, sighting.whereToLook).joinToString(" · "),
                color = colours.onSurfaceVariant,
                style = text(11),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton({ links.openUri(sighting.plane.link) }, Modifier.size(44.dp)) {
            Box(Modifier.size(28.dp).background(colours.surfaceContainerHigh, CircleShape), Alignment.Center) {
                Icon(painterResource(R.drawable.ic_open), "Open on ADS-B Exchange", Modifier.size(15.dp), tint = colours.onSurface)
            }
        }
        IconButton(onClose, Modifier.size(width = 36.dp, height = 44.dp)) {
            Icon(painterResource(R.drawable.ic_close), "Close", Modifier.size(16.dp), tint = colours.onSurfaceVariant)
        }
    }
}

/** For things on top of the map. */
@Composable
private fun floating() = MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.94f)
