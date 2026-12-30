package au.buzzmoody.overhead

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.util.Log
import androidx.core.content.edit
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How far along an update is. */
sealed interface UpdateStep {
    data class Ready(val failed: Boolean = false) : UpdateStep

    /** [part] goes from 0 to 1. */
    data class Downloading(val part: Float) : UpdateStep

    data object Installing : UpdateStep
}

data class Update(val release: Release, val step: UpdateStep)

/** Finds new versions of the app on GitHub, and installs them when asked to. */
class Updater private constructor(private val context: Context) {
    private val saved = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val installed = checkNotNull(context.packageManager.getPackageInfo(context.packageName, 0).versionName)
    // Android wouldn't install a release over a debug build, as they have different IDs.
    private val works = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0

    // Carries on if the screen is closed.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val state = MutableStateFlow(savedRelease()?.let { Update(it, UpdateStep.Ready()) })

    /** The version waiting to be installed, or null if this is the latest. */
    val update: StateFlow<Update?> = state

    private fun savedRelease(): Release? {
        val version = saved.getString(VERSION, null) ?: return null
        val address = saved.getString(ADDRESS, null) ?: return null
        return Release(version, address).takeIf { works && it.isNewerThan(installed) }
    }

    /** Asks GitHub for the latest version, unless it was asked less than [every] ago. */
    suspend fun check(every: Duration) {
        val now = System.currentTimeMillis()
        // It's only negative if the phone's clock was put back.
        val age = now - saved.getLong(CHECKED, 0)
        if (!works || age in 0 until every.toMillis()) return
        saved.edit { putLong(CHECKED, now) }
        try {
            val release = withContext(Dispatchers.IO) { fetch(Release.LATEST) }?.let { Release.parse(it.decodeToString()) }
            if (release == null || !release.isNewerThan(installed)) return
            saved.edit {
                putString(VERSION, release.version)
                putString(ADDRESS, release.address)
            }
            // Leave one that's being installed alone.
            if (state.value == null || state.value?.step is UpdateStep.Ready) {
                state.value = Update(release, UpdateStep.Ready())
            }
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't check for an update", e)
            saved.edit { putLong(CHECKED, now - DAILY.toMillis() + OFTEN.toMillis()) }
        }
    }

    /** The version to send a notification about, once for each. */
    fun takeUnannounced(): Release? {
        val release = state.value?.release ?: return null
        if (saved.getString(ANNOUNCED, null) == release.version) return null
        saved.edit { putString(ANNOUNCED, release.version) }
        return release
    }

    /** Whether this is the first run of a version that was installed from the app. */
    fun takeFinished(): Boolean {
        val finished = saved.getString(INSTALLING, null) == installed
        saved.edit { remove(INSTALLING) }
        return finished
    }

    /** Whether Android lets Overhead install updates. You allow it once, in Android's settings. */
    fun mayInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun install() {
        val release = state.value?.takeIf { it.step is UpdateStep.Ready }?.release ?: return
        state.value = Update(release, UpdateStep.Downloading(0f))
        scope.launch {
            try {
                download(release)
            } catch (e: IOException) {
                failed(e)
            } catch (e: SecurityException) {
                // Such as when installing was allowed and then wasn't.
                failed(e)
            }
        }
    }

    private fun download(release: Release) {
        val installer = context.packageManager.packageInstaller
        // Any that were left unfinished, as each one takes up space.
        installer.mySessions.forEach { installer.abandonSession(it.sessionId) }
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
            // Android refuses anything that isn't Overhead, or isn't signed with its key.
            setAppPackageName(context.packageName)
            // An app may update itself without another question, once it's allowed to install.
            setRequireUserAction(SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                read(release.address) { input, size ->
                    session.openWrite("Overhead.apk", 0, size).use { output ->
                        val buffer = ByteArray(BUFFER)
                        var done = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            done += count
                            if (size > 0) state.value = Update(release, UpdateStep.Downloading(done.toFloat() / size))
                        }
                        session.fsync(output)
                    }
                } ?: throw IOException("The update isn't there any more")
                state.value = Update(release, UpdateStep.Installing)
                saved.edit(commit = true) { putString(INSTALLING, release.version) }
                session.commit(resultTo(id))
            }
        } catch (e: IOException) {
            installer.abandonSession(id)
            throw e
        }
    }

    // Android adds the result, so it can't be immutable.
    private fun resultTo(id: Int) = PendingIntent.getBroadcast(
        context,
        id,
        Intent(context, UpdateReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    ).intentSender

    /** Lets it be tried again. */
    fun ready(failed: Boolean) {
        state.value = state.value?.copy(step = UpdateStep.Ready(failed))
    }

    private fun failed(e: Exception) {
        Log.w(TAG, "Couldn't update", e)
        ready(failed = true)
    }

    companion object {
        private const val TAG = "Overhead"
        private const val VERSION = "version"
        private const val ADDRESS = "address"
        private const val CHECKED = "checked"
        private const val ANNOUNCED = "announced"
        private const val INSTALLING = "installing"
        private const val BUFFER = 64 * 1024

        /** How often to check in the background, and when the app is opened. */
        val DAILY: Duration = Duration.ofDays(1)
        val OFTEN: Duration = Duration.ofHours(1)

        @SuppressLint("StaticFieldLeak") // It's the application's context, which is always there.
        @Volatile
        private var instance: Updater? = null

        fun of(context: Context): Updater = instance ?: synchronized(this) {
            instance ?: Updater(context.applicationContext).also { instance = it }
        }
    }
}

/** Hears from Android how an update went. If it worked, the app has already been replaced. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = Updater.of(context)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                updater.ready(failed = false)
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    ?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            else -> {
                Log.w("Overhead", "Couldn't update: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                // Aborted means that you said no.
                updater.ready(failed = status != PackageInstaller.STATUS_FAILURE_ABORTED)
            }
        }
    }
}
