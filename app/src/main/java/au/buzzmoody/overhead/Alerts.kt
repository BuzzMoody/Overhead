package au.buzzmoody.overhead

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.widget.RemoteViews
import androidx.core.graphics.scale
import androidx.core.net.toUri
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** What an alert can go without: a photo, the map behind the course and the airline's logo. */
class Extras(val photo: LoadedPhoto? = null, val map: Background? = null, val logo: Bitmap? = null)

class LoadedPhoto(val photo: Photo, val picture: Bitmap)

/** Posts notifications: one for each plane, and the quiet one that shows while the app is watching or paused. */
class Alerts(private val context: Context) {
    private val map = CourseMap(context)
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val soundUse = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    init {
        manager.createNotificationChannels(
            listOf(
                // Any lower, and Android would only show one line without the button.
                NotificationChannel(WATCHING, "Watching", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows while Overhead is looking for aircraft, quiet or paused. You can hide it."
                },
                NotificationChannel(UPDATES, "Updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "There's a new version of Overhead"
                },
            ),
        )
        if (aircraftChannel() == null) {
            val old = manager.getNotificationChannel(BEFORE_SOUNDS)
            val chosen = SettingsStore.of(context).settings.value.sound
            if (old?.hasUserSetSound() == true) replace(old, old.sound, old.shouldVibrate()) else use(chosen, old)
        }
    }

