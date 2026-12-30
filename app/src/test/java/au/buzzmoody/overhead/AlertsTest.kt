package au.buzzmoody.overhead

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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
}
