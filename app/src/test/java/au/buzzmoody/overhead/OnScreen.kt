package au.buzzmoody.overhead

import java.util.concurrent.TimeUnit
import org.robolectric.android.controller.ActivityController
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
