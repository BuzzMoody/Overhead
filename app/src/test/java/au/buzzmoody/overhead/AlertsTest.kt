package au.buzzmoody.overhead

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlertsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val channel get() = manager.notificationChannels.single { it.name == "Aircraft" }

    private fun file(name: String) = "android.resource://${app.packageName}/raw/$name"

    @Test
    fun `alerts sound like glass until you choose`() {
        Alerts(app)
        assertEquals(file("glass"), channel.sound.toString())
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    }

    @Test
    fun `choosing a sound changes it for alerts that are already set up`() {
        val watching = Alerts(app)
        Alerts(app).choose(AlertSound.CABIN_CHIME)
        assertEquals(file("cabin_chime"), channel.sound.toString())
        watching.show(Alerts.EXAMPLE)
        assertEquals(channel.id, manager.activeNotifications.single().notification.channelId)
        Alerts(app).choose(AlertSound.GLASS)
        assertEquals(file("glass"), channel.sound.toString())
    }

    @Test
    fun `vibrate has one quick buzz and no sound, and sounds don't keep it`() {
        Alerts(app).choose(AlertSound.VIBRATE)
        assertNull(channel.sound)
        assertTrue(channel.shouldVibrate())
        assertArrayEquals(longArrayOf(0, 120), channel.vibrationPattern)
        Alerts(app).choose(AlertSound.GLASS)
        assertEquals(file("glass"), channel.sound.toString())
        assertFalse(channel.shouldVibrate())
    }

    @Test
    fun `phones that had the old channel get the sound and keep their settings`() {
        manager.createNotificationChannel(
            NotificationChannel("planes", "Aircraft", NotificationManager.IMPORTANCE_LOW).apply { enableVibration(true) },
        )
        Alerts(app)
        assertEquals(file("glass"), channel.sound.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertTrue(channel.shouldVibrate())
        assertNull(manager.getNotificationChannel("planes"))
    }

    private fun alert(sighting: Sighting, extras: Extras = Extras()): Notification {
        Alerts(app).show(sighting, extras)
        return manager.activeNotifications.single().notification
    }

    private fun opens(tap: PendingIntent): Intent = shadowOf(tap).savedIntent

    @Test
    fun `a tap and View open the app at the aircraft, and the other button opens ADS-B Exchange`() {
        val alert = alert(Alerts.EXAMPLE)
        assertEquals(listOf("View", "ADSB Exchange"), alert.actions.map { it.title.trim() })
        val (view, website) = alert.actions.map { opens(it.actionIntent) }
        for (tap in listOf(opens(alert.contentIntent), view)) {
            assertEquals(MainActivity::class.java.name, tap.component?.className)
            assertEquals("7c6da0", TappedAlert.from(tap)?.hex)
        }
        assertEquals("https://globe.adsbexchange.com/?icao=7c6da0", website.dataString)
    }

    @Test
    fun `each alert opens its own aircraft`() {
        Alerts(app).show(Alerts.EXAMPLE)
        Alerts(app).show(Alerts.EXAMPLE.copy(plane = Alerts.EXAMPLE.plane.copy(hex = "7c0001")))
        val alerts = manager.activeNotifications.map { it.notification }
        assertEquals(setOf("7c6da0", "7c0001"), alerts.map { TappedAlert.from(opens(it.contentIntent))?.hex }.toSet())
    }

    @Test
    fun `the map is always the big picture, and only a photo goes in the corner`() {
        for (leg in listOf(Alerts.EXAMPLE.leg, null)) {
            val plain = alert(Alerts.EXAMPLE.copy(leg = leg))
            assertNull(plain.getLargeIcon())
            assertTrue(plain.hasMap)
            val photo = createBitmap(340, 226)
            val withPhoto = alert(Alerts.EXAMPLE.copy(leg = leg), Extras(photo))
            assertNotNull(withPhoto.getLargeIcon())
            assertFalse(withPhoto.extras.containsKey(Notification.EXTRA_LARGE_ICON_BIG))
            assertTrue(withPhoto.hasMap)
        }
    }

    /** By its shape, as Android makes it smaller for the screen. */
    private val Notification.hasMap: Boolean
        get() {
            val picture = extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java) ?: return false
            return picture.width * CourseMap.PICTURE_HEIGHT == picture.height * CourseMap.PICTURE_WIDTH
        }
}
