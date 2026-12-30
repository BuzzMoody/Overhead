package au.buzzmoody.overhead

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Looks for a new version each time the app is opened, and offers it if there is one. */
@Composable
fun UpdateCard() {
    val context = LocalContext.current
    val updater = remember { Updater.of(context) }
    val update by updater.update.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(Unit) {
        scope.launch { updater.check(every = Updater.OFTEN) }
        onPauseOrDispose { }
    }
    // Android's settings don't say what you chose, so look again.
    val allow = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (updater.mayInstall()) updater.install()
    }
    update?.let {
        UpdateCard(it, firstTime = !updater.mayInstall()) {
            if (updater.mayInstall()) {
                updater.install()
            } else {
                try {
                    allow.launch(Intent(ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                } catch (_: ActivityNotFoundException) {
                    // A few phones don't have that screen. Android may ask when it installs instead.
                    updater.install()
                }
            }
        }
    }
}

@Composable
fun UpdateCard(update: Update, firstTime: Boolean, onUpdate: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceBright),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Update available", style = MaterialTheme.typography.titleLarge)
            when (val step = update.step) {
                is UpdateStep.Ready -> {
                    Text(
                        when {
                            step.failed -> "That didn't work. Check your internet connection, then try again."
                            firstTime ->
                                "Android will ask you to let Overhead install updates. Turn on the switch, then go back. " +
                                    "You only have to do this once."
                            else -> "Version ${update.release.version} is ready. Overhead will close when it's done."
                        },
                    )
                    Button(onUpdate, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Text(if (step.failed) "Try again" else "Update", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                is UpdateStep.Downloading -> {
                    Text("Downloading. Keep Overhead open.")
                    LinearProgressIndicator(progress = { step.part }, Modifier.fillMaxWidth())
                }
                UpdateStep.Installing -> {
                    Text("Installing. Overhead will close, and then you can open it again.")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
