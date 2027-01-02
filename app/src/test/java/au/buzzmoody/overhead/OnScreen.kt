package au.buzzmoody.overhead

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * Closes it, and waits for the maps and photos it was still getting. Compose shares one queue between all the tests, and
 * stops updating for good if something's put in it after a test has ended.
 */
fun ActivityController<*>.finish() {
    close()
    repeat(10) {
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        Thread.sleep(25)
    }
    ShadowLooper.idleMainLooper()
}

/** Adds these to the past alerts, which are empty at the start of each test. */
fun haveAlerted(vararg alerts: PastAlert) = runBlocking {
    val past = PastAlerts.of(RuntimeEnvironment.getApplication())
    for (alert in alerts) past.add(alert)
}

/** The pop-ups that are open over it, with the top one last. */
fun openPopups(): List<View> = ShadowDialog.getShownDialogs().filter { it.isShowing }.map { it.window!!.decorView }

/** Everything on the screen and in its pop-ups, the way a screen reader gets it. */
fun Activity.everything(): List<SemanticsNode> =
    (listOf(window.decorView) + openPopups()).flatMap(::roots).flatMap { all(it.semanticsOwner.unmergedRootSemanticsNode) }

/** The button or picture with this description, if it's there. */
fun Activity.described(words: String): SemanticsNode? =
    everything().find { words in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

/** Taps it, or whatever it's in. */
fun SemanticsNode.tap() {
    val handled = generateSequence(this) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }()
    check(handled)
}

private fun roots(view: View): List<RootForTest> = listOfNotNull(view as? RootForTest) +
    if (view is ViewGroup) (0 until view.childCount).flatMap { roots(view.getChildAt(it)) } else emptyList()

private fun all(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::all)
