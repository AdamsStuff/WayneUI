package app.waynephone

import android.service.notification.NotificationListenerService as L
import app.waynephone.data.KeptCodec
import app.waynephone.data.Unread
import app.waynephone.data.UnreadListener
import app.waynephone.data.keepAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnreadRulesTest {
    private fun u(key: String, text: String) = Unread(key, "com.whatsapp", "Linda", text, 100, false, null)

    @Test fun blankNamesAreNotTheOwner() {
        assertFalse(UnreadListener.sameName("", ""))
        assertFalse(UnreadListener.sameName(null, null))
        assertFalse(UnreadListener.sameName("Wayne", "Linda"))
        assertTrue(UnreadListener.sameName("Wayne", "Wayne"))
    }

    @Test fun onlyReadingItClearsAMessage() {
        listOf(L.REASON_CANCEL, L.REASON_PACKAGE_CHANGED, L.REASON_PACKAGE_BANNED, L.REASON_CHANNEL_BANNED, L.REASON_LISTENER_CANCEL)
            .forEach { assertTrue("reason $it", UnreadListener.unread(it)) }
        listOf(L.REASON_CLICK, L.REASON_APP_CANCEL, L.REASON_APP_CANCEL_ALL)
            .forEach { assertFalse("reason $it", UnreadListener.unread(it)) }
    }

    @Test fun whatWasShowingSurvivesARestart() {
        val saved = KeptCodec.decode(KeptCodec.encode(listOf(u("a", "newer"), u("b", "hi"))))
        assertEquals(listOf("c" to "old", "a" to "newer", "b" to "hi"), keepAll(listOf(u("a", "older"), u("c", "old")), saved).map { it.key to it.text })
    }
}
