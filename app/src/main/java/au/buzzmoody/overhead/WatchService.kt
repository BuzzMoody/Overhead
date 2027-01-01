package au.buzzmoody.overhead

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Looks for planes for as long as it runs, except while paused. Then it only holds the notification to resume with. While
 * the phone is quiet, it sends no alerts, and only looks while the app is open.
 */
class WatchService : LifecycleService() {
    private val store by lazy { SettingsStore.of(this) }
    private val alerts by lazy { Alerts(this) }
    private var spotter = Spotter()
    private val source: PlaneSource = AdsbFi
    private val routes by lazy { RouteBook(File(cacheDir, "routes")) }
    private val maps by lazy { Maps(this) }
    private val logos by lazy { Logos(this) }
    private val past by lazy { PastAlerts.of(this) }
    private var watching: Job? = null

    /** What it was when [watching] started. */
    private var quiet = false
    private var quietChanges: BroadcastReceiver? = null

    // The phone would otherwise sleep between checks once its screen has been off for a while.
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "overhead:watching")
    }

    override fun onCreate() {
        super.onCreate()
        quietChanges = followQuiet(this) {
            if (watching != null && quiet != isQuiet(this)) {
                stopWatching()
                startWatching()
                // Starting in the foreground again could be refused, as the app may not be open.
                alerts.showWatching(quiet)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val resuming = intent?.action == RESUME
        if (intent?.action == PAUSE) store.update { it.copy(on = false, paused = true) }
        if (store.settings.value.paused && !resuming) {
            pause(alerts.paused())
            return START_STICKY
        }
        if (!showWatching()) {
            if (resuming) {
                pause(alerts.paused("Needs your location", "Tap to open Overhead"))
                return START_STICKY
            }
            stopSelf()
            return START_NOT_STICKY
        }
        if (resuming) store.update { it.copy(on = true, paused = false) }
        if (watching == null) {
            // Any from before a restart, as nothing is keeping track of them.
            alerts.clearAll()
            startWatching()
        }
        return START_STICKY
    }

    /** False if Android refuses, because the app may no longer use the location. */
    private fun showWatching(): Boolean = try {
        startForeground(Alerts.WATCHING_ID, alerts.watching(isQuiet(this)), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        true
    } catch (e: SecurityException) {
        Log.w(TAG, "Couldn't start", e)
        status.value = "Stopped: Overhead needs your location all the time"
        false
    }

    private fun startWatching() {
        quiet = isQuiet(this)
        if (!quiet) {
            @SuppressLint("WakelockTimeout") // Released in stopWatching.
            wakeLock.acquire()
        }
        watching = lifecycleScope.launch { if (quiet) watchWhileOpen() else watch() }
    }

    /** For the map. The phone can sleep the rest of the time. */
    private suspend fun watchWhileOpen() = coroutineScope {
        val open = nearby.subscriptionCount.map { it > 0 }
        while (true) {
            open.first { it }
            val watching = launch { watch() }
            // It also closes for a moment when the phone unfolds.
            do open.first { !it } while (withTimeoutOrNull(SOONEST) { open.first { it } } != null)
            watching.cancelAndJoin()
            nearby.value = null
            status.value = null
        }
    }

    /** Stops everything but the service, as Bedtime mode can hide notifications that don't belong to one. */
    private fun pause(notification: Notification) {
        startForeground(Alerts.WATCHING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        stopWatching()
    }

    private fun stopWatching() {
        // Alerts that are being put together, and checks for an update, as well as the watching.
        lifecycleScope.coroutineContext.cancelChildren()
        watching = null
        spotter = Spotter()
        if (wakeLock.isHeld) wakeLock.release()
        status.value = null
        nearby.value = null
        alerts.clearAll()
    }

    override fun onDestroy() {
        stopWatching()
        quietChanges?.let(::unregisterReceiver)
        super.onDestroy()
    }

    private suspend fun watch() {
        var failures = 0
        while (true) {
            val wait = try {
                val usual = check()
                failures = 0
                if (isOpen()) CHECK_WHILE_OPEN else usual
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't get aircraft", e)
                status.value = "Couldn't get aircraft at ${clock(LocalTime.now())}. Trying again soon."
                // 1, 2, 4 and then 8 minutes, so a service that's struggling isn't made worse.
                CHECK_EVERY * (1 shl failures++.coerceAtMost(3))
            }
            spotter.takeGone(Instant.now()).forEach(alerts::clear)
            past.forgetOld(Instant.now())
            lifecycleScope.launch { lookForUpdate() }
            rest(wait)
        }
    }

    /** Waits for the next check, which comes early if the app is opened. */
    private suspend fun rest(wait: Duration) = withTimeoutOrNull(wait) {
        val soonest = launch { delay(SOONEST) }
        // If it was open all along, the wait already allows for that.
        nearby.subscriptionCount.map { it > 0 }.dropWhile { it }.first { it }
        soonest.join()
    }

    /** The screen only follows the planes while it's showing. */
    private fun isOpen() = nearby.subscriptionCount.value > 0

    /** Once a day, at a time when a notification won't wake you. */
    private suspend fun lookForUpdate() {
        if (quiet || LocalTime.now().hour !in AWAKE) return
        val updater = Updater.of(this)
        updater.check(every = Updater.DAILY)
        updater.takeUnannounced()?.let(alerts::updateReady)
    }

    /** Checks once, and says how long to wait before the next one if the app isn't open. */
    private suspend fun check(): Duration {
        val settings = store.settings.value
        val here = locate()
        if (here == null) {
            status.value = "Can't find where you are. Is location turned on?"
            return CHECK_EVERY
        }
        if (!settings.alertsAtNight && !isDaytime(Instant.now(), here)) {
            status.value = "Waiting for sunrise"
            nearby.value = null
            return NIGHT_WAIT
        }

        // Looks further than it alerts, so that it has seen where a plane came from.
        val planes = withContext(Dispatchers.IO) { source.planesNear(here, settings.furthestKm + LOOK_FURTHER_KM) }
        if (quiet) {
            spotter.remember(planes, Instant.now())
        } else {
            for (sighting in spotter.pick(planes, here, settings, Instant.now())) lifecycleScope.launch { alert(sighting) }
        }
        nearby.value = Nearby(here, spotter.follow(planes, here), LocalTime.now())
        status.value = null
        return CHECK_EVERY
    }

    /** Finds out more about a plane, but not for so long that it has gone by the time you look up. */
    private suspend fun alert(sighting: Sighting) = coroutineScope {
        val map = async { quickly { maps.behind(sighting, store.settings.value.map) } }
        val logo = async { quickly { logos.of(sighting.plane) } }
        val leg = quickly { routes.legFor(sighting.plane) }
        // Photos are big, so only get one that will be shown.
        val photo = if (leg == null || logo.await() == null) quickly { photoOf(sighting.plane) } else null
        val complete = sighting.copy(leg = leg)
        alerts.show(complete, Extras(photo, map.await(), logo.await()))
        past.add(PastAlert.of(complete, Instant.now()))
    }

    private fun photoOf(plane: Plane): LoadedPhoto? {
        val photo = Photos.of(plane) ?: return null
        val picture = fetch(photo.address, LARGEST_PHOTO)?.let(::decodePhoto) ?: return null
        return LoadedPhoto(photo, picture)
    }

    /** Runs something that blocks, and goes on without it if it fails or takes too long. */
    private suspend fun <T> quickly(find: () -> T?): T? {
        // A download can't be interrupted, so it's left to finish on its own instead of being waited for.
        val finding = lifecycleScope.async(Dispatchers.IO) {
            try {
                find()
            } catch (e: IOException) {
                Log.w(TAG, "Couldn't find out more", e)
                null
            }
        }
        return withTimeoutOrNull(FIND_TIMEOUT) { finding.await() }
    }

    private suspend fun locate(): Position? {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        val manager = getSystemService(LocationManager::class.java)
        val provider = LocationManager.FUSED_PROVIDER
        val last = manager.getLastKnownLocation(provider)
        if (last != null && last.age() < FRESH_FOR) return last.position()

        val request = LocationRequest.Builder(0).setQuality(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY).build()
        val current = withTimeoutOrNull(LOCATE_TIMEOUT) {
            suspendCancellableCoroutine<Location?> { waiting ->
                val cancel = CancellationSignal()
                waiting.invokeOnCancellation { cancel.cancel() }
                manager.getCurrentLocation(provider, request, cancel, mainExecutor) {
                    if (waiting.isActive) waiting.resume(it)
                }
            }
        }
        return (current ?: last?.takeIf { it.age() < USABLE_FOR })?.position()
    }

    private fun Location.age(): Duration =
        ((SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000_000).seconds

    private fun Location.position() = Position(latitude, longitude)

    companion object {
        private const val TAG = "Overhead"
        private const val PAUSE = "pause"
        private const val RESUME = "resume"
        private val CHECK_EVERY = 1.minutes
        private val CHECK_WHILE_OPEN = 20.seconds

        /** Between any two checks, so that opening the app again and again doesn't ask adsb.fi each time. */
        private val SOONEST = 15.seconds
        private val NIGHT_WAIT = 5.minutes
        private val FRESH_FOR = 2.minutes
        private val USABLE_FOR = 30.minutes
        private val AWAKE = 9..19
        private const val LOOK_FURTHER_KM = 30
        private const val LARGEST_PHOTO = 5_000_000
        private val FIND_TIMEOUT = 6.seconds
        private val LOCATE_TIMEOUT = 20.seconds

        private val status = MutableStateFlow<String?>(null)

        /** What's in the way of finding planes, for the screen. Null when nothing is, or when it isn't running. */
        val currentStatus: StateFlow<String?> = status

        private val nearby = MutableStateFlow<Nearby?>(null)

        /** The planes near you at the last check. Null when it isn't looking. */
        val currentNearby: StateFlow<Nearby?> = nearby

        fun start(context: Context) {
            context.startForegroundService(Intent(context, WatchService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WatchService::class.java))
        }

        /** For the buttons on the notification. Android lets a service start in the background when one is tapped. */
        fun pause(context: Context): PendingIntent = tapped(context, PAUSE)

        fun resume(context: Context): PendingIntent = tapped(context, RESUME)

        private fun tapped(context: Context, action: String) = PendingIntent.getService(
            context,
            0,
            Intent(context, WatchService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Such as 10:42 am. */
fun clock(time: LocalTime): String = time.format(DateTimeFormatter.ofPattern("h:mm a")).lowercase()

/** Reads a photo at about the size a notification shows it, whatever size it is. */
private fun decodePhoto(bytes: ByteArray): Bitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
    var shrink = 1
    while (size.outWidth / (shrink * 2) >= PHOTO_WIDTH) shrink *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = shrink })
}

private const val PHOTO_WIDTH = 800

class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED && Updater.of(context).takeFinished()) {
            Alerts(context).updated()
        }
        val settings = SettingsStore.of(context).settings.value
        val allowed = context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (settings.paused || allowed && settings.on) WatchService.start(context)
    }
}
