package au.buzzmoody.overhead

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowPowerManager

/** Do Not Disturb and Bedtime. As in CheckTest, each check only says that it can't find where you are. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuietTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val status = WatchService.currentStatus as MutableStateFlow
    private val screen = CoroutineScope(Dispatchers.Main)
    private val service = Robolectric.buildService(WatchService::class.java, Intent())
    private val shown get() = manager.activeNotifications.map { it.notification.extras.getString(Notification.EXTRA_TITLE) }
    private val awake get() = ShadowPowerManager.getLatestWakeLock()?.isHeld == true

    @Before
    fun `allow changing it`() {
        shadowOf(manager).setNotificationPolicyAccessGranted(true)
        SettingsStore.of(app).update { Settings(on = true) }
    }

    @After
    fun stop() {
        screen.cancel()
        service.destroy()
    }

    private fun phone(filter: Int) {
        manager.setInterruptionFilter(filter)
        app.sendBroadcast(Intent(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED))
        ShadowLooper.idleMainLooper()
    }

    private fun goQuiet() = phone(NotificationManager.INTERRUPTION_FILTER_PRIORITY)

    private fun open(): Job = screen.launch { WatchService.currentNearby.collect {} }

    private fun checked(afterSeconds: Long): Boolean {
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(afterSeconds))
        return (status.value != null).also { status.value = null }
    }

    @Test
    fun `going quiet clears the alerts, stops checking and lets the phone sleep`() {
        service.create().startCommand(0, 1)
        Alerts(app).show(Alerts.EXAMPLE)
        assertTrue(awake)
        goQuiet()
        assertEquals(listOf("Quiet for now"), shown)
        assertFalse(awake)
        assertFalse(checked(afterSeconds = 3600))
    }

    @Test
    fun `it starts again as soon as the phone stops being quiet`() {
        service.create().startCommand(0, 1)
        goQuiet()
        assertFalse(checked(afterSeconds = 3600))
        phone(NotificationManager.INTERRUPTION_FILTER_ALL)
        assertEquals(listOf("Watching for aircraft"), shown)
        assertTrue(awake)
        assertTrue(checked(afterSeconds = 0))
    }

    @Test
    fun `it can start while the phone is quiet`() {
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
        service.create().startCommand(0, 1)
        assertEquals(
            "Quiet for now",
            shadowOf(service.get()).lastForegroundNotification.extras.getString(Notification.EXTRA_TITLE),
        )
        assertFalse(awake)
        assertFalse(checked(afterSeconds = 600))
    }

    @Test
    fun `the map works while the app is open`() {
        service.create().startCommand(0, 1)
        goQuiet()
        val app = open()
        assertTrue(checked(afterSeconds = 0))
        assertFalse(checked(afterSeconds = 19))
        assertTrue(checked(afterSeconds = 1))
        assertFalse(awake)
        // Such as when it unfolds.
        app.cancel()
        open().also { assertFalse(checked(afterSeconds = 1)) }.cancel()
        checked(afterSeconds = 20)
        assertFalse(checked(afterSeconds = 3600))
        assertNull(WatchService.currentNearby.value)
    }

    @Test
    fun `pausing still works, and stays paused when it's over`() {
        service.create().startCommand(0, 1)
        goQuiet()
        service.withIntent(Intent(app, WatchService::class.java).setAction("pause")).startCommand(0, 2)
        phone(NotificationManager.INTERRUPTION_FILTER_ALL)
        assertEquals(listOf("Paused"), shown)
        assertFalse(awake)
        assertNotNull(SettingsStore.of(app).settings.value.takeIf { it.paused })
    }
}
