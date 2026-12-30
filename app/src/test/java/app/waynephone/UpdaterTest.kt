package app.waynephone

import android.media.AudioManager
import app.waynephone.data.Offer
import app.waynephone.data.UpdateRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    private val sha = "0123456789abcdef".repeat(4)
    private val now = 1_000_000_000L
    private fun quiet(screenOn: Boolean = false, audio: Int = AudioManager.MODE_NORMAL, alarmIn: Long? = null) =
        UpdateRules.quiet(screenOn, audio, alarmIn?.let { now + it }, now)

    @Test fun readsTheSentVersion() {
        assertEquals(Offer(154, sha), UpdateRules.parse("154 $sha\n"))
    }

    @Test fun anythingElseIsIgnored() {
        listOf("", "154", "154 abc", "<html>Not Found</html>", "99999999999 $sha", "-1 $sha", "154 $sha extra").forEach { assertNull(it, UpdateRules.parse(it)) }
    }

    @Test fun findsTheFilesOfARelease() {
        val release = """{"id":1,"assets":[{"name":"WayneUI.apk","url":"https://a/1"},{"name":"version.txt","url":"https://a/2"}]}"""
        assertEquals("https://a/2", UpdateRules.asset(release, "version.txt"))
        assertEquals("https://a/1", UpdateRules.asset(release, "WayneUI.apk"))
        listOf("""{"assets":[]}""", "{}", "<html>").forEach { assertNull(it, UpdateRules.asset(it, "version.txt")) }
    }

    @Test fun waitsForThePhoneToBeUnused() {
        assertTrue(quiet())
        assertFalse(quiet(screenOn = true))
        // The screen is off with the phone held to his ear.
        assertFalse(quiet(audio = AudioManager.MODE_IN_CALL))
        assertFalse(quiet(audio = AudioManager.MODE_IN_COMMUNICATION))
        assertFalse(quiet(audio = AudioManager.MODE_RINGTONE))
    }

    @Test fun keepsClearOfAlarms() {
        // A ringing alarm has its check-up ring a minute ahead.
        assertFalse(quiet(alarmIn = 60_000L))
        assertFalse(quiet(alarmIn = UpdateRules.CLEAR_MS))
        assertTrue(quiet(alarmIn = UpdateRules.CLEAR_MS + 1))
    }
}
