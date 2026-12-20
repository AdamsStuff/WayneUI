package app.waynephone

import app.waynephone.data.UnknownCallers.calledBefore
import app.waynephone.data.UnknownCallers.sendToVoicemail
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnknownCallersTest {
    @Test fun strangerGoesToVoicemailOnlyWhenTheSwitchIsOn() {
        assertTrue(sendToVoicemail(on = true, incoming = true, number = "+15551234567", inContacts = false))
        assertFalse(sendToVoicemail(on = false, incoming = true, number = "+15551234567", inContacts = false))
    }

    @Test fun contactsAlwaysRing() {
        assertFalse(sendToVoicemail(on = true, incoming = true, number = "+15551234567", inContacts = true))
    }

    @Test fun unsureCallsRing() {
        // Withheld number, or Contacts couldn't be read.
        assertFalse(sendToVoicemail(on = true, incoming = true, number = null, inContacts = null))
        assertFalse(sendToVoicemail(on = true, incoming = true, number = "", inContacts = false))
        assertFalse(sendToVoicemail(on = true, incoming = true, number = "+15551234567", inContacts = null))
    }

    @Test fun wayneCallingOutIsNeverStopped() {
        assertFalse(sendToVoicemail(on = true, incoming = false, number = "+15551234567", inContacts = false))
    }

    @Test fun aNumberWayneCalledLatelyRings() {
        // He rang the pharmacy (not in Contacts); it calls back.
        assertFalse(sendToVoicemail(on = true, incoming = true, number = "+15551234567", inContacts = false, calledLately = true))
    }

    @Test fun calledBeforeMatchesHoweverTheNumberIsWritten() {
        assertTrue(calledBefore("+1 (555) 123-4567", listOf("5551234567")))
        assertTrue(calledBefore("5551234567", listOf("+15551234567")))
        assertFalse(calledBefore("+15559999999", listOf("+15551234567")))
        assertFalse(calledBefore("+15551234567", emptyList()))
        // Too short to trust (a short code): no match.
        assertFalse(calledBefore("12345", listOf("12345")))
    }
}
