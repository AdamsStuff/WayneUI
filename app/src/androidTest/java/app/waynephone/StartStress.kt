package app.waynephone

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import kotlin.concurrent.thread

private val shared = mutableIntStateOf(0)

@Composable private fun Reader(i: Int) { Text("$i ${shared.intValue}") }

/**
 * TEMPORARY: a first draw, over and over. A background thread changes a value the screen reads once
 * while it is being composed, and once more at a slightly different moment as its changes are applied.
 */
abstract class StartStress {
    private val instr = InstrumentationRegistry.getInstrumentation()
    protected abstract fun settle()

    private fun change() = Snapshot.withMutableSnapshot { shared.intValue++ }

    @Test fun starts() {
        val s = ActivityScenario.launch(ComponentActivity::class.java)
        val end = System.currentTimeMillis() + 100_000
        var i = 0
        while (System.currentTimeMillis() < end) {
            val wait = (i * 7L % 600) * 1_000
            var first = true
            var late: Thread? = null
            s.onActivity { a ->
                val view = ComposeView(a)
                view.setContent {
                    Column { repeat(24) { Reader(it) } }
                    if (first) {
                        first = false
                        thread { change() }.join()
                        SideEffect {
                            val go = System.nanoTime() + wait + 300_000
                            late = thread { while (System.nanoTime() < go) Unit; change() }
                            while (System.nanoTime() < go - 100_000) Unit
                        }
                    }
                }
                a.setContentView(view)
            }
            late?.join()
            settle()
            if (++i % 100 == 0) android.util.Log.i("StartStress", "${javaClass.simpleName} draws $i")
        }
        android.util.Log.i("StartStress", "${javaClass.simpleName} finished, draws $i")
        s.close()
    }
}

/** The test rule as it was. */
@RunWith(AndroidJUnit4::class)
class StressOldRule : StartStress() {
    @get:Rule val r = createEmptyComposeRule()
    override fun settle() = r.waitForIdle()
}

@RunWith(AndroidJUnit4::class)
class StressNewRule : StartStress() {
    private val updates = QueuedUpdates()
    @OptIn(ExperimentalTestApi::class)
    private val r = createEmptyComposeRule(updates.dispatcher)
    @get:Rule val rules: RuleChain = RuleChain.outerRule(r).around(updates.runWhenIdle(r))
    override fun settle() = r.waitForIdle()
}

/** No rule: Compose runs exactly as in the installed app. */
@RunWith(AndroidJUnit4::class)
class StressRealApp : StartStress() {
    override fun settle() { Thread.sleep(35); InstrumentationRegistry.getInstrumentation().waitForIdleSync() }
}
