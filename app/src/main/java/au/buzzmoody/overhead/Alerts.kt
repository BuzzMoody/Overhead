package au.buzzmoody.overhead

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import java.time.Duration

/** Posts notifications: one for each plane, and the quiet one Android needs while the app is watching. */
class Alerts(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(PLANES, "Planes", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "A plane is close enough to see"
                },
                NotificationChannel(WATCHING, "Watching", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Shows while Overhead is looking for planes. You can hide it."
                },
            ),
        )
    }

    fun show(sighting: Sighting) {
        val text = sighting.toText()
        val open = PendingIntent.getActivity(
            context,
            sighting.plane.hex.hashCode(),
            Intent(Intent.ACTION_VIEW, sighting.plane.link.toUri()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, PLANES)
            .setSmallIcon(R.drawable.ic_plane)
            .setColor(ORANGE)
            .setContentTitle(text.title)
            .setContentText(text.short)
            .setStyle(Notification.BigTextStyle().bigText(text.full))
            .setContentIntent(open)
            .setAutoCancel(true)
            // By then it's long gone.
            .setTimeoutAfter(Duration.ofMinutes(20).toMillis())
            .build()
        manager.notify(sighting.plane.hex, PLANE_ID, notification)
    }

    fun watching(): Notification = Notification.Builder(context, WATCHING)
        .setSmallIcon(R.drawable.ic_plane)
        .setContentTitle("Watching for planes")
        .setContentIntent(
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .setOngoing(true)
        .build()

    companion object {
        const val WATCHING_ID = 1
        private const val PLANE_ID = 2
        private const val PLANES = "planes"
        private const val WATCHING = "watching"
        private const val ORANGE = 0xFFF2591D.toInt()

        /** For trying out how alerts look on the phone and watch. */
        val EXAMPLE = Sighting(
            Plane(
                hex = "7c6da0",
                position = Position(0.0, 0.0),
                callsign = "QFA771",
                registration = "VH-VXU",
                type = "Boeing 737-800",
                owner = "Example only",
                altitudeFt = 14_325,
                climbFtPerMin = 2_720,
                speedKnots = 370.0,
                track = 274.0,
            ),
            distanceKm = 12.0,
            bearing = 288.0,
        )
    }
}
