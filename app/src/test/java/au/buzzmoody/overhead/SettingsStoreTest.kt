package au.buzzmoody.overhead

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsStoreTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    /** Reads what's saved again, as if the app had just started. */
    private fun restarted(): SettingsStore {
        SettingsStore::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        return SettingsStore.of(app)
    }

    @Test
    fun `distances from before there were limits come back with extended range`() {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit {
            putInt("lowKm", 15)
            putInt("highKm", 100)
        }
        val store = restarted()
        assertFalse(store.settings.value.extended)
        assertEquals(10 to 20, store.settings.value.run { lowKm to highKm })

        // Changing something else doesn't lose them.
        store.update { it.copy(nightPolice = false) }
        restarted().update { it.copy(extended = true) }
        assertEquals(15 to 40, restarted().settings.value.run { lowKm to highKm })
    }
}
