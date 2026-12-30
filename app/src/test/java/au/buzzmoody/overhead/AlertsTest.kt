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
    private val chime = "android.resource://${app.packageName}/raw/aircraft"

    @Test
    fun `aircraft have their own sound`() {
        Alerts(app)
        val channel = manager.getNotificationChannel("aircraft")
        assertEquals(chime, channel.sound.toString())
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    }

    @Test
    fun `phones that had the old channel get the sound and keep their settings`() {
        manager.createNotificationChannel(
            NotificationChannel("planes", "Aircraft", NotificationManager.IMPORTANCE_LOW).apply { enableVibration(true) },
        )
        Alerts(app)
        val channel = manager.getNotificationChannel("aircraft")
        assertEquals(chime, channel.sound.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
        assertTrue(channel.shouldVibrate())
        assertNull(manager.getNotificationChannel("planes"))
    }
}
