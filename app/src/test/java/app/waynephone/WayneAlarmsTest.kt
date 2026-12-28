package app.waynephone

import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmMath
import app.waynephone.data.WayneAlarm
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WayneAlarmsTest {
    private val ny = ZoneId.of("America/New_York")
    private fun alarm(h: Int, m: Int, days: AlarmDays = AlarmDays.EVERY_DAY, slot: Int = 0) =
        WayneAlarm(slot, h, m, "Morning tablets", days, true)
    private fun at(y: Int, mo: Int, d: Int, h: Int, m: Int) = ZonedDateTime.of(y, mo, d, h, m, 0, 0, ny)

    @Test fun laterToday() {
        assertEquals(at(2026, 12, 7, 8, 0), AlarmMath.next(alarm(8, 0), at(2026, 12, 7, 6, 30)))
    }

    @Test fun alreadyPastMeansTomorrow() {
        assertEquals(at(2026, 12, 8, 8, 0), AlarmMath.next(alarm(8, 0), at(2026, 12, 7, 8, 0)))
        assertEquals(at(2026, 12, 8, 8, 0), AlarmMath.next(alarm(8, 0), at(2026, 12, 7, 21, 0)))
    }

    @Test fun weekdaysSkipTheWeekend() {
        // Friday evening, 2026-12-11 → Monday 2026-12-14.
        assertEquals(at(2026, 12, 14, 7, 30), AlarmMath.next(alarm(7, 30, AlarmDays.WEEKDAYS), at(2026, 12, 11, 20, 0)))
    }

    @Test fun weekendsSkipTheWeek() {
        assertEquals(at(2026, 12, 12, 9, 0), AlarmMath.next(alarm(9, 0, AlarmDays.WEEKENDS), at(2026, 12, 7, 10, 0)))
    }

    @Test fun springForwardStillRings() {
        // 2026-03-08: 2:00 to 3:00 AM doesn't happen in New York. A 2:30 alarm rings at 3:30, the same moment.
        val t = AlarmMath.next(alarm(2, 30), at(2026, 3, 8, 1, 0))
        assertEquals(8, t.dayOfMonth)
        assertEquals(3, t.hour)
    }

    @Test fun fallBackKeepsTheClockTime() {
        // 2026-11-01: the day after, 8 AM is still 8 AM on the clock.
        val t = AlarmMath.next(alarm(8, 0), at(2026, 11, 1, 9, 0))
        assertEquals(at(2026, 11, 2, 8, 0), t)
        assertEquals(8, AlarmMath.next(alarm(8, 0), at(2026, 10, 31, 9, 0)).hour)
    }

    @Test fun flyingPastAnAlarmDoesntSkipIt() {
        val due = at(2026, 12, 7, 8, 0).toInstant().toEpochMilli()
        fun jumped(zone: String, now: ZonedDateTime, a: WayneAlarm = alarm(8, 0)) =
            AlarmMath.jumpedOver(a, due, ny, now.withZoneSameInstant(ZoneId.of(zone)))
        val halfSix = at(2026, 12, 7, 6, 30)
        // London: 11:30 AM there, so 8 AM has gone by, but the ring hasn't come yet.
        assertEquals(true, jumped("Europe/London", halfSix))
        // West, 8 AM is still ahead; at home nothing changed; and once it's due it isn't "jumped".
        assertEquals(false, jumped("America/Los_Angeles", halfSix))
        assertEquals(false, jumped("America/New_York", halfSix))
        assertEquals(false, jumped("Europe/London", at(2026, 12, 7, 8, 0)))
        // Landed the evening before: tomorrow's 8 AM is still ahead there.
        assertEquals(false, jumped("Europe/London", at(2026, 12, 6, 18, 0)))
        // "Coming up" on home shows the ring Android has, not tomorrow's.
        assertEquals(due, AlarmMath.nextAsEvent(listOf(alarm(8, 0)), halfSix.withZoneSameInstant(ZoneId.of("Europe/London"))) { due }!!.begin)
    }

    @Test fun flyingWestDoesntRingTwiceInADay() {
        val rang = at(2026, 12, 7, 8, 0).toInstant().toEpochMilli()
        fun next(zone: String, now: ZonedDateTime, rangAt: Long = rang, rangZone: ZoneId = ny) =
            AlarmMath.nextOnce(alarm(8, 0), now.withZoneSameInstant(ZoneId.of(zone)), rangAt, rangZone).toLocalDateTime().toString()
        // Rang at 8 in New York; it's 7 AM in Los Angeles, so 8 comes round again: not until tomorrow.
        assertEquals("2026-12-08T08:00", next("America/Los_Angeles", at(2026, 12, 7, 10, 0)))
        // Left before it rang: it rings at 8 there. And the day after, as always.
        assertEquals("2026-12-07T08:00", next("America/Los_Angeles", at(2026, 12, 7, 7, 0), rangAt = 0L))
        assertEquals("2026-12-08T08:00", next("America/Los_Angeles", at(2026, 12, 8, 10, 0)))
        // Same zone, clock put back because it was wrong: still rings.
        assertEquals("2026-12-07T08:00", next("America/New_York", at(2026, 12, 7, 7, 0)))
        // Tokyo to Los Angeles: 8 AM on the same date is 17 hours after the last one, so it rings.
        val tokyo = ZoneId.of("Asia/Tokyo")
        val there = ZonedDateTime.of(2026, 12, 8, 8, 0, 0, 0, tokyo)
        assertEquals("2026-12-08T08:00", next("America/Los_Angeles", there.plusHours(11), there.toInstant().toEpochMilli(), tokyo))
    }

    @Test fun saveAndLoad() {
        val list = listOf(alarm(8, 0), alarm(18, 5, AlarmDays.WEEKDAYS, slot = 2).copy(name = "Evening tablets", on = false))
        assertEquals(list, AlarmMath.decode(AlarmMath.encode(list)))
        assertEquals(emptyList<WayneAlarm>(), AlarmMath.decode(null))
        assertEquals(emptyList<WayneAlarm>(), AlarmMath.decode("junk\n7|1|1|EVERY_DAY|1|Out of range"))
    }

    @Test fun nextAlarmJoinsTheCalendarInOrder() {
        val now = at(2026, 12, 7, 7, 0)
        val dentist = app.waynephone.data.Event(5, "Dentist", at(2026, 12, 7, 10, 0).toInstant().toEpochMilli(), 0, false)
        val alarms = listOf(alarm(8, 0), alarm(18, 0, slot = 1).copy(name = "Evening tablets"))
        val out = AlarmMath.withNextAlarm(listOf(dentist), alarms, now)
        assertEquals(listOf("Alarm: Morning tablets", "Dentist"), out.map { it.title })
        assertEquals(-1L, out.first().id)
        assertEquals(listOf(dentist), AlarmMath.withNextAlarm(listOf(dentist), alarms.map { it.copy(on = false) }, now))
    }

    @Test fun homeSaysWhenAnAlarmIsWithinFourHours() {
        val alarms = listOf(alarm(8, 0), alarm(20, 0, slot = 1).copy(name = "Evening tablets"))
        assertNull(AlarmMath.ringSoon(alarms, at(2026, 12, 7, 15, 59)))
        val soon = AlarmMath.ringSoon(alarms, at(2026, 12, 7, 16, 0))!!
        assertEquals("Evening tablets", soon.alarm.name)
        assertEquals(at(2026, 12, 7, 20, 0).toInstant().toEpochMilli(), soon.at)
        // Over midnight; and never one that's off.
        assertEquals(0, AlarmMath.ringSoon(listOf(alarm(1, 0)), at(2026, 12, 7, 22, 0))!!.alarm.slot)
        assertNull(AlarmMath.ringSoon(alarms.map { it.copy(on = false) }, at(2026, 12, 7, 16, 0)))
        // Snoozed at 8 until 8:10: that ring, not tomorrow's.
        val snoozed = at(2026, 12, 7, 20, 10).toInstant().toEpochMilli()
        assertEquals(snoozed, AlarmMath.ringSoon(alarms, at(2026, 12, 7, 20, 1)) { if (it == 1) snoozed else 0L }!!.at)
    }

    @Test fun anyNameCanBeTyped() {
        assertEquals("Water the plants", AlarmMath.savedName(" Water the plants "))
        assertEquals("Alarm", AlarmMath.savedName("  "))
        assertEquals(20, AlarmMath.typedName("x".repeat(50)).length)
        assertEquals("x".repeat(19), AlarmMath.typedName("x".repeat(19) + "\uD83D\uDE00"))
        // Pasted line breaks and the separator can't break how alarms are saved.
        val odd = alarm(8, 0).copy(name = AlarmMath.savedName("Tea | 2\nscones\u2028"))
        assertEquals("Tea | 2 scones", odd.name)
        assertEquals(listOf(odd), AlarmMath.decode(AlarmMath.encode(listOf(odd))))
    }

    @Test fun anAlarmWithNoNameIsJustAlarmOnHome() {
        val now = at(2026, 12, 7, 7, 0)
        assertEquals("Alarm", AlarmMath.nextAsEvent(listOf(alarm(8, 0).copy(name = AlarmMath.NO_NAME)), now)!!.title)
    }

    @Test fun aMissedAlarmKeepsItsDay() {
        val friday = java.time.LocalDate.of(2026, 12, 11)
        val line = AlarmMath.missedLine("Morning tablets", friday, "8 AM")
        assertEquals("Morning tablets, today 8 AM", AlarmMath.missedText(line, friday))
        assertEquals("Morning tablets, Fri 8 AM", AlarmMath.missedText(line, friday.plusDays(3)))
        assertEquals("Morning tablets, Dec 11 8 AM", AlarmMath.missedText(line, friday.plusDays(7)))
        // Saved by an older version.
        assertEquals("Morning tablets, 8 AM", AlarmMath.missedText("Morning tablets, 8 AM", friday))
        assertEquals("Timer", AlarmMath.missedText("Timer", friday))
    }

    @Test fun aSnoozePastMidnightBelongsToTheDayBefore() {
        val late = alarm(23, 45)
        assertEquals(at(2026, 12, 11, 0, 0).toLocalDate(), AlarmMath.dayOf(late, at(2026, 12, 11, 23, 45)))
        assertEquals(at(2026, 12, 11, 0, 0).toLocalDate(), AlarmMath.dayOf(late, at(2026, 12, 12, 0, 25)))
    }

    @Test fun missedOnesAreListedNewestFirst() {
        assertEquals(listOf("c", "b", "a"), AlarmMath.missedShown(listOf("a", "b", "c")))
        assertEquals(listOf("e", "d"), AlarmMath.missedShown(listOf("a", "b", "c", "d", "e")))
    }

    @Test fun alarmsSavedWhenThereWereThreeStillLoad() {
        val saved = "0|8|0|EVERY_DAY|1|Morning tablets\n1|12|30|WEEKDAYS|0|Midday tablets\n2|20|30|EVERY_DAY|1|Evening tablets"
        val alarms = AlarmMath.decode(saved)
        assertEquals(listOf("Morning tablets", "Midday tablets", "Evening tablets"), alarms.map { it.name })
        assertEquals(listOf(true, false, true), alarms.map { it.on })
        assertEquals(saved, AlarmMath.encode(alarms))
        assertEquals(3, AlarmMath.freeSlot(alarms))
    }

    @Test fun sixAlarmsSaveAndLoadApartFromTheTimer() {
        val six = (0 until 6).map { alarm(8 + it, 0, slot = it) }
        assertEquals(six, AlarmMath.decode(AlarmMath.encode(six)))
        assertEquals(true, app.waynephone.data.AlarmScheduler.TIMER !in 0 until AlarmMath.MAX)
    }

    @Test fun aCardOnTheClockPageSplitsMoreThanThreeAlarms() {
        assertEquals(1, AlarmMath.pages(6, card = false))
        assertEquals(listOf(1, 1, 2, 2), listOf(0, 3, 4, 6).map { AlarmMath.pages(it, card = true) })
    }

    @Test fun sixSlots() {
        assertEquals(0, AlarmMath.freeSlot(emptyList()))
        assertEquals(1, AlarmMath.freeSlot(listOf(alarm(8, 0, slot = 0), alarm(9, 0, slot = 2))))
        assertNull(AlarmMath.freeSlot((0 until 6).map { alarm(8, 0, slot = it) }))
    }

    @Test fun aLateRingStillRingsForAnHourThenCountsAsMissed() {
        val eight = at(2026, 12, 7, 8, 0).toInstant().toEpochMilli()
        assertEquals(AlarmMath.Due.UPCOMING, AlarmMath.due(eight, eight - 1))
        assertEquals(AlarmMath.Due.RING_NOW, AlarmMath.due(eight, eight))
        assertEquals(AlarmMath.Due.RING_NOW, AlarmMath.due(eight, eight + 60 * 60_000L))
        assertEquals(AlarmMath.Due.MISSED, AlarmMath.due(eight, eight + 60 * 60_000L + 1))
    }
}
