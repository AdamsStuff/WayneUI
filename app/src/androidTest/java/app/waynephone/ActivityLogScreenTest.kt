package app.waynephone

import android.content.Intent
import androidx.compose.ui.test.isToggleable
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.waynephone.data.ActivityLog
import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmStore
import app.waynephone.data.RingService
import app.waynephone.data.WayneAlarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The log has what happened, without names or words, and Share log hands it over. */
@RunWith(AndroidJUnit4::class)
class ActivityLogScreenTest : WayneTest() {
    override fun configure(c: android.content.Context) {
        // Empty, and on.
        ActivityLog.setOn(c, false)
        ActivityLog.setOn(c, true)
        Prefs.saveUnreadApps(c, setOf(Defaults.WHATSAPP, Defaults.dialer(c)))
    }

    private fun assertPrivate(log: String) =
        listOf("Lindakins", "Sunday", "5551234", "tablets").forEach { assertFalse("\"$it\" in the log:\n$log", it in log) }

    /** One test, not three: each takes most of a minute to close Home, and a run has a time limit. */
    @Test
    fun logsWithoutNamesThenSharesAndTurnsOff() {
        assertHome()
        arrive(message("Lindakins", "See you Sunday"), missedCall("Bobbert", "5551234567"))
        arrive(missedCall("Bobbert", "5551234567"))
        val log = ActivityLog.text(ctx)
        assertTrue(log, Regex("message +WhatsApp, person \\d+: came up on home").containsMatchIn(log))
        assertTrue(log, Regex("message +WhatsApp, person \\d+: gone from home").containsMatchIn(log))
        assertTrue(log, Regex("message +missed call, .*person \\d+: came up on home").containsMatchIn(log))
        assertPrivate(log)
        assertFalse(log, "Bobbert" in log)
        alarmFromSetToStopped()
        pressHome()
        shareAndTurnOff()
    }

    private fun alarmFromSetToStopped() {
        allowAlarms()
        AlarmStore.save(ctx, WayneAlarm(0, 8, 0, "Morning tablets", AlarmDays.EVERY_DAY, true))
        AlarmStore.setSnooze(ctx, 0, System.currentTimeMillis() + 3_000)
        compose.waitUntil(30_000) { RingService.ringing.value != null }
        instrumentation.runOnMainSync { RingService.stop(ctx) }
        val log = ActivityLog.text(ctx)
        listOf("set to ring", "Android says it's time", "RINGING, due", "stopped").forEach { assertTrue("\"$it\" in\n$log", "Alarm 1 (8 AM): $it" in log) }
        assertPrivate(log)
    }

    private fun shareAndTurnOff() {
        assertHome()
        holdDate()
        tap("Share log")
        tap("Share the log")
        compose.waitUntil(15_000) { runCatching { intended(hasAction(Intent.ACTION_CHOOSER)) }.isSuccess }
        tap(isToggleable(), what = "Keep a log")
        compose.waitUntil(5_000) { !ActivityLog.isOn(ctx) }
        ActivityLog.add(ctx, "app") { "after it was turned off" }
        val log = ActivityLog.text(ctx)
        assertFalse(log, "after it was turned off" in log)
        ActivityLog.setOn(ctx, true)
        assertEquals(true, ActivityLog.isOn(ctx))
    }
}
