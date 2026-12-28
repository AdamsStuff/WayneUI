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
        fun jumped(zone: String, now: ZonedDateTime) =
            AlarmMath.jumpedOver(due, ny, now.withZoneSameInstant(ZoneId.of(zone)))
        val halfSix = at(2026, 12, 7, 6, 30)
        // London: 11:30 AM there, so 8 AM has gone by, but the ring hasn't come yet.
        assertEquals(true, jumped("Europe/London", halfSix))
        // West, 8 AM is still ahead; at home nothing changed; and once it's due it isn't "jumped".
        assertEquals(false, jumped("America/Los_Angeles", halfSix))
        assertEquals(false, jumped("America/New_York", halfSix))
        assertEquals(false, jumped("Europe/London", at(2026, 12, 7, 8, 0)))
        // Landed the evening before: tomorrow's 8 AM is still ahead there.
        assertEquals(false, jumped("Europe/London", at(2026, 12, 6, 18, 0)))
        // The bar on home shows the ring Android has, not tomorrow's.
        assertEquals(due, AlarmMath.nextRing(listOf(alarm(8, 0)), halfSix.withZoneSameInstant(ZoneId.of("Europe/London"))) { due }!!.at)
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

    @Test fun theBarOnHomeSaysWhenTheNextOneRings() {
        val alarms = listOf(alarm(8, 0), alarm(20, 0, slot = 1).copy(name = "Evening tablets"))
        val now = at(2026, 12, 7, 16, 0)
        fun ms(t: ZonedDateTime) = t.toInstant().toEpochMilli()
        val next = AlarmMath.nextRing(alarms, now)!!
        assertEquals("Evening tablets", next.alarm.name)
        assertEquals("8 PM", TimeText.ring(next.at, ms(now), ny))
        // Late in the evening it's tomorrow's; for an alarm on weekdays only, Monday's.
        val late = at(2026, 12, 11, 21, 0)
        assertEquals("tomorrow 8 AM", TimeText.ring(AlarmMath.nextRing(alarms, late)!!.at, ms(late), ny))
        assertEquals("Monday 8:30 AM", TimeText.ring(AlarmMath.nextRing(listOf(alarm(8, 30, AlarmDays.WEEKDAYS)), late)!!.at, ms(late), ny))
        // Never one that's off.
        assertNull(AlarmMath.nextRing(alarms.map { it.copy(on = false) }, now))
        // Snoozed at 8 until 8:10: that ring, not tomorrow's.
        val snoozed = ms(at(2026, 12, 7, 20, 10))
        assertEquals(snoozed, AlarmMath.nextRing(alarms, at(2026, 12, 7, 20, 1)) { if (it == 1) snoozed else 0L }!!.at)
    }

    /** Every 4 hours, 8 AM to 8 PM. */
    private val drops = alarm(8, 0).copy(name = "Eye drops", every = 4, rings = 4)

    @Test fun aRepeatingAlarmRingsThroughTheDay() {
        fun next(h: Int, m: Int) = AlarmMath.next(drops, at(2026, 12, 7, h, m))
        assertEquals(at(2026, 12, 7, 8, 0), next(3, 0))
        assertEquals(at(2026, 12, 7, 12, 0), next(8, 0))
        assertEquals(at(2026, 12, 7, 20, 0), next(16, 1))
        assertEquals(at(2026, 12, 8, 8, 0), next(20, 0))
        // Friday's last ring, weekdays only: then Monday.
        assertEquals(at(2026, 12, 14, 8, 0), AlarmMath.next(drops.copy(days = AlarmDays.WEEKDAYS), at(2026, 12, 11, 20, 0)))
    }

    @Test fun aRepeatingAlarmCanRunPastMidnight() {
        // 6 PM, 10 PM, 2 AM; weekdays: Friday's 2 AM ring is on Saturday, and Sunday has none.
        val night = alarm(18, 0, AlarmDays.WEEKDAYS).copy(every = 4, rings = 3)
        assertEquals(at(2026, 12, 12, 2, 0), AlarmMath.next(night, at(2026, 12, 11, 22, 0)))
        assertEquals(at(2026, 12, 14, 18, 0), AlarmMath.next(night, at(2026, 12, 12, 2, 0)))
        // Day and night: 6 AM, noon, 6 PM, midnight, 6 AM...
        val always = alarm(6, 0).copy(every = 6, rings = AlarmMath.maxRings(6))
        assertEquals(listOf(12, 18, 0, 6, 12), generateSequence(at(2026, 12, 7, 6, 0)) { AlarmMath.next(always, it) }.drop(1).take(5).map { it.hour }.toList())
    }

    @Test fun aRepeatingAlarmOverTheClockChanges() {
        // Every 2 hours from midnight on 2026-03-08, when 2 AM doesn't happen: it rings at 3, then 4.
        val a = alarm(0, 0).copy(every = 2, rings = 12)
        val rings = generateSequence(at(2026, 3, 7, 23, 30)) { AlarmMath.next(a, it) }.drop(1).take(4).map { it.hour }.toList()
        assertEquals(listOf(0, 3, 4, 6), rings)
    }

    @Test fun noRepeatRunsIntoTheNextDays() {
        for (every in 1..AlarmMath.EVERY_MAX) {
            val a = AlarmMath.repeating(alarm(8, 0), every, span = 24)
            val day = at(2026, 12, 7, 0, 0).toLocalDate()
            assertEquals("every $every", true, AlarmMath.ringsOn(a, day).last() < day.plusDays(1).atTime(8, 0))
            assertEquals("every $every", true, a.rings >= 2)
        }
    }

    @Test fun changingTheHoursKeepsTheLastRingClose() {
        assertEquals(listOf(13, 7, 5, 4, 3, 3), (1..6).map { AlarmMath.repeating(alarm(8, 0), it, span = 12).rings })
        assertEquals(alarm(8, 0), AlarmMath.repeating(drops.copy(name = "Morning tablets"), 0, span = 12))
    }

    @Test fun aRepeatingAlarmInWords() {
        assertEquals("Every 4 hours, 8 AM to 8 PM, every day", AlarmMath.summary(drops))
        assertEquals("Every 12 hours, 8 AM and 8 PM, every day", AlarmMath.summary(drops.copy(every = 12, rings = 2)))
        assertEquals("Every hour, day and night, weekdays", AlarmMath.summary(drops.copy(every = 1, rings = 24, days = AlarmDays.WEEKDAYS)))
        assertEquals("8 AM, every day", AlarmMath.summary(alarm(8, 0)))
    }

    @Test fun aRepeatingAlarmSavesAndLoads() {
        assertEquals("0|8|0|EVERY_DAY+4x4|1|Eye drops", AlarmMath.encode(listOf(drops)))
        assertEquals(listOf(drops), AlarmMath.decode(AlarmMath.encode(listOf(drops))))
        // A damaged one is made to fit, not lost.
        assertEquals(24, AlarmMath.decode("0|8|0|EVERY_DAY+1x99|1|A").single().rings)
    }

    @Test fun aMissedRepeatSaysWhichRing() {
        assertEquals("12 PM", AlarmMath.timeOf(drops, at(2026, 12, 7, 12, 40)))
        // The 10 PM and 2 AM rings of an alarm that starts at 6 PM.
        val night = alarm(18, 0).copy(every = 4, rings = 3)
        assertEquals("10 PM", AlarmMath.timeOf(night, at(2026, 12, 8, 0, 30)))
        assertEquals(at(2026, 12, 7, 0, 0).toLocalDate(), AlarmMath.dayOf(night, at(2026, 12, 8, 0, 30)))
        assertEquals(at(2026, 12, 8, 0, 0).toLocalDate(), AlarmMath.dayOf(night, at(2026, 12, 8, 2, 0)))
    }

    @Test fun ringsThatPassedWithThePhoneOff() {
        // Off from 7 AM to 4:30 PM: 8 is missed, and so is noon; 4 PM is late.
        assertEquals(listOf(12, 16), AlarmMath.passed(drops, at(2026, 12, 7, 8, 0), at(2026, 12, 7, 16, 30)).map { it.hour })
        assertEquals(emptyList<ZonedDateTime>(), AlarmMath.passed(alarm(8, 0), at(2026, 12, 7, 8, 0), at(2026, 12, 7, 16, 30)))
        // Once a day, off since the evening before last: yesterday's is missed, today's is 10 minutes late.
        assertEquals(listOf(at(2026, 12, 8, 8, 0)), AlarmMath.passed(alarm(8, 0), at(2026, 12, 7, 8, 0), at(2026, 12, 8, 8, 10)))
    }

    @Test fun aRepeatingAlarmOnAFlightWest() {
        // Rang at noon in New York, 9 AM in Los Angeles: the next there is noon, 3 hours on.
        val rang = at(2026, 12, 7, 12, 0)
        fun next(rangAt: ZonedDateTime, now: ZonedDateTime) =
            AlarmMath.nextOnce(drops, now.withZoneSameInstant(ZoneId.of("America/Los_Angeles")), rangAt.toInstant().toEpochMilli(), ny).hour
        assertEquals(12, next(rang, rang.plusMinutes(5)))
        // New York to Chicago: 8 AM comes round again an hour later. Under 2 hours after the last one, it waits for the one after.
        assertEquals(12, AlarmMath.nextOnce(drops, at(2026, 12, 7, 8, 5).withZoneSameInstant(ZoneId.of("America/Chicago")), at(2026, 12, 7, 8, 0).toInstant().toEpochMilli(), ny).hour)
    }

    @Test fun turningOnBringsBackTheOnesThatWereOn() {
        val alarms = listOf(alarm(8, 0), alarm(12, 0, slot = 1), alarm(20, 0, slot = 2)).map { it.copy(on = false) }
        assertEquals(listOf(0, 2), AlarmMath.toTurnOn(alarms, setOf(0, 2)).map { it.slot })
        // Turned off one by one, or the ones that were on are deleted since: all of them.
        assertEquals(3, AlarmMath.toTurnOn(alarms, emptySet()).size)
        assertEquals(3, AlarmMath.toTurnOn(alarms, setOf(5)).size)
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
