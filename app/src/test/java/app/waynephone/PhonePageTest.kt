package app.waynephone

import android.provider.CallLog
import android.service.notification.NotificationListenerService
import app.waynephone.data.Calls
import app.waynephone.data.Contact
import app.waynephone.data.Favorite
import app.waynephone.data.RecentCall
import app.waynephone.data.Unread
import app.waynephone.data.UnreadListener
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PhonePageTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 11, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private val now = at(29, 14, 30) // Sunday

    @Test fun oldDialerTileBecomesThePhonePage() {
        val tiles = listOf(
            Tile("phone", "Phone", TileKind.APP, listOf("dialer"), TileIcon.PHONE, TileColor.GREEN),
            Tile("cam", "Camera", TileKind.APP, listOf("camera"), TileIcon.CAMERA, TileColor.ORANGE),
            Tile("m", "Messaging", TileKind.FOLDER, listOf("dialer", "sms"), TileIcon.CHAT, TileColor.BLUE),
        )
        val out = Defaults.usePhonePage(tiles) { it == "dialer" }
        assertEquals(listOf(TileKind.PHONE, TileKind.APP, TileKind.FOLDER), out.map { it.kind })
    }

    @Test fun favoritesRoundTripAndStopAtSix() {
        val favs = (1..8).map { Favorite("P$it", "555-000$it") }
        assertEquals(favs.take(6), Calls.decode(Calls.encode(favs)))
        assertEquals(emptyList<Favorite>(), Calls.decode("not json"))
    }

    @Test fun recentCallLines() {
        assertEquals("Missed call, 10:42 AM", Calls.describe(CallLog.Calls.MISSED_TYPE, at(29, 10, 42), now, zone))
        assertEquals("Called you, yesterday", Calls.describe(CallLog.Calls.INCOMING_TYPE, at(28, 9), now, zone))
        assertEquals("You called, Tuesday", Calls.describe(CallLog.Calls.OUTGOING_TYPE, at(24, 9), now, zone))
        assertEquals("You called, Nov 2", Calls.describe(CallLog.Calls.OUTGOING_TYPE, at(2, 9), now, zone))
    }

    @Test fun callLogMissedCallsFillInWhatNotificationsMissed() {
        val note = Unread("n", "dialer", "Linda", "", 5, missedCall = true, open = null, number = "+1 (410) 555-0101")
        val msg = Unread("m", "sms", "Jen", "hi", 4, missedCall = false, open = null)
        val log = listOf(
            Unread("calllog|1", "dialer", "Linda Smith", "", 5, missedCall = true, open = null, number = "4105550101"),
            Unread("calllog|2", "dialer", "Jen", "", 3, missedCall = true, open = null, number = "4105550202"),
        )
        assertEquals(listOf("n", "m", "calllog|2"), Calls.mergeMissed(listOf(note, msg), log).map { it.key })
    }

    @Test fun contactsAreFiledByFirstLetter() {
        assertEquals('M', Calls.letterOf("margaret Wu"))
        assertEquals('E', Calls.letterOf("Élodie"))
        assertEquals('#', Calls.letterOf("+1 555 0100"))
        assertEquals('#', Calls.letterOf("  "))
        val sorted = Calls.sortContacts(listOf(Contact("bob", "1"), Contact("Alice", "2"), Contact("Carl", "3")))
        assertEquals(listOf("Alice", "bob", "Carl"), sorted.map { it.name })
    }

    @Test fun aPersonSavedTwiceShowsOnce() {
        val all = listOf(Contact("Linda", "1") to 2, Contact("linda ", "2") to 1, Contact("Bob", "3") to 2, Contact("Bob", "4") to 2)
        assertEquals(listOf(Contact("linda ", "2"), Contact("Bob", "3")), Calls.onePerName(all))
    }

    @Test fun whatsAppIdsMatchPhoneNumbers() {
        // WhatsApp's contact row holds "15551234567@s.whatsapp.net"; the favorite may be saved any way.
        assertEquals(Calls.lastDigits("15551234567"), Calls.lastDigits("+1 (555) 123-4567"))
        assertEquals(Calls.lastDigits("15551234567"), Calls.lastDigits("555-123-4567"))
        assertEquals(null, Calls.lastDigits("911"))
        assertEquals(null, Calls.lastDigits(null))
    }

    private fun missed(from: String, number: String?, at: Long) =
        Unread("$from$at", "dialer", from, "", at, missedCall = true, open = null, number = number)

    @Test fun callingOneBackKeepsTheOtherMissedCallers() {
        val linda = missed("Linda", "+1 (410) 555-0101", 5)
        val bob = missed("Bob", "4105550202", 6)
        val seen = Calls.decodeSeen(Calls.encodeSeen(mapOf(Calls.callerKey(linda) to 10L)))
        assertEquals(listOf(bob), Calls.unseen(listOf(linda, bob), seen))
        // She rings again later: that's new.
        val again = missed("Linda", "4105550101", 11)
        assertEquals(listOf(again), Calls.unseen(listOf(linda, again), seen))
        // Her notification had no number, the call log does.
        assertEquals(emptyList<Unread>(), Calls.unseen(listOf(linda), mapOf(Calls.callerKey(missed("Linda", null, 5)) to 10L)))
    }

    private fun row(name: String, number: String, at: Long, type: Int = CallLog.Calls.MISSED_TYPE) = RecentCall(name, number, type, at)

    @Test fun aMissedCallIsSeenWhenItsRowIsOnThePage() {
        val linda = missed("Linda", "+1 (410) 555-0101", 5)
        val bob = missed("Bob", "4105550202", 6)
        val rows = listOf(row("Linda Smith", "4105550101", 5))
        // Bob's row is on another page.
        assertEquals(listOf(linda), Calls.shownIn(rows, listOf(linda, bob)))
        // Not read yet.
        assertEquals(emptyList<Unread>(), Calls.shownIn(emptyList(), listOf(linda)))
        // The row shows a later call he answered.
        assertEquals(listOf(linda), Calls.shownIn(listOf(row("Linda", "4105550101", 9, CallLog.Calls.INCOMING_TYPE)), listOf(linda)))
        // Her notification has only a name, or the number in the name's place.
        val named = missed("linda smith", null, 5)
        val numbered = missed("(410) 555-0101", null, 5)
        assertEquals(listOf(named, numbered), Calls.shownIn(rows, listOf(named, numbered)))
        // A withheld number is never in the list.
        assertEquals(emptyList<Unread>(), Calls.shownIn(rows, listOf(missed("Unknown caller", null, 5))))
    }

    @Test fun aMissedCallNewerThanTheListIsNotSeenYet() {
        val rows = listOf(row("Linda", "4105550101", 100_000))
        val logged = missed("Linda", "4105550101", 100_001).copy(key = "calllog|2")
        assertEquals(emptyList<Unread>(), Calls.shownIn(rows, listOf(logged)))
        // A notification for the row's own call can be timed when the ringing stopped.
        val note = missed("Linda", "4105550101", 130_000)
        assertEquals(listOf(note), Calls.shownIn(rows, listOf(note)))
        assertEquals(emptyList<Unread>(), Calls.shownIn(rows, listOf(missed("Linda", "4105550101", 200_000))))
        // Not when the row is a call he answered.
        assertEquals(emptyList<Unread>(), Calls.shownIn(listOf(row("Linda", "4105550101", 100_000, CallLog.Calls.INCOMING_TYPE)), listOf(note)))
    }

    @Test fun callingSomeoneWhoRangFindsTheirMissedCall() {
        val linda = missed("Linda", "+1 (410) 555-0101", 5)
        val again = missed("Linda", "4105550101", 7)
        val bob = missed("Bob", "4105550202", 6)
        assertEquals(again, Calls.missedFrom(listOf(linda, again, bob), "410-555-0101"))
        assertEquals(null, Calls.missedFrom(listOf(linda, bob, missed("Unknown caller", null, 8)), "4105550303"))
    }

    @Test fun missedCallNamesTheCallerWhicheverWayRound() {
        assertEquals("Linda", UnreadListener.caller("Missed call", "Linda"))
        assertEquals("Linda", UnreadListener.caller("Linda", "Missed call"))
        assertEquals("Linda", UnreadListener.caller("Linda", "Missed voice call"))
        assertEquals("Linda", UnreadListener.caller("Linda", ""))
        assertEquals("Missed call", UnreadListener.caller("Missed call", ""))
    }

    @Test fun anAppUpdateDoesNotLoseItsMessages() {
        assertEquals(true, UnreadListener.unread(NotificationListenerService.REASON_PACKAGE_CHANGED))
        assertEquals(true, UnreadListener.unread(NotificationListenerService.REASON_CANCEL))
        // Read in the app, or opened from the shade.
        assertEquals(false, UnreadListener.unread(NotificationListenerService.REASON_APP_CANCEL))
        assertEquals(false, UnreadListener.unread(NotificationListenerService.REASON_CLICK))
    }

    @Test fun theOtherCallersWaitWhenThePhoneAppClearsThemAll() {
        val bob = missed("Bob", "4105550202", 6)
        val lindaCalledBack = mapOf("4105550101" to 10L)
        assertEquals(true, Calls.waiting(bob, missedSeen = 0, lindaCalledBack))
        assertEquals(false, Calls.waiting(missed("Linda", "4105550101", 5), missedSeen = 0, lindaCalledBack))
        // He has opened the phone's own app since.
        assertEquals(false, Calls.waiting(bob, missedSeen = 7, emptyMap()))
    }
}
