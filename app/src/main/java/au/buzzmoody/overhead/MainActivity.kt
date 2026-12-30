package au.buzzmoody.overhead

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OverheadTheme { MainScreen() }
        }
    }

    override fun onResume() {
        super.onResume()
        // In case Android stopped it, such as after a permission was taken away and given back.
        val settings = SettingsStore.of(this).settings.value
        if (settings.paused || settings.on && Access.of(this).location) WatchService.start(this)
    }
}

/** What Android currently lets the app do. */
private data class Access(val location: Boolean, val always: Boolean, val notifications: Boolean) {
    companion object {
        fun of(context: Context): Access {
            fun has(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            return Access(
                location = has(Manifest.permission.ACCESS_COARSE_LOCATION),
                always = has(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                notifications = has(Manifest.permission.POST_NOTIFICATIONS),
            )
        }
    }
}

@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore.of(context) }
    val settings by store.settings.collectAsStateWithLifecycle()
    val status by WatchService.currentStatus.collectAsStateWithLifecycle()

    var access by remember { mutableStateOf(Access.of(context)) }
    LifecycleResumeEffect(Unit) {
        access = Access.of(context)
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = Access.of(context)
    }

    val nearby by WatchService.currentNearby.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val setup = @Composable {
        UpdateCard()
        if (!access.location || !access.notifications) {
            Setup("Overhead needs your location to find aircraft near you, and to be able to send notifications.") {
                ask.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ),
                )
            }
        } else if (!access.always) {
            Setup("To start by itself after your phone restarts, Overhead needs your location \"all the time\".") {
                ask.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
            }
        }
    }
    val watching = @Composable {
        Watching(settings, status, nearby, enabled = access.location) { on ->
            store.update { it.copy(on = on, paused = false) }
            if (on) WatchService.start(context) else WatchService.stop(context)
        }
    }
    val example = @Composable {
        Button(
            onClick = { scope.launch { sendExample(context.applicationContext, settings.map) } },
            enabled = access.notifications,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        ) { Text("Send an example alert", style = MaterialTheme.typography.bodyLarge) }
    }

    Scaffold { edges ->
        val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(sides)) {
            if (maxWidth >= TWO_PANES) {
                Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(24.dp)) {
                    // Stays put while the other side scrolls, unless it's too tall for the screen.
                    Pane(edges, Modifier.weight(1f)) {
                        Header()
                        setup()
                        watching()
                        example()
                    }
                    Pane(edges, Modifier.weight(1f)) {
                        Choices(settings, store::update)
                        Sources()
                    }
                }
            } else {
                Pane(edges, Modifier.padding(horizontal = 16.dp)) {
                    Header()
                    setup()
                    watching()
                    Choices(settings, store::update)
                    example()
                    Sources()
                }
            }
        }
    }
}

/** The plane is the same colour as the name: white in dark mode, and ink in light mode so that it can be seen. */
@Composable
private fun Header() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Overhead", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
        // Leans the same way as the one in the README's banner.
        Icon(painterResource(R.drawable.ic_airliner), contentDescription = null, Modifier.size(40.dp).rotate(-52f))
    }
}

/** Such as when the Fold is open. */
private val TWO_PANES = 600.dp

/** Scrolls by itself, and behind the bars at the top and bottom of the screen. */
@Composable
private fun Pane(edges: PaddingValues, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(top = edges.calculateTopPadding(), bottom = edges.calculateBottomPadding())
            .padding(vertical = 24.dp),
        Arrangement.spacedBy(24.dp),
        content = content,
    )
}

private suspend fun sendExample(context: Context, kind: MapKind) {
    val extras = withContext(Dispatchers.IO) {
        fun <T> ifOnline(get: () -> T): T? = try {
            get()
        } catch (e: IOException) {
            Log.w("Overhead", "Couldn't get all of the example", e)
            null
        }
        Extras(
            map = ifOnline { Maps(context).behind(Alerts.EXAMPLE, kind) },
            logo = ifOnline { Logos(context).of(Alerts.EXAMPLE.plane) },
        )
    }
    Alerts(context).show(Alerts.EXAMPLE, extras)
}

