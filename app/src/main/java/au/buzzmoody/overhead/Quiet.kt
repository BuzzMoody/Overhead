package au.buzzmoody.overhead

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Whether Do Not Disturb is on, or a mode that holds back notifications, such as Bedtime. Android doesn't say which. */
fun isQuiet(context: Context): Boolean =
    when (context.getSystemService(NotificationManager::class.java).currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_ALL, NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> false
        else -> true
    }

/** Calls [onChange] when [isQuiet] may have changed, until the result is unregistered. Only while the app is running. */
fun followQuiet(context: Context, onChange: () -> Unit): BroadcastReceiver {
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onChange()
    }
    val changes = IntentFilter(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
    context.registerReceiver(receiver, changes, Context.RECEIVER_NOT_EXPORTED)
    return receiver
}

/** [isQuiet] now, and each time it changes. */
fun quiet(context: Context): Flow<Boolean> = callbackFlow {
    val receiver = followQuiet(context) { trySend(isQuiet(context)) }
    trySend(isQuiet(context))
    awaitClose { context.unregisterReceiver(receiver) }
}.distinctUntilChanged()
