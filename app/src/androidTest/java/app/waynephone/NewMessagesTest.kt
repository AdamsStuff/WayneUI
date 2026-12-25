package app.waynephone

import android.content.Intent
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasData
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.waynephone.data.UnreadStore
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.anyOf
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** New messages and missed calls on home: the #1 job, so Wayne never misses one. */
@RunWith(AndroidJUnit4::class)
class NewMessagesTest : WayneTest() {

    @Test
    fun oneMessageShowsOnHomeWithABadge() {
        arrive(message("Linda", "Dinner at 6?"))
        see("1 NEW")
        see("Linda")
        see("Dinner at 6?")
        gone("No new messages or calls")
        // The Messaging folder holds WhatsApp, so its tile shows the count.
        see(hasText("Messaging") and hasText("1") and hasClickAction(), what = "a 1 badge on Messaging")
    }

    @Test
    fun tappingAMessageDoesNotCrashOrLeaveHomeStuck() {
        // Its notification is gone, so home's own copy is all there is.
        instrumentation.runOnMainSync { UnreadStore.keep(ctx, message("Linda", "Dinner at 6?")) }
        // WhatsApp isn't installed here, so this shows "WhatsApp can't open right now" and the message stays.
        tap("Linda")
        assertHome()
        see("Linda")
    }

    @Test
    fun severalMessagesFromOnePersonAreOneRow() {
        arrive(
            message("Linda", "Are you up?", minutesAgo = 30),
            message("Linda", "Call me when you can", minutesAgo = 20),
            message("Linda", "Dinner at 6?", minutesAgo = 10),
        )
        see("3 NEW")
        see("Dinner at 6?")
        assertTrue("older lines are folded into the newest", !exists("Are you up?"))
        assertTrue("one row for Linda", compose.onAllNodes(hasText("Linda")).fetchSemanticsNodes().size == 1)
    }

    @Test
    fun moreThanThreePeopleGetSeeAll() {
        arrive(
            message("Linda", "Dinner at 6?", minutesAgo = 1),
            message("Bob", "Happy birthday!", minutesAgo = 2),
            message("Dave", "Running late", minutesAgo = 3),
            message("Carol", "Photos from Sunday", minutesAgo = 4),
            message("Carol", "And one more", minutesAgo = 5),
        )
        see("5 NEW")
        see("Linda")
        see("Bob")
        see("Dave")
        // Only the three newest people fit on home.
        assertTrue(!exists("Carol"))
        tap("See all recent messages")
        see("5 new")
        see("Tap one to open it.")
        see("Linda")
        see("Bob")
        see("Carol")
        tap("Carol")
        pressBack()
        assertHome()
    }

    @Test
    fun missedCallHasCallBack() {
        arrive(missedCall("Linda", number = "5551234567"))
        see("Linda")
        see("Missed call")
        tap(callButton, what = "the Call button")
        // "Call Linda?" first, then it rings (or opens the keypad without the phone permission).
        see("Call Linda?")
        tap("Call")
        intended(allOf(anyOf(hasAction(Intent.ACTION_CALL), hasAction(Intent.ACTION_DIAL)), hasData("tel:5551234567")))
    }

    @Test
    fun missedCallNotInRecentStaysAfterThePhonePage() {
        // Kept from a notification that's gone; WhatsApp's calls aren't in the phone's list of recent calls.
        val call = missedCall("Zelda", number = null).copy(pkg = Defaults.WHATSAPP)
        instrumentation.runOnMainSync { UnreadStore.keep(ctx, call) }
        see("Zelda")
        tap("Phone")
        tap("Recent")
        pressBack()
        assertHome()
        see("Zelda")
    }

    @Test
    fun missedCallWithoutANumberHasNoCallBack() {
        arrive(missedCall("Unknown caller", number = null))
        see("Missed call")
        assertTrue(!exists(callButton))
    }

    @Test
    fun twoMissedCallsFromOnePerson() {
        arrive(missedCall("Linda", "5551234567", minutesAgo = 10), missedCall("Linda", "5551234567", minutesAgo = 2))
        see("2 missed calls")
    }

    @Test
    fun messagesAndCallsTogether() {
        arrive(message("Linda", "Dinner at 6?"), missedCall("Bob", "5559876543", minutesAgo = 1))
        see("2 NEW")
        see("Bob")
        see("Linda")
        see(callButton, what = "the Call button")
    }

    @Test
    fun oldMessagesStayUntilHandled() {
        // New items stay on home however old they are, until Wayne deals with them (no age limit since #17).
        arrive(message("Linda", "Last week's news", minutesAgo = 26 * 60))
        see("Linda")
        assertTrue(!exists("No new messages or calls"))
    }

    @Test
    fun messagesFromUnchosenAppsAreHidden() {
        arrive(message("Shop", "50% off!", pkg = "com.example.shop"))
        see("No new messages or calls")
        assertTrue(!exists("Shop"))
    }

    @Test
    fun folderSaysWhatIsNew() {
        arrive(message("Linda", "Dinner at 6?", minutesAgo = 1), message("Bob", "Hi", minutesAgo = 2))
        tap("Messaging")
        see("2 new from Linda and Bob")
        pressBack()
        assertHome()
    }

    @Test
    fun messagesGoAwayWhenRead() {
        arrive(message("Linda", "Dinner at 6?"))
        see("Linda")
        arrive()
        see("No new messages or calls")
        gone("Linda")
    }
}
