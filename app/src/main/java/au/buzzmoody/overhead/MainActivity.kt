package au.buzzmoody.overhead

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val colours =
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            MaterialTheme(colours) { MainScreen() }
        }
    }

    override fun onResume() {
        super.onResume()
        // In case Android stopped it, such as after a permission was taken away and given back.
        if (SettingsStore.of(this).settings.value.on && Access.of(this).location) WatchService.start(this)
    }
}

/** What Android currently lets the app do. */
private data class Access(val location: Boolean, val always: Boolean, val notifications: Boolean) {
    companion object {
        fun of(context: Context): Access {
            fun has(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
            return Access(
                location = has(Manifest.permission.ACCESS_COARSE_LOCATION),
                always = has(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
                notifications = has(Manifest.permission.POST_NOTIFICATIONS),
            )
        }
    }
}

@Composable
private fun MainScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore.of(context) }
    val settings by store.settings.collectAsStateWithLifecycle()
    val status by WatchService.currentStatus.collectAsStateWithLifecycle()

    var access by remember { mutableStateOf(Access.of(context)) }
    LifecycleResumeEffect(Unit) {
        access = Access.of(context)
        onPauseOrDispose { }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = Access.of(context)
    }

    Scaffold { edges ->
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(edges)
                .padding(24.dp)
                .widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("Overhead", style = MaterialTheme.typography.headlineLarge)

            if (!access.location || !access.notifications) {
                Setup("Overhead needs your location to find planes near you, and to be able to send notifications.") {
                    ask.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ),
                    )
                }
            } else if (!access.always) {
                Setup("To start by itself after your phone restarts, Overhead needs your location \"all the time\".") {
                    ask.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                }
            }

            Toggle("Watch for planes", settings.on, enabled = access.location) { on ->
                store.update { it.copy(on = on) }
                if (on) WatchService.start(context) else WatchService.stop(context)
            }
            if (settings.on) Text(status ?: "Starting", style = MaterialTheme.typography.bodyMedium)

            Heading("How close")
            Distance("Low planes, under 10,000 ft", settings.lowKm, 2..30) { km -> store.update { it.copy(lowKm = km) } }
            Distance("High planes", settings.highKm, 5..80) { km -> store.update { it.copy(highKm = km) } }

            Heading("After dark")
            Text("Every plane counts in daylight. After sunset, only these do.")
            Toggle("Low commercial planes", settings.nightLowCommercial) { on ->
                store.update { it.copy(nightLowCommercial = on) }
            }
            Toggle("Military", settings.nightMilitary) { on -> store.update { it.copy(nightMilitary = on) } }
            Toggle("Police", settings.nightPolice) { on -> store.update { it.copy(nightPolice = on) } }

            OutlinedButton(
                onClick = { Alerts(context).show(Alerts.EXAMPLE) },
                enabled = access.notifications,
            ) { Text("Send an example alert") }

            val links = LocalUriHandler.current
            TextButton(onClick = { links.openUri("https://adsb.fi") }) { Text("Flight data from adsb.fi") }
            TextButton(onClick = { links.openUri("https://hexdb.io") }) { Text("Photos found with hexdb.io") }
            TextButton(onClick = { links.openUri("https://github.com/vradarserver/standing-data") }) {
                Text("Routes from Virtual Radar Server")
            }
        }
    }
}

@Composable
private fun Setup(why: String, onAllow: () -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(why)
            Button(onAllow) { Text("Allow") }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun Toggle(label: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(on, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun Distance(label: String, km: Int, range: IntRange, onChange: (Int) -> Unit) {
    Column {
        Text("$label: within $km km", style = MaterialTheme.typography.bodyLarge)
        val state = rememberSliderState(km.toFloat(), trackRange = range.first.toFloat()..range.last.toFloat())
        Slider(
            state,
            onValueChange = {
                state.value = it
                onChange(it.roundToInt())
            },
            modifier = Modifier.semantics { contentDescription = "$label, in kilometres" },
        )
    }
}
