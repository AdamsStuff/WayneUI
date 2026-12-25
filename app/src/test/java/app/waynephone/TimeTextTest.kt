package app.waynephone

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class TimeTextTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    // Friday, Nov 27 2026, 10:45 PM
    private val now = at(2026, 11, 27, 22, 45)

    @Test fun ago() {
        assertEquals("just now", TimeText.ago(now, now - 20_000, zone))
        assertEquals("5 min", TimeText.ago(now, now - 5 * 60_000, zone))
        assertEquals("9:12 PM", TimeText.ago(now, at(2026, 11, 27, 21, 12), zone))
        assertEquals("yesterday 3 PM", TimeText.ago(now, at(2026, 11, 26, 15), zone))
        assertEquals("Mon 8:30 AM", TimeText.ago(now, at(2026, 11, 23, 8, 30), zone))
        assertEquals("Nov 2", TimeText.ago(now, at(2026, 11, 2, 8), zone))
    }

    @Test fun agoShort() {
        assertEquals("5 min", TimeText.agoShort(now, now - 5 * 60_000, zone))
        assertEquals("9:12 PM", TimeText.agoShort(now, at(2026, 11, 27, 21, 12), zone))
        assertEquals("yesterday", TimeText.agoShort(now, at(2026, 11, 26, 15), zone))
        assertEquals("Mon", TimeText.agoShort(now, at(2026, 11, 23, 8, 30), zone))
        assertEquals("Nov 2", TimeText.agoShort(now, at(2026, 11, 2, 8), zone))
    }

    @Test fun missedDay() {
        val today = LocalDate.of(2026, 11, 27)
        assertEquals("today 8 AM", TimeText.missed(today, "8 AM", today))
        assertEquals("Thu 8 AM", TimeText.missed(today.minusDays(1), "8 AM", today))
        assertEquals("Sat 8 AM", TimeText.missed(today.minusDays(6), "8 AM", today))
        // A week later the day name alone would read as today.
        assertEquals("Nov 20 8 AM", TimeText.missed(today.minusDays(7), "8 AM", today))
        assertEquals("today", TimeText.missed(today, "", today))
    }

    @Test fun eventLabels() {
        assertEquals("Today 11 PM", TimeText.event(at(2026, 11, 27, 23), false, now, zone))
        assertEquals("Tomorrow 2 PM", TimeText.event(at(2026, 11, 28, 14), false, now, zone))
        assertEquals("Tuesday 10:30 AM", TimeText.event(at(2026, 12, 1, 10, 30), false, now, zone))
        // All-day events are stored at UTC midnight.
        val sundayAllDay = LocalDate.of(2026, 11, 29).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals("Sunday", TimeText.event(sundayAllDay, true, now, zone))
        assertEquals("Dec 10 9 AM", TimeText.event(at(2026, 12, 10, 9), false, now, zone))
    }

    @Test fun clockAndDate() {
        assertEquals("10:45", TimeText.clock(now, zone))
        assertEquals("PM", TimeText.amPm(now, zone))
        assertEquals("Friday, November 27", TimeText.date(now, zone))
    }
}
