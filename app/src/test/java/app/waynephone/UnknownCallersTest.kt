package app.waynephone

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
}
