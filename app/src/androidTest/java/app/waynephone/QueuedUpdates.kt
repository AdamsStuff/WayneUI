package app.waynephone

import android.os.Looper
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.IdlingResource
import androidx.compose.ui.test.junit4.ComposeTestRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import org.junit.rules.ExternalResource

/**
 * Makes a Compose test rule queue screen updates, as the app does on a phone. By default the rule
 * runs them on the spot, even halfway through drawing the first screen, which now and then crashed
 * Compose (a NullPointerException in RecomposeScopeImpl.invalidateForResult).
 *
 * Give the rule [dispatcher], and put [runWhenIdle] around it. Compose 1.9's test library
 * doesn't run the queue while it waits for the screen to settle (its v2 rules, from 1.11, do), and
 * then performScrollTo never ends. Once on Compose 1.11 or later, use the v2 rules instead of this.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QueuedUpdates {
    val dispatcher: TestDispatcher = StandardTestDispatcher()

    /** Goes outside [compose], so the queue is asked first and Compose then waits for what it changed. */
    fun runWhenIdle(compose: ComposeTestRule) = object : ExternalResource() {
        private val queue = object : IdlingResource {
            override val isIdleNow: Boolean
                get() {
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        Snapshot.sendApplyNotifications()
                        dispatcher.scheduler.runCurrent()
                    }
                    return true
                }
        }

        override fun before() = compose.registerIdlingResource(queue)
        override fun after() = compose.unregisterIdlingResource(queue)
    }
}