@Composable
private fun Setup(why: String, onAllow: () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(why)
            Button(onAllow) { Text("Allow") }
        }
    }
}

/** Yellow while it's watching, with the planes around you. */
@Composable
private fun Watching(
    settings: Settings,
    status: String?,
    nearby: Nearby?,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colours = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = if (settings.on) {
            CardDefaults.cardColors(colours.primaryContainer, colours.onPrimaryContainer)
        } else {
            CardDefaults.cardColors(colours.surfaceBright, colours.onSurface)
        },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(settings.on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Watch for aircraft", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Switch(
                settings.on,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colours.onPrimaryContainer,
                    checkedThumbColor = colours.primaryContainer,
                ),
            )
        }
        if (settings.on) {
            NearbyMap(nearby, settings)
            Text(
                status ?: "Starting",
                Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
        } else if (settings.paused) {
            Text(
                "Paused. Turn it on to start again.",
                Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun NearbyMap(nearby: Nearby?, settings: Settings) {
    if (nearby == null) return
    val context = LocalContext.current
    val night = isSystemInDarkTheme()
    val outer = settings.furthestKm
    var map by remember { mutableStateOf<Pair<Int, Background>?>(null) }
    LaunchedEffect(nearby.here, outer, settings.map) {
        // Wait for the slider to stop.
        delay(300.milliseconds)
        val size = CourseMap.NEARBY_SIZE
        val scale = CourseMap.pixelsPerKm(size, outer)
        map = withContext(Dispatchers.IO) {
            try {
                outer to Maps(context).around(nearby.here, size, size, scale, settings.map)
            } catch (e: IOException) {
                Log.w("Overhead", "Couldn't get the map", e)
                null
            }
        }
    }
    val picture = remember(nearby, settings.lowKm, settings.highKm, map, night) {
        CourseMap(context).nearby(nearby, settings, map?.takeIf { it.first == outer }?.second, night).asImageBitmap()
    }
    val count = nearby.planes.size
    Image(
        picture,
        contentDescription = "Map of $count aircraft within $outer km of you",
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(MaterialTheme.shapes.largeIncreased),
    )
}

private const val FURTHEST_KM = 100
private val MAPS = listOf(MapKind.STREETS to "Streets", MapKind.SATELLITE to "Satellite")
private val SOUNDS =
    listOf(AlertSound.GLASS to "Glass", AlertSound.CABIN_CHIME to "Cabin Chime", AlertSound.VIBRATE to "Vibrate")

@Composable
private fun Choices(settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    val context = LocalContext.current
    Group("Map") {
        OneOf(MAPS, settings.map) { map -> update { it.copy(map = map) } }
    }
    Group("Alert sound") {
        OneOf(SOUNDS, settings.sound) { sound ->
            update { it.copy(sound = sound) }
            Alerts(context.applicationContext).choose(sound)
        }
    }
    Group("How close") {
        Distance(0, "Low aircraft", "Under 10,000 ft", settings.lowKm, 2..FURTHEST_KM) { km -> update { it.copy(lowKm = km) } }
        Distance(1, "High aircraft", "10,000 ft and up", settings.highKm, 5..FURTHEST_KM) { km ->
            update { it.copy(highKm = km) }
        }
    }
    Group("After sunset, only alert for") {
        Toggle(0, "Low commercial aircraft", Shape.AIRLINER, settings.nightLowCommercial) { on ->
            update { it.copy(nightLowCommercial = on) }
        }
        Toggle(1, "Military", Shape.MILITARY, settings.nightMilitary) { on -> update { it.copy(nightMilitary = on) } }
        Toggle(2, "Police", Shape.HELICOPTER, settings.nightPolice) { on -> update { it.copy(nightPolice = on) } }
    }
}

@Composable
private fun <T> OneOf(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    BoxWithConstraints {
        // On a narrow phone or with large text, a tick would push the longest label out of its button.
        val tick = maxWidth / options.size >= ROOM_FOR_TICK * LocalDensity.current.fontScale
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (option, label) ->
                SegmentedButton(
                    selected = option == chosen,
                    onClick = { onChoose(option) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                    icon = { if (tick) SegmentedButtonDefaults.Icon(option == chosen) },
                ) { Text(label) }
            }
        }
    }
}

private val ROOM_FOR_TICK = 120.dp

/** One row, which opens the credits for everything the app uses. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sources() {
    var open by rememberSaveable { mutableStateOf(false) }
    SegmentedListItem(
        onClick = { open = true },
        shapes = ListItemDefaults.segmentedShapes(0, 1),
        colors = rowColours(),
        trailingContent = { Icon(painterResource(R.drawable.ic_next), contentDescription = null) },
    ) { Text(SOURCES_HEADING) }
    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
                SourceList()
            }
        }
    }
}

@Composable
private fun SourceList() {
    val links = LocalUriHandler.current
    Group(SOURCES_HEADING) {
        SOURCES.forEachIndexed { i, (what, who, address) ->
            SegmentedListItem(
                onClick = { links.openUri(address) },
                shapes = ListItemDefaults.segmentedShapes(i, SOURCES.size),
                colors = rowColours(),
                supportingContent = { Text(who) },
                trailingContent = { Icon(painterResource(R.drawable.ic_open), contentDescription = "Opens a website") },
            ) { Text(what) }
        }
    }
}

private const val SOURCES_HEADING = "Where it comes from"

private val SOURCES = listOf(
    Triple("Aircraft", "adsb.fi", "https://adsb.fi"),
    Triple("Streets", "OpenFreeMap", "https://openfreemap.org"),
    Triple("Map shapes", "© OpenMapTiles", "https://www.openmaptiles.org"),
    Triple("Map data", "© OpenStreetMap contributors", "https://www.openstreetmap.org/copyright"),
    Triple("Satellite", "EOxCloudless by EOX", "https://cloudless.eox.at"),
    Triple("Photos", "hexdb.io", "https://hexdb.io"),
    Triple("Routes", "Virtual Radar Server", "https://github.com/vradarserver/standing-data"),
    Triple("Airline logos", "Jxck-S on GitHub", "https://github.com/Jxck-S/airline-logos"),
)

@Composable
private fun Group(heading: String, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            heading,
            Modifier.padding(horizontal = 16.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) { rows() }
    }
}

@Composable
private fun rowColours() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)

@Composable
private fun Toggle(row: Int, label: String, shape: Shape, on: Boolean, onChange: (Boolean) -> Unit) {
    val shapes = ListItemDefaults.segmentedShapes(row, 3)
    SegmentedListItem(
        shapes = shapes,
        modifier = Modifier.clip(shapes.shape).toggleable(on, role = Role.Switch, onValueChange = onChange),
        colors = rowColours(),
        leadingContent = { Icon(painterResource(shape.icon), contentDescription = null, Modifier.size(28.dp)) },
        trailingContent = { Switch(on, onCheckedChange = null) },
    ) { Text(label) }
}

@Composable
private fun Distance(row: Int, label: String, height: String, km: Int, range: IntRange, onChange: (Int) -> Unit) {
    SegmentedListItem(ListItemDefaults.segmentedShapes(row, 2), colors = rowColours()) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label)
                    Text(
                        height,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text("$km km", style = MaterialTheme.typography.titleLarge)
            }
            val state = rememberSliderState(km.toFloat(), trackRange = range.first.toFloat()..range.last.toFloat())
            Slider(
                state,
                onValueChange = {
                    state.value = it
                    onChange(it.roundToInt())
                },
                modifier = Modifier.semantics { contentDescription = "$label, in kilometres" },
            )
        }
    }
}
