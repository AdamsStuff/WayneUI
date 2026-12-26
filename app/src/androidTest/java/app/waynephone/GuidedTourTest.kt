package app.waynephone

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The guided tour: opens from both places, every step can be reached, and nothing traps Wayne in it. */
@RunWith(AndroidJUnit4::class)
class GuidedTourTest : WayneTest() {

    @Test
    fun fromQuickSettingsToTheEnd() {
        tap("Settings")
        tap("Take the tour")
        see("Welcome")
        tap("Start")
        see("New messages and calls")
        // The page behind the card can't be used: a tap on the dimmed clock does nothing.
        Thread.sleep(app.waynephone.ui.TapGuard.leftMs())
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(width * 0.2f, height * 0.08f)) }
        see("New messages and calls")
        tap("Next")
        see("Calling back")
        tap("Previous")
        see("New messages and calls")
        var taps = 0
        while (!exists("Finish")) {
            tap("Next")
            assertTrue("the tour ends", ++taps < 25)
        }
        see("That's everything")
        tap("Finish")
        assertHome()
        // The example messages were only the tour's.
        see("No new messages or calls")
    }

    @Test
    fun tappingTheLitPartMovesOn() {
        tap("Settings")
        tap("Take the tour")
        tap("Start")
        see("New messages and calls")
        Thread.sleep(app.waynephone.ui.TapGuard.leftMs())
        // Alice's message, in the lit card.
        compose.onAllNodes(isRoot()).onFirst().performTouchInput { click(Offset(width * 0.4f, height * 0.26f)) }
        see("Calling back")
    }

    @Test
    fun openedFromSetupAndLeftWithBack() {
        assertHome()
        holdDate()
        see("Done")
        tap("Guided tour")
        see("Welcome")
        tap("Start")
        pressBack()
        assertHome()
    }
}
