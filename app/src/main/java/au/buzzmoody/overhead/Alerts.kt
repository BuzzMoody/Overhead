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
import android.net.Uri
import androidx.core.graphics.scale
import androidx.core.net.toUri
import java.time.Duration
import java.time.Instant

/** What an alert can go without: a photo, the map behind the course and the airline's logo. */
class Extras(val photo: LoadedPhoto? = null, val map: Background? = null, val logo: Bitmap? = null)

class LoadedPhoto(val photo: Photo, val picture: Bitmap)

/** Posts notifications: one for each plane, and the quiet one Android needs while the app is watching. */
class Alerts(private val context: Context) {
    private val map = CourseMap(context)
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                aircraftChannel(manager.getNotificationChannel(BEFORE_SOUND)),
                NotificationChannel(WATCHING, "Watching", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Shows while Overhead is looking for aircraft. You can hide it."
                },
                NotificationChannel(UPDATES, "Updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "There's a new version of Overhead"
                },
            ),
        )
        manager.deleteNotificationChannel(BEFORE_SOUND)
    }

    /**
     * Android doesn't let an app change a channel's sound, so phones that had Overhead before it had its own get a new
     * channel. It keeps what was chosen in Android's settings for the [old] one.
     */
    private fun aircraftChannel(old: NotificationChannel?) =
        NotificationChannel(AIRCRAFT, "Aircraft", old?.importance ?: NotificationManager.IMPORTANCE_HIGH).apply {
            description = "An aircraft is close enough to see"
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            setSound(if (old?.hasUserSetSound() == true) old.sound else chime(), attributes)
            if (old != null) enableVibration(old.shouldVibrate())
        }

    /** By name, as Android remembers it and the number can be different in the next version. */
    private fun chime(): Uri = with(context.resources) {
        val name = "${getResourceTypeName(R.raw.aircraft)}/${getResourceEntryName(R.raw.aircraft)}"
        "android.resource://${context.packageName}/$name".toUri()
    }

    /**
     * If it's known where the plane is going, the map gets the big space and the airline's logo the corner, or the photo if
     * there's no logo. Otherwise, the photo gets the big space and the map the corner.
     */
    fun show(sighting: Sighting, extras: Extras = Extras(), now: Instant = Instant.now()) {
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
        val notification = Notification.Builder(context, AIRCRAFT)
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

    fun watching(): Notification = Notification.Builder(context, WATCHING)
        .setSmallIcon(R.drawable.ic_airliner)
        .setContentTitle("Watching for aircraft")
        .setContentIntent(openApp())
        .setOngoing(true)
        .build()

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
        private const val AIRCRAFT = "aircraft"
        private const val BEFORE_SOUND = "planes"
        private const val WATCHING = "watching"
        private const val UPDATES = "updates"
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
