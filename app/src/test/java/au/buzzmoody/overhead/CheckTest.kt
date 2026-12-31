package au.buzzmoody.overhead

import android.app.Application
import android.content.Intent
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** When it checks. It has no location here, so each check only says that it can't find where you are. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CheckTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val status = WatchService.currentStatus as MutableStateFlow
    private val screen = CoroutineScope(Dispatchers.Main)
    private val service = Robolectric.buildService(WatchService::class.java, Intent())

    @Before
    fun start() {
        SettingsStore.of(app).update { Settings(on = true) }
        service.create().startCommand(0, 1)
        assertTrue(checked(afterSeconds = 0))
    }

    @After
    fun stop() {
        screen.cancel()
        service.destroy()
    }

    /** Follows the planes, as the screen does while it's showing. */
    private fun open(): Job = screen.launch { WatchService.currentNearby.collect {} }

    private fun checked(afterSeconds: Long): Boolean {
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(afterSeconds))
        return (status.value != null).also { status.value = null }
    }

    @Test
    fun `once a minute while the app is closed`() {
        for (minute in 1..3) {
            assertFalse(checked(afterSeconds = 59))
            assertTrue(checked(afterSeconds = 1))
        }
    }

    @Test
    fun `as soon as the app opens, then every 20 seconds until it closes`() {
        assertFalse(checked(afterSeconds = 30))
        val app = open()
        assertTrue(checked(afterSeconds = 0))
        for (time in 1..3) {
            assertFalse(checked(afterSeconds = 19))
            assertTrue(checked(afterSeconds = 1))
        }
        app.cancel()
        assertTrue(checked(afterSeconds = 20))
        assertFalse(checked(afterSeconds = 59))
        assertTrue(checked(afterSeconds = 1))
    }

    @Test
    fun `at most every 15 seconds, however often the app is opened`() {
        for (second in 1..14) {
            val app = open()
            assertFalse(checked(afterSeconds = 1))
            app.cancel()
        }
        assertTrue(checked(afterSeconds = 1))
    }

    @Test
    fun `not at all while paused`() {
        service.withIntent(Intent(app, WatchService::class.java).setAction("pause")).startCommand(0, 2)
        status.value = null
        open()
        assertFalse(checked(afterSeconds = 600))
    }
}
