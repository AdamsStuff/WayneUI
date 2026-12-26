package app.waynephone

import androidx.activity.ComponentActivity
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.waynephone.ui.HomeScreen
import app.waynephone.ui.Palette
import app.waynephone.ui.Theme
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * TEMPORARY: draws home for the first time, over and over, while a background thread changes
 * colors it reads. Everything settles between draws, so each one meets an idle Compose.
 */
abstract class StartStress {
    private val instr = InstrumentationRegistry.getInstrumentation()
    protected abstract fun settle()

    @Test fun starts() {
        val now = System.currentTimeMillis()
        val tiles = WayneTest.testTiles(instr.targetContext)
        val s = ActivityScenario.launch(ComponentActivity::class.java)
        repeat(1000) { i ->
            if (i % 20 == 0) android.util.Log.i("StartStress", "${javaClass.simpleName} draw ${i + 1}")
            val on = AtomicBoolean(true)
            var pump: Thread? = null
            s.onActivity { a ->
                val view = ComposeView(a)
                view.setContent {
                    if (pump == null) pump = thread {
                        var n = 0
                        while (on.get()) {
                            Palette.theme = if (n++ % 2 == 0) Theme.SUNSET else Theme.CLASSIC
                            Snapshot.sendApplyNotifications()
                        }
                    }
                    HomeScreen(now, null, tiles, emptyList(), null, {}, {}, {}, {}, {}, null, {})
                }
                a.setContentView(view)
            }
            on.set(false)
            pump!!.join()
            settle()
        }
        android.util.Log.i("StartStress", "${javaClass.simpleName} finished 1000")
        s.close()
    }
}

@OptIn(ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class StressOldRule : StartStress() {
    @get:Rule val r = createEmptyComposeRule(UnconfinedTestDispatcher())
    override fun settle() = r.waitForIdle()
}

@OptIn(ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class StressNewRule : StartStress() {
    @get:Rule val r = createEmptyComposeRule(StandardTestDispatcher())
    override fun settle() = r.waitForIdle()
}

/** No rule: Compose runs exactly as in the installed app. */
@RunWith(AndroidJUnit4::class)
class StressRealApp : StartStress() {
    override fun settle() { Thread.sleep(40); InstrumentationRegistry.getInstrumentation().waitForIdleSync() }
}