    /** Plays the [sound] too, or vibrates, so that you know what you've chosen. */
    fun choose(sound: AlertSound) {
        val vibrate = sound == AlertSound.VIBRATE
        val old = aircraftChannel()
        if (old == null || old.sound != sound.uri() || vibrate && !old.shouldVibrate()) use(sound, old)
        if (vibrate) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
                VibrationEffect.createWaveform(QUICK, -1),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION),
            )
        } else {
            RingtoneManager.getRingtone(context, sound.uri())?.apply { audioAttributes = soundUse }?.play()
        }
    }

    /** A sound only vibrates too if that was turned on in Android's settings, and not because of [AlertSound.VIBRATE]. */
    private fun use(sound: AlertSound, old: NotificationChannel?) = if (sound == AlertSound.VIBRATE) {
        replace(old, sound = null, vibrate = true, QUICK)
    } else {
        replace(old, sound.uri(), old?.shouldVibrate() == true && !old.vibrationPattern.contentEquals(QUICK))
    }

    private fun aircraftChannel() = manager.notificationChannels.find { it.id.startsWith(AIRCRAFT) }

    /**
     * Android doesn't let an app change a channel's sound, so it takes a new channel. It keeps what was chosen in Android's
     * settings for the [old] one. Its ID has to be new, as Android brings a deleted channel back just as it was.
     */
    private fun replace(old: NotificationChannel?, sound: Uri?, vibrate: Boolean, pattern: LongArray? = null) {
        val importance = old?.importance ?: NotificationManager.IMPORTANCE_HIGH
        manager.createNotificationChannel(
            NotificationChannel(AIRCRAFT + UUID.randomUUID(), "Aircraft", importance).apply {
                description = "An aircraft is close enough to see"
                setSound(sound, soundUse)
                // Setting a pattern also turns vibration on or off.
                vibrationPattern = pattern
                enableVibration(vibrate)
            },
        )
        if (old != null) manager.deleteNotificationChannel(old.id)
    }

    /** By name, as Android remembers it and the number can be different in the next version. */
    private fun AlertSound.uri(): Uri? {
        val file = when (this) {
            AlertSound.GLASS -> R.raw.glass
            AlertSound.CABIN_CHIME -> R.raw.cabin_chime
            AlertSound.VIBRATE -> return null
        }
        val name = with(context.resources) { "${getResourceTypeName(file)}/${getResourceEntryName(file)}" }
        return "android.resource://${context.packageName}/$name".toUri()
    }

    /**
     * If it's known where the plane is going, the map gets the big space and the airline's logo the corner, or the photo if
     * there's no logo. Otherwise, the photo gets the big space and the map the corner.
     */
    fun show(sighting: Sighting, extras: Extras = Extras(), now: Instant = Instant.now()) {
        val channel = aircraftChannel() ?: return
        val text = sighting.toText()
        val night = !isDaytime(now, sighting.from)
        val open = PendingIntent.getActivity(
            context,
            sighting.plane.hex.hashCode(),
            Intent(Intent.ACTION_VIEW, sighting.plane.link.toUri()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val photo = extras.photo.takeIf { sighting.leg == null || extras.logo == null }
        val bigPhoto = photo.takeIf { sighting.leg == null }
        val corner = if (sighting.leg == null) null else extras.logo ?: photo?.picture?.let(::thumbnail)
        val style = Notification.BigPictureStyle()
            .bigPicture(bigPhoto?.picture ?: map.picture(sighting, extras.map, night))
            .setSummaryText(text.full)
        // The big map would only be repeated in the corner.
        if (bigPhoto == null && corner == null) style.bigLargeIcon(null as Icon?)
        val notification = Notification.Builder(context, channel.id)
            .setSmallIcon(sighting.plane.shape.icon)
            .setColor(YELLOW)
            .setContentTitle(text.title)
            .setContentText(text.short)
            .setLargeIcon(corner ?: map.icon(sighting, extras.map, night))
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            // It's usually cleared long before this, once the aircraft has gone. This is in case the app can't.
            .setTimeoutAfter(LONGEST_SHOWN.toMillis())
            .apply { if (photo != null) addAction(credit(photo.photo)) }
            .build()
        manager.notify(sighting.plane.hex, PLANE_ID, notification)
    }

    fun clear(hex: String) = manager.cancel(hex, PLANE_ID)

    fun clearAll() = manager.activeNotifications.filter { it.id == PLANE_ID }.forEach { manager.cancel(it.tag, it.id) }

    /** The whole photo, as Android has room for a wide one in the corner. */
    private fun thumbnail(picture: Bitmap): Bitmap =
        picture.scale(THUMBNAIL_WIDTH, picture.height * THUMBNAIL_WIDTH / picture.width)

    private fun credit(photo: Photo): Notification.Action {
        val open = photo.link?.let {
            PendingIntent.getActivity(
                context,
                it.hashCode(),
                Intent(Intent.ACTION_VIEW, it.toUri()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return Notification.Action.Builder(null as Icon?, "Photo: ${photo.photographer ?: "hexdb.io"}", open).build()
    }

    /** There's nothing to pause while the phone is [quiet]. */
    fun watching(quiet: Boolean = false): Notification = if (quiet) {
        Notification.Builder(context, WATCHING)
            .setSmallIcon(R.drawable.ic_airliner)
            .setContentTitle("Quiet for now")
            .setContentText("Until Do Not Disturb or Bedtime ends")
            .setContentIntent(openApp())
            .setOngoing(true)
            .build()
    } else {
        constant("Watching for aircraft", null, "Pause", WatchService.pause(context))
    }

    /** Changes the one that's already there. */
    fun showWatching(quiet: Boolean) = manager.notify(WATCHING_ID, watching(quiet))

    fun paused(title: String = "Paused", text: String = "Not looking for aircraft"): Notification =
        constant(title, text, "Resume", WatchService.resume(context))

    /**
     * Android only shows buttons once a notification is opened out, so there's one of our own for before that. The usual one
     * is still there for watches, and takes over when it's opened out.
     */
    private fun constant(title: String, text: String?, button: String, tapped: PendingIntent): Notification {
        val closed = RemoteViews(context.packageName, R.layout.constant).apply {
            setTextViewText(R.id.title, title)
            setTextViewText(R.id.button, button)
            setOnClickPendingIntent(R.id.button, tapped)
        }
        return Notification.Builder(context, WATCHING)
            .setSmallIcon(R.drawable.ic_airliner)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp())
            .addAction(Notification.Action.Builder(null as Icon?, button, tapped).build())
            .setCustomContentView(closed)
            .setOngoing(true)
            .build()
    }

    fun updateReady(release: Release) = aboutUpdate("Update available", "Tap to get version ${release.version}")

    /** Updating closes the app, and it may not be able to watch again until it's opened. */
    fun updated() = aboutUpdate("Overhead is up to date", "Tap to open it")

    private fun aboutUpdate(title: String, text: String) {
        val notification = Notification.Builder(context, UPDATES)
            .setSmallIcon(R.drawable.ic_airliner)
            .setColor(YELLOW)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            // There's nothing to do about it on a watch.
            .setLocalOnly(true)
            .build()
        manager.notify(UPDATE_ID, notification)
    }

    private fun openApp() =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    companion object {
        const val WATCHING_ID = 1
        private const val PLANE_ID = 2
        private const val UPDATE_ID = 3
        private val LONGEST_SHOWN = Duration.ofMinutes(30)
        private const val AIRCRAFT = "aircraft-"

        /** The channel from before the app had its own sounds. */
        private const val BEFORE_SOUNDS = "planes"
        private const val WATCHING = "watching"
        private const val UPDATES = "updates"
        /** Milliseconds: no wait, then one short buzz. */
        private val QUICK = longArrayOf(0, 120)
        private const val YELLOW = 0xFFFFCC00.toInt()
        private const val THUMBNAIL_WIDTH = 340

        /** For trying out how alerts look on the phone and watch. */
        val EXAMPLE = Sighting(
            Plane(
                hex = "7c6da0",
                position = Position(-37.776, 144.830),
                callsign = "QFA771",
                registration = "VH-VXU",
                type = "Boeing 737-800",
                owner = "Example only",
                altitudeFt = 14_325,
                climbFtPerMin = 2_720,
                speedKnots = 370.0,
                track = 274.0,
                category = "A3",
            ),
            from = Position(-37.81, 144.96),
            trail = listOf(
                Position(-37.690, 144.875),
                Position(-37.725, 144.880),
                Position(-37.752, 144.878),
                Position(-37.769, 144.862),
            ),
            leg = Leg(
                from = Airport("YMML", "Melbourne", Position(-37.673302, 144.843002)),
                to = Airport("YPPH", "Perth", Position(-31.940300, 115.967003)),
            ),
        )
    }
}
