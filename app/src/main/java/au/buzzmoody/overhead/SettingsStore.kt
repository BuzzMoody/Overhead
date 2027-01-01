package au.buzzmoody.overhead

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Keeps the settings, and lets the screen and the service follow them. */
class SettingsStore private constructor(context: Context) {
    private val saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        Settings().let {
            Settings(
                on = saved.getBoolean("on", it.on),
                paused = saved.getBoolean("paused", it.paused),
                chosenLowKm = saved.getInt("lowKm", it.chosenLowKm),
                chosenHighKm = saved.getInt("highKm", it.chosenHighKm),
                extended = saved.getBoolean("extended", it.extended),
                nightLowCommercial = saved.getBoolean("nightLowCommercial", it.nightLowCommercial),
                nightMilitary = saved.getBoolean("nightMilitary", it.nightMilitary),
                nightPolice = saved.getBoolean("nightPolice", it.nightPolice),
                map = MapKind.entries.find { kind -> kind.name == saved.getString("map", null) } ?: it.map,
                sound = AlertSound.entries.find { sound -> sound.name == saved.getString("sound", null) } ?: it.sound,
                earlierHours = saved.getInt("earlierHours", it.earlierHours),
            )
        },
    )
    val settings: StateFlow<Settings> = state

    fun update(change: (Settings) -> Settings) {
        val new = change(state.value)
        state.value = new
        saved.edit {
            putBoolean("on", new.on)
            putBoolean("paused", new.paused)
            putInt("lowKm", new.chosenLowKm)
            putInt("highKm", new.chosenHighKm)
            putBoolean("extended", new.extended)
            putBoolean("nightLowCommercial", new.nightLowCommercial)
            putBoolean("nightMilitary", new.nightMilitary)
            putBoolean("nightPolice", new.nightPolice)
            putString("map", new.map.name)
            putString("sound", new.sound.name)
            putInt("earlierHours", new.earlierHours)
        }
    }

    companion object {
        @Volatile private var instance: SettingsStore? = null

        fun of(context: Context): SettingsStore = instance ?: synchronized(this) {
            instance ?: SettingsStore(context.applicationContext).also { instance = it }
        }
    }
}
