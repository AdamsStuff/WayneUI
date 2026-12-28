package app.waynephone

import app.waynephone.data.LogText
import app.waynephone.data.Unread
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityLogTest {
    private val at = ZonedDateTime.of(2026, 12, 28, 8, 0, 3, 120_000_000, ZoneId.of("America/New_York"))
    private fun u(key: String, text: String = "hi", time: Long = 100) = Unread(key, "com.whatsapp", "Linda", text, time, false, null)

    @Test fun oneLineEach() {
        assertEquals("2026-12-28T08:00:03.120-05:00  alarm    Alarm 1: stopped twice", LogText.line(at, "alarm", "Alarm 1: stopped\n  twice"))
    }

    @Test fun keepsTwoWeeks() {
        val today = LocalDate.of(2026, 12, 28)
        assertFalse(LogText.expired("2026-12-28.main.txt", today))
        assertFalse(LogText.expired("2026-12-15.main.txt", today))
        assertTrue(LogText.expired("2026-12-14.update.txt", today))
        // The switch's own file, and a day ahead after the clock was wrong.
        assertFalse(LogText.expired("off", today))
        assertFalse(LogText.expired("2027-01-05.main.txt", today))
    }

    @Test fun mergesByTimeAcrossTimeZones() {
        val first = LogText.line(at, "app", "first")
        val second = LogText.line(at.plusSeconds(1).withZoneSameInstant(ZoneId.of("America/Los_Angeles")), "app", "second")
        val third = LogText.line(at.plusSeconds(2), "app", "third")
        assertEquals(listOf(first, second, third), LogText.merge(listOf(first, third, "", second)))
    }

    @Test fun aCrashNeverQuotesItsMessage() {
        val text = LogText.crash(IllegalStateException("tel:5551234567", RuntimeException("Linda: see you Sunday")))
        assertTrue(text, text.startsWith("java.lang.IllegalStateException at "))
        assertTrue(text, "caused by java.lang.RuntimeException" in text && "ActivityLogTest" in text)
        assertFalse(text, "555" in text || "Linda" in text || "Sunday" in text)
    }

    @Test fun saysWhatChangedOnHomeAndWhy() {
        val changes = LogText.changes(
            before = listOf(u("read"), u("more"), u("same")),
            after = listOf(u("more", "and another"), u("same"), u("new"), u("old")),
            why = null, reasons = mapOf("read" to "swiped away"), restored = setOf("old"),
        ).associate { it.first.key to it.second }
        assertEquals(setOf("read", "more", "new", "old"), changes.keys)
        assertEquals("gone from home: swiped away", changes["read"])
        assertEquals("came up on home", changes["new"])
        assertTrue(changes.getValue("more").startsWith("changed"))
        assertTrue(changes.getValue("old").startsWith("still waiting"))
        assertFalse(changes.values.any { "Linda" in it || "another" in it.substringAfter("(another message") })
    }

    @Test fun whatWayneDidComesFirst() {
        val gone = LogText.changes(listOf(u("a")), emptyList(), why = "opened from home", reasons = mapOf("a" to "swiped away")).single()
        assertEquals("gone from home: opened from home", gone.second)
    }
}
