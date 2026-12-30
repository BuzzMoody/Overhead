package au.buzzmoody.overhead

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PauseTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val store = SettingsStore.of(app)
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val shown get() = manager.activeNotifications.map { it.notification.title() }

    private fun Notification.title() = extras.getString(Notification.EXTRA_TITLE)

    private fun Notification.tap(button: String): Intent =
        shadowOf(actions.single { it.title == button }.actionIntent).savedIntent

    @Test
    fun `pausing stops everything and leaves a way to resume`() {
        store.update { Settings(on = true) }
        val service = Robolectric.buildService(WatchService::class.java, Intent()).create().startCommand(0, 1)
        val wakeLock = ShadowPowerManager.getLatestWakeLock()
        assertTrue(wakeLock.isHeld)
        Alerts(app).show(Alerts.EXAMPLE)
        val watching = shadowOf(service.get()).lastForegroundNotification

        service.withIntent(watching.tap("Pause")).startCommand(0, 2)
        assertFalse(shadowOf(service.get()).isStoppedBySelf)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, service.get().foregroundServiceType)
        assertFalse(wakeLock.isHeld)
        assertNull(WatchService.currentStatus.value)
        assertFalse(store.settings.value.on)
        assertTrue(store.settings.value.paused)
        assertEquals(listOf("Paused"), shown)

        val resume = manager.activeNotifications.single().notification.tap("Resume")
        service.withIntent(resume).startCommand(0, 3)
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION, service.get().foregroundServiceType)
        assertTrue(store.settings.value.on)
        assertFalse(store.settings.value.paused)
        assertEquals("Watching for aircraft", shadowOf(service.get()).lastForegroundNotification.title())
        service.destroy()
    }

    @Test
    fun `the button shows before the notification is opened out`() {
        store.update { Settings(on = true) }
        val closed = Alerts(app).watching().contentView.apply(app, FrameLayout(app))
        val button = closed.findViewById<TextView>(R.id.button)
        assertEquals("Pause", button.text.toString())
        assertTrue(button.hasOnClickListeners())
    }

    @Test
    fun `the words can be read in light mode`() = words().forEach { assertTrue(Color.luminance(it) < 0.1) }

    @Test
    @Config(qualifiers = "night")
    fun `the words can be read in dark mode`() = words().forEach { assertTrue(Color.luminance(it) > 0.7) }

    /** Their colours, in the light theme that Android gives them whichever mode the phone is in. */
    private fun words(): List<Int> {
        val context = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault_Light_DarkActionBar)
        val closed = Alerts(app).watching().contentView.apply(context, FrameLayout(context))
        return listOf(R.id.title, R.id.button).map { closed.findViewById<TextView>(it).currentTextColor }
    }

    @Test
    fun `it stays paused after a restart`() {
        store.update { Settings(on = false, paused = true) }
        RestartReceiver().onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        val service = Robolectric.buildService(WatchService::class.java, shadowOf(app).nextStartedService)
        service.create().startCommand(0, 1)
        assertEquals("Paused", shadowOf(service.get()).lastForegroundNotification.title())
        assertFalse(ShadowPowerManager.getLatestWakeLock()?.isHeld == true)
        service.destroy()
    }
}
