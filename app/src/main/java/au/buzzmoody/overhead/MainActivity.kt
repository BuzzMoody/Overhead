package au.buzzmoody.overhead

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var tapped by mutableStateOf<TappedAlert?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android gives the same intent again after turning the phone, and when it's opened from the recent apps.
        val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!again) show(intent)
        setContent {
            OverheadTheme { MainScreen(tapped) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        show(intent)
    }

    private fun show(intent: Intent) {
        val alert = TappedAlert.from(intent) ?: return
        tapped = alert
        // Android only does this itself if the alert was tapped, and not its button.
        Alerts(this).clear(alert.hex)
    }

    override fun onResume() {
        super.onResume()
        // In case Android stopped it, such as after a permission was taken away and given back.
        val settings = SettingsStore.of(this).settings.value
        if (settings.paused || settings.on && Access.of(this).location) WatchService.start(this)
    }
}

/** An alert that was tapped to open the app. Each tap is a new one, even if it's for the same plane. */
class TappedAlert private constructor(val hex: String) {
    companion object {
        private const val ACTION = "au.buzzmoody.overhead.SHOW"

        /** Goes to the screen that's already open, if there is one. */
        fun intent(context: Context, hex: String): Intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION)
            // Unlike an extra, it keeps the intents for different planes apart.
            .setIdentifier(hex)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

        fun from(intent: Intent): TappedAlert? =
            if (intent.action == ACTION) intent.identifier?.let(::TappedAlert) else null
    }
}

/** What to say about a plane whose alert was tapped, if it isn't on the map. */
class Gone(
    val hex: String,
    val shape: Shape,
    val name: String,
    val why: String,
    val link: String,
    /** Null for an example, as there's nothing more to say about it. */
    val alert: PastAlert?,
) {
    companion object {
        fun of(hex: String, past: List<PastAlert>, now: Instant): Gone? {
            val alert = past.find { it.hex == hex }
            if (alert != null) {
                val why = "No longer on the map · Alert ${ago(alert.at, now).lowercase()}"
                return Gone(hex, alert.shape, alert.name, why, alert.link, alert)
            }
            val example = Alerts.EXAMPLE.plane
            if (hex != example.hex) return null
            return Gone(hex, example.shape, "Example alert", "A real one shows its aircraft here", example.link, alert = null)
        }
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

/** What the screen shows and what can be done on it, whichever way it's laid out. */
class Screen(
    val settings: Settings,
    val nearby: Nearby?,
    /** Why there are no planes, if something is in the way. */
    val problem: String?,
    /** The alerts from the last day, with the newest first. */
    val past: List<PastAlert>,
    val now: Instant,
    /** The plane that was picked on the map or in the list. */
    val chosen: Sighting?,
    /** Instead of [chosen], if an alert was tapped for a plane that isn't there. */
    val gone: Gone?,
    /** Whether that plane's photo is open, if it has one. */
    val photoOpen: Boolean,
    /** What the details are open for, if they are. */
    val details: Details?,
    /** The last alert that was tapped since the screen was opened. */
    val tapped: TappedAlert?,
    val canWatch: Boolean,
    val canAlert: Boolean,
    /** Do Not Disturb or a mode such as Bedtime is on, so there are no alerts. */
    val quiet: Boolean,
    val update: ((Settings) -> Settings) -> Unit,
    val watch: (Boolean) -> Unit,
    val choose: (hex: String?) -> Unit,
    val openPhoto: (Boolean) -> Unit,
    /** Takes a plane's hex or a [PastAlert.id], or null to close them. */
    val showDetails: (of: String?) -> Unit,
    val sendExample: () -> Unit,
    /** An update, or asking for permission. Usually nothing. */
    val notices: @Composable () -> Unit,
) {
    val inRange: List<Sighting> = nearby?.inRange(settings).orEmpty()

    /** The past alerts to show. */
    val earlier: List<PastAlert> = past.earlier(settings.earlierHours, inRange, now)

    /** Whether there's any use for a list of them. */
    val hasEarlier = settings.on || past.isNotEmpty()
}

@Composable
private fun MainScreen(tapped: TappedAlert?) {
    val context = LocalContext.current
    val store = remember { SettingsStore.of(context) }
    val settings by store.settings.collectAsStateWithLifecycle()
    val problem by WatchService.currentStatus.collectAsStateWithLifecycle()
    val quiet by remember { quiet(context) }.collectAsStateWithLifecycle(isQuiet(context))
    val nearby by WatchService.currentNearby.collectAsStateWithLifecycle()
    val past by remember { PastAlerts.of(context).all }.collectAsStateWithLifecycle()
    val now by remember { Ticker().times() }.collectAsStateWithLifecycle(Instant.now())

    var access by remember { mutableStateOf(Access.of(context)) }
    LifecycleResumeEffect(Unit) {
        access = Access.of(context)
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = Access.of(context)
    }
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var fromAlert by rememberSaveable { mutableStateOf(false) }
    // Kept here so that it's still open after the phone unfolds.
    var photoOf by rememberSaveable { mutableStateOf<String?>(null) }
    var detailsOf by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(tapped) {
        if (tapped == null) return@LaunchedEffect
        detailsOf = null
        chosen = tapped.hex
        fromAlert = true
        photoOf = tapped.hex
    }
    val sky = nearby.takeIf { settings.on }
    val sighting = sky?.planes?.find { it.plane.hex == chosen }

    val shown = detailsOf?.let { of -> sky?.planes?.find { it.plane.hex == of } }
    // So that they stay open if it flies away meanwhile.
    var lastShown by remember { mutableStateOf<Sighting?>(null) }
    LaunchedEffect(shown) { if (shown != null) lastShown = shown }

    val screen = Screen(
        settings = settings,
        nearby = sky,
        problem = problem,
        past = past,
        now = now,
        chosen = sighting,
        // Not until it has looked, as the plane may still be there.
        gone = chosen?.takeIf { fromAlert && sky != null && sighting == null }?.let { Gone.of(it, past, now) },
        photoOpen = photoOf != null && photoOf == chosen,
        details = detailsOf?.let { of ->
            shown?.let { Details(it, current = true) }
                ?: past.find { it.id == of }?.let { Details(it) }
                ?: lastShown?.takeIf { it.plane.hex == of }?.let { Details(it, current = false) }
        },
        tapped = tapped,
        canWatch = access.location,
        canAlert = access.notifications && !quiet,
        quiet = quiet,
        update = store::update,
        watch = { on ->
            store.update { it.copy(on = on, paused = false) }
            if (!on) chosen = null
            if (on) WatchService.start(context) else WatchService.stop(context)
        },
        choose = {
            chosen = it
            fromAlert = false
            photoOf = null
        },
        openPhoto = { open -> photoOf = if (open) chosen else null },
        showDetails = { detailsOf = it },
        sendExample = { scope.launch { sendExample(context.applicationContext, settings.map) } },
        notices = {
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
        },
    )
    Layouts(screen, fold())
}

/** Where the screen folds, or null if it doesn't. */
@Composable
private fun fold(): FoldingFeature? {
    val activity = LocalActivity.current ?: return null
    val fold by remember(activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity)
            .map { it.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull() }
    }.collectAsStateWithLifecycle(null)
    return fold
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
            photo = ifOnline { Photos.pictureOf(Alerts.EXAMPLE.plane) },
            map = ifOnline { Maps(context).behind(Alerts.EXAMPLE, kind) },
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
