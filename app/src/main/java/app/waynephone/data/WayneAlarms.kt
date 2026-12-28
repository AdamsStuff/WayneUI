package app.waynephone.data

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import app.waynephone.MainActivity
import app.waynephone.TimeText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/*
 * WayneUI's own alarms and timer, so Wayne never meets Samsung Clock's swipe-to-dismiss screen.
 * They're for his medication, so: Android's alarm-clock API (fires on time in Doze), saved in
 * device-protected storage and rescheduled after a restart (even before the first unlock), a clock
 * or time zone change and an app update, and a home-screen warning when anything could stop one.
 */

enum class AlarmDays(val label: String) {
    EVERY_DAY("Every day"),
    WEEKDAYS("Weekdays"),
    WEEKENDS("Weekends"),
    ;

    fun has(d: DayOfWeek) = when (this) {
        EVERY_DAY -> true
        WEEKDAYS -> d.value <= 5
        WEEKENDS -> d.value >= 6
    }
}

/**
 * One of Wayne's alarms. [slot] is 0 until [AlarmMath.MAX]. One that repeats through the day rings [rings] times,
 * [every] hours apart, starting at [hour]:[minute] (it may run past midnight); it's switched on and off as one.
 */
data class WayneAlarm(
    val slot: Int,
    val hour: Int,
    val minute: Int,
    val name: String,
    val days: AlarmDays,
    val on: Boolean,
    /** Hours between rings, or 0 to ring once a day. */
    val every: Int = 0,
    val rings: Int = 1,
) {
    val repeats get() = every > 0
    val minuteOfDay get() = hour * 60 + minute
    val named get() = name != AlarmMath.NO_NAME
}

/** The next ring of [alarm], at [at] (ms). */
data class NextRing(val alarm: WayneAlarm, val at: Long)

object AlarmMath {
    /** Room for six alarms: what fits on the Clock page. Stays below [AlarmScheduler.TIMER], the timer's slot. */
    const val MAX = 6

    /** Up to this many get tall rows on the Clock page; more get shorter ones. */
    const val ROOMY = 3

    /** Pages the Clock page's list needs: one, unless a card (missed alarm, problem) takes the room of all but [ROOMY]. */
    fun pages(count: Int, card: Boolean): Int = if (card) maxOf(1, (count + ROOMY - 1) / ROOMY) else 1

    /** A ring Android couldn't deliver (phone off, restarted) still rings if it's at most this late; after that it's missed. */
    const val LATE_MS = 60 * 60_000L

    enum class Due { UPCOMING, RING_NOW, MISSED }

    /** What to do now about a ring that was set for [at]. */
    fun due(at: Long, now: Long): Due = when {
        at > now -> Due.UPCOMING
        now - at <= LATE_MS -> Due.RING_NOW
        else -> Due.MISSED
    }

    /** What an alarm is called until someone types a name for it. */
    const val NO_NAME = "Alarm"

    /** The longest name that fits an alarm's row on the Clock page. */
    const val NAME_MAX = 20

    /** A name as it's typed: one line (alarms are saved one per line), at most [NAME_MAX] long. */
    fun typedName(s: String): String {
        val cut = s.replace(Regex("[\\p{Cntrl}\\u2028\\u2029]"), " ").take(NAME_MAX)
        // Not half an emoji.
        return if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut
    }

    /** The name to save for what was typed: left empty, it's just [NO_NAME]. */
    fun savedName(typed: String): String = typedName(typed).trim().ifEmpty { NO_NAME }

    /** The most hours apart a repeating alarm can ring: twice a day. */
    const val EVERY_MAX = 12

    /** The most rings a day at [every] hours apart: the last comes before the next day's first. */
    fun maxRings(every: Int): Int = (24 + every - 1) / every

    /** [a] ringing every [every] hours for as much of [span] hours as that fills; [every] 0 for once a day. */
    fun repeating(a: WayneAlarm, every: Int, span: Int): WayneAlarm =
        if (every == 0) a.copy(every = 0, rings = 1)
        else a.copy(every = every, rings = (span / every + 1).coerceIn(2, maxRings(every)))

    /** The times [a] rings for the day starting on [day], in order. The later ones can be past midnight. */
    fun ringsOn(a: WayneAlarm, day: LocalDate): List<LocalDateTime> =
        (0 until a.rings).map { day.atTime(a.hour, a.minute).plusHours(1L * a.every * it) }

    /** "8 AM to 8 PM" for a repeating alarm, "8 AM and 8 PM" for just two rings, or "day and night" when it never rests. */
    fun hours(a: WayneAlarm): String {
        val times = ringsOn(a, LocalDate.EPOCH).map { TimeText.time(it.toLocalTime()) }
        return when {
            a.rings == 2 -> "${times[0]} and ${times[1]}"
            a.rings == maxRings(a.every) -> "day and night"
            else -> "${times.first()} to ${times.last()}"
        }
    }

    fun everyText(a: WayneAlarm): String = if (a.every == 1) "Every hour" else "Every ${a.every} hours"

    /** When [a] rings, in words: "8 AM, every day", "Every 4 hours, 8 AM to 8 PM, every day". */
    fun summary(a: WayneAlarm): String =
        (if (a.repeats) "${everyText(a)}, ${hours(a)}" else TimeText.time(LocalTime.of(a.hour, a.minute))) + ", ${a.days.label.lowercase()}"

    /**
     * The next time [a] rings, strictly after [now]. A time skipped by the clocks going forward
     * rings at the first moment after the gap; a time that happens twice rings the first time.
     */
    fun next(a: WayneAlarm, now: ZonedDateTime): ZonedDateTime {
        // From yesterday, whose last rings can come after midnight.
        var d = now.toLocalDate().minusDays(1)
        repeat(10) {
            if (a.days.has(d.dayOfWeek)) {
                ringsOn(a, d).map { it.atZone(now.zone) }.firstOrNull { it.isAfter(now) }?.let { return it }
            }
            d = d.plusDays(1)
        }
        error("no day found")
    }

    /** Every time [a] should have rung after [from], up to and including [now]. */
    fun passed(a: WayneAlarm, from: ZonedDateTime, now: ZonedDateTime): List<ZonedDateTime> =
        generateSequence(next(a, from.withZoneSameInstant(now.zone))) { next(a, it) }.takeWhile { !it.isAfter(now) }.toList()

    /**
     * Whether flying east jumped the clock past the ring that was set for [at] in [zone]: that day's
     * time has gone by here, though the moment itself is still to come. (Flying west, the time is still ahead.)
     */
    fun jumpedOver(at: Long, zone: ZoneId, now: ZonedDateTime): Boolean {
        val set = Instant.ofEpochMilli(at)
        if (zone == now.zone || !set.isAfter(now.toInstant())) return false
        return !set.atZone(zone).toLocalDateTime().atZone(now.zone).isAfter(now)
    }

    /**
     * [next], but not a second time on a day [a] already rang, when flying west put its time ahead again.
     * [rangAt] is when it last rang (0 = never), in [rangZone]. Over the date line the same date can be most of
     * a day later, so from 12 hours on it rings. A repeating alarm only skips one that's less than half its hours
     * after the last. Only after a zone change: a corrected clock mustn't cost a ring.
     */
    fun nextOnce(a: WayneAlarm, now: ZonedDateTime, rangAt: Long, rangZone: ZoneId?): ZonedDateTime {
        val t = next(a, now)
        if (rangAt == 0L || rangZone == null || rangZone == now.zone) return t
        if (a.repeats) return if (t.toInstant().toEpochMilli() - rangAt < a.every * 30 * 60_000L) next(a, t) else t
        val rang = Instant.ofEpochMilli(rangAt).atZone(rangZone)
        val again = rang.toLocalDate() == t.toLocalDate() && t.toInstant().toEpochMilli() - rangAt < 12 * 60 * 60_000L
        return if (again) next(a, t) else t
    }

    /** The next alarm to ring, or null when none is on. [dueAt] is when a slot's ring is set for with Android, or 0. */
    fun nextRing(alarms: List<WayneAlarm>, now: ZonedDateTime, dueAt: (Int) -> Long = { 0L }): NextRing? {
        val nowMs = now.toInstant().toEpochMilli()
        return alarms.filter { it.on }
            .map { NextRing(it, dueAt(it.slot).takeIf { d -> d > nowMs } ?: next(it, now).toInstant().toEpochMilli()) }
            .minByOrNull { it.at }
    }

    /**
     * The alarms the bar on home turns back on: the ones it turned off ([resume], their slots), or all of
     * them when they were turned off one by one.
     */
    fun toTurnOn(alarms: List<WayneAlarm>, resume: Set<Int>): List<WayneAlarm> =
        alarms.filter { it.slot in resume }.ifEmpty { alarms }

    /** The ring of [a] that went off or was due at [at], or that a snooze then came from: the last one by then. */
    private fun ringAt(a: WayneAlarm, at: ZonedDateTime): LocalDateTime {
        val local = at.toLocalDateTime()
        return (ringsOn(a, local.toLocalDate().minusDays(1)) + ringsOn(a, local.toLocalDate())).last { !it.isAfter(local) }
    }

    /** The day [a]'s ring belongs to, going by the moment it rang or was due: a snooze can run past midnight. */
    fun dayOf(a: WayneAlarm, at: ZonedDateTime): LocalDate = ringAt(a, at).toLocalDate()

    /** The time of that ring, "8 AM". */
    fun timeOf(a: WayneAlarm, at: ZonedDateTime): String = TimeText.time(ringAt(a, at).toLocalTime())

    /** A missed alarm as saved. It keeps its date, as it stays until Wayne taps OK. */
    fun missedLine(name: String, day: LocalDate, time: String): String = "$day|$time|$name"

    /** "Morning tablets, Fri 8 AM" for a [missedLine]. One from an older version ("Morning tablets, 8 AM") shows as it is. */
    fun missedText(line: String, today: LocalDate): String {
        val p = line.split("|", limit = 3)
        val day = runCatching { LocalDate.parse(p[0]) }.getOrNull()
        return if (day == null || p.size < 3) line else "${p[2]}, ${TimeText.missed(day, p[1], today)}"
    }

    /** The missed ones the Clock page lists at once, newest first: up to three, or two and a line saying how many more. */
    fun missedShown(lines: List<String>): List<String> = lines.reversed().let { if (it.size > 3) it.take(2) else it }

    /** The first slot not in use, or null when all are. */
    fun freeSlot(alarms: List<WayneAlarm>): Int? = (0 until MAX).firstOrNull { s -> alarms.none { it.slot == s } }

    /** One line each. A repeating one adds its hours and rings to the days ("EVERY_DAY+4x4"), so older lines load as they were. */
    fun encode(alarms: List<WayneAlarm>): String = alarms.joinToString("\n") {
        val days = it.days.name + if (it.repeats) "+${it.every}x${it.rings}" else ""
        "${it.slot}|${it.hour}|${it.minute}|$days|${if (it.on) 1 else 0}|${it.name}"
    }

    fun decode(s: String?): List<WayneAlarm> = s.orEmpty().lines().mapNotNull { line ->
        runCatching {
            val p = line.split("|", limit = 6)
            val once = WayneAlarm(p[0].toInt(), p[1].toInt().coerceIn(0, 23), p[2].toInt().coerceIn(0, 59), p[5], AlarmDays.valueOf(p[3].substringBefore('+')), p[4] == "1")
            val repeat = p[3].substringAfter('+', "")
            if (repeat.isEmpty()) once else {
                val every = repeat.substringBefore('x').toInt().coerceIn(1, EVERY_MAX)
                once.copy(every = every, rings = repeat.substringAfter('x').toInt().coerceIn(2, maxRings(every)))
            }
        }.getOrNull()
    }.filter { it.slot in 0 until MAX }.distinctBy { it.slot }.sortedBy { it.slot }
}

/** Saved in device-protected storage, so alarms can ring after a restart before the phone is unlocked. */
object AlarmStore {
    private fun p(c: Context) = c.createDeviceProtectedStorageContext().getSharedPreferences("alarms", Context.MODE_PRIVATE)

    private val _changes = MutableStateFlow(0)
    /** Bumped on every change, so open screens re-read. */
    val changes: StateFlow<Int> = _changes

    private fun changed(c: Context) {
        _changes.value++
        AlarmScheduler.scheduleAll(c)
    }

    fun alarms(c: Context): List<WayneAlarm> = AlarmMath.decode(p(c).getString("list", null))

    fun save(c: Context, a: WayneAlarm) {
        val list = alarms(c).filter { it.slot != a.slot } + a
        p(c).edit().putString("list", AlarmMath.encode(list.sortedBy { it.slot }))
            .forget(a.slot).commit()
        changed(c)
    }

    fun delete(c: Context, slot: Int) {
        p(c).edit().putString("list", AlarmMath.encode(alarms(c).filter { it.slot != slot }))
            .putResume(resume(c) - slot).forget(slot).commit()
        changed(c)
    }

    /** The slots [allOff] turned off, for [allOn]. */
    private fun resume(c: Context): Set<Int> =
        p(c).getString("resume", null).orEmpty().split(",").mapNotNull { it.toIntOrNull() }.toSet()
    private fun android.content.SharedPreferences.Editor.putResume(slots: Set<Int>) = putString("resume", slots.joinToString(","))

    /** Turns every alarm off (snoozed ones too), and remembers which were on. One that's ringing rings until Stop. */
    fun allOff(c: Context) {
        val all = alarms(c)
        val on = all.filter { it.on }
        if (on.isEmpty()) return
        ActivityLog.add(c, "alarm") { "all alarms turned off from home" }
        val e = p(c).edit().putString("list", AlarmMath.encode(all.map { it.copy(on = false) })).putResume(on.map { it.slot }.toSet())
        all.filter { ringStart(c, it.slot) == 0L }.forEach { e.forget(it.slot) }
        e.commit()
        changed(c)
    }

    /** What [allOn] turns on. */
    fun toTurnOn(c: Context): List<WayneAlarm> = AlarmMath.toTurnOn(alarms(c), resume(c))

    fun allOn(c: Context) {
        val slots = toTurnOn(c).map { it.slot }.toSet()
        ActivityLog.add(c, "alarm") { "alarms turned on from home" }
        p(c).edit().putString("list", AlarmMath.encode(alarms(c).map { if (it.slot in slots) it.copy(on = true) else it }))
            .remove("resume").commit()
        changed(c)
    }

    /** For loading a saved setup: these alarms instead of the ones here. */
    fun replaceAll(c: Context, alarms: List<WayneAlarm>) {
        val e = p(c).edit().putString("list", AlarmMath.encode(alarms)).remove("resume")
        (0 until AlarmMath.MAX).forEach { e.forget(it) }
        e.commit()
        changed(c)
    }

    private fun android.content.SharedPreferences.Editor.forget(slot: Int) =
        remove("snooze$slot").remove("round$slot").remove("next$slot").remove("ring$slot").remove("rang$slot")

    /** When this alarm's next regular ring was set for, or 0. In the past means it never rang (phone off). */
    fun nextDue(c: Context, slot: Int): Long = p(c).getLong("next$slot", 0L)
    fun setNextDue(c: Context, slot: Int, at: Long, zone: ZoneId) {
        p(c).edit().putLong("next$slot", at).putString("zone$slot", zone.id).commit()
    }

    /** The time zone [nextDue] was worked out in, or null. */
    fun nextZone(c: Context, slot: Int): ZoneId? = zone(c, "zone$slot")
    private fun zone(c: Context, key: String): ZoneId? = runCatching { ZoneId.of(p(c).getString(key, null)) }.getOrNull()

    /** The regular ring (not a snooze) that last went off, and the time zone it was set in; 0 if none. */
    fun rangAt(c: Context, slot: Int): Long = p(c).getLong("rang$slot", 0L)
    fun rangZone(c: Context, slot: Int): ZoneId? = zone(c, "rangZone$slot")

    /** When [slot] started ringing, if it hasn't been stopped, snoozed or rung out since; else 0. */
    fun ringStart(c: Context, slot: Int): Long = p(c).getLong("ring$slot", 0L)

    /** Everything still waiting for Stop, oldest first. On disk, so a crash or restart can't lose one. */
    fun ringingSlots(c: Context): List<Int> =
        ((0 until AlarmMath.MAX) + AlarmScheduler.TIMER).filter { ringStart(c, it) != 0L }.sortedBy { ringStart(c, it) }

    /** [slot] is ringing now. Also puts the next day's ring with Android. */
    fun began(c: Context, slot: Int) {
        val e = p(c).edit().remove("next$slot").remove("snooze$slot")
        val due = nextDue(c, slot)
        if (due != 0L && due <= System.currentTimeMillis()) {
            e.putLong("rang$slot", due).putString("rangZone$slot", nextZone(c, slot)?.id)
            // A repeating alarm's next ring gets all its tries, even if the last one was still being tried.
            e.remove("round$slot")
        }
        if (slot == AlarmScheduler.TIMER) e.putLong("timerEnd", 0L).putLong("timerPaused", 0L)
        if (ringStart(c, slot) == 0L) e.putLong("ring$slot", System.currentTimeMillis())
        e.commit()
        changed(c)
    }

    /** [slot] was stopped, or rests until [ringAgain]. */
    fun ended(c: Context, slot: Int, ringAgain: Long = 0L) {
        p(c).edit().remove("ring$slot").remove("next$slot").putLong("snooze$slot", ringAgain).commit()
        changed(c)
    }

    /** A snoozed (or unanswered, ringing again) alarm's next ring, or 0. */
    fun snoozeUntil(c: Context, slot: Int): Long = p(c).getLong("snooze$slot", 0L)
    fun setSnooze(c: Context, slot: Int, at: Long) {
        p(c).edit().putLong("snooze$slot", at).commit()
        changed(c)
    }

    /** The next time [slot] goes off, snoozed or regular, or 0 if neither is still to come. */
    fun nextOff(c: Context, slot: Int): Long {
        val now = System.currentTimeMillis()
        return listOf(snoozeUntil(c, slot), nextDue(c, slot)).filter { it > now }.minOrNull() ?: 0L
    }

    /** How many times in a row this alarm has rung out without Stop or Snooze. */
    fun round(c: Context, slot: Int): Int = p(c).getInt("round$slot", 0)
    fun setRound(c: Context, slot: Int, n: Int) {
        p(c).edit().putInt("round$slot", n).commit()
    }

    /** When the running timer goes off (ms), or 0. */
    fun timerEnd(c: Context): Long = p(c).getLong("timerEnd", 0L)
    /** Time left on a paused timer (ms), or 0. */
    fun timerPaused(c: Context): Long = p(c).getLong("timerPaused", 0L)
    fun setTimer(c: Context, end: Long, paused: Long = 0L) {
        p(c).edit().putLong("timerEnd", end).putLong("timerPaused", paused).commit()
        changed(c)
    }

    internal fun clearTimer(c: Context) {
        p(c).edit().putLong("timerEnd", 0L).forget(AlarmScheduler.TIMER).commit()
    }

    internal fun clearRing(c: Context, slot: Int) {
        p(c).edit().forget(slot).commit()
    }

    /** Alarms that rang out three times without an answer, or came due with the phone off, oldest first ([AlarmMath.missedText] to show). */
    fun missed(c: Context): List<String> = p(c).getString("missed", null)?.lines()?.filter { it.isNotBlank() }.orEmpty()
    private const val MISSED_KEPT = 2 * AlarmMath.MAX
    fun addMissed(c: Context, name: String, day: LocalDate, time: String) {
        p(c).edit().putString("missed", (missed(c) + AlarmMath.missedLine(name, day, time)).takeLast(MISSED_KEPT).joinToString("\n")).commit()
        _changes.value++
    }
    /** Wayne tapped OK on [seen]; any others stay. */
    fun clearMissed(c: Context, seen: List<String>) {
        p(c).edit().putString("missed", (missed(c) - seen.toSet()).joinToString("\n")).commit()
        _changes.value++
    }
}

object AlarmScheduler {
    const val ACTION_RING = "app.waynephone.action.RING"
    const val EXTRA_SLOT = "slot"
    /** The timer's slot, next to the alarms' 0 until [AlarmMath.MAX]. */
    const val TIMER = 9

    /** Puts every alarm, snooze and the timer with Android. Safe to call any time. */
    fun scheduleAll(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val nowMs = System.currentTimeMillis()
        val now = ZonedDateTime.now()
        val alarms = AlarmStore.alarms(c)
        for (slot in 0 until AlarmMath.MAX) {
            val a = alarms.firstOrNull { it.slot == slot }
            if (a == null) {
                set(c, am, slot, null)
                ActivityLog.alarmSet(c, slot, null)
                continue
            }
            if (stillRinging(c, am, slot, nowMs)) continue
            val waiting = listOf(AlarmStore.snoozeUntil(c, slot), if (a.on) AlarmStore.nextDue(c, slot) else 0L, AlarmStore.ringStart(c, slot))
                .filter { it != 0L }.minOrNull()
            when (waiting?.let { AlarmMath.due(it, nowMs) }) {
                // Should have rung already: the phone was off, or the ring is on its way right now.
                AlarmMath.Due.RING_NOW -> {
                    set(c, am, slot, waiting)
                    continue
                }
                AlarmMath.Due.MISSED -> {
                    AlarmStore.clearRing(c, slot)
                    // In the zone it was set in: the phone may have been off on a flight.
                    ActivityLog.alarm(c, slot) { "MISSED: was due ${LogText.moment(waiting ?: nowMs)}, and more than an hour late when WayneUI could next look" }
                    val due = Instant.ofEpochMilli(waiting ?: nowMs).atZone(AlarmStore.nextZone(c, slot) ?: now.zone)
                    AlarmStore.addMissed(c, a.name, AlarmMath.dayOf(a, due), AlarmMath.timeOf(a, due))
                    // Rings since then that never happened either; one from the past hour still rings.
                    val (gone, late) = (if (a.on) AlarmMath.passed(a, due, now) else emptyList())
                        .partition { AlarmMath.due(it.toInstant().toEpochMilli(), nowMs) == AlarmMath.Due.MISSED }
                    gone.takeLast(AlarmMath.MAX).forEach { AlarmStore.addMissed(c, a.name, it.toLocalDate(), TimeText.time(it.toLocalTime())) }
                    late.lastOrNull()?.toInstant()?.toEpochMilli()?.let { at ->
                        AlarmStore.setNextDue(c, slot, at, now.zone)
                        set(c, am, slot, at)
                    }
                    if (late.isNotEmpty()) continue
                }
                else -> Unit
            }
            val was = AlarmStore.nextDue(c, slot)
            val zone = AlarmStore.nextZone(c, slot)
            val next = when {
                !a.on -> null
                // Flew east past today's time: ring when it was going to, a day after the last one, not skip it.
                zone != null && AlarmMath.jumpedOver(was, zone, now) -> was
                else -> AlarmMath.nextOnce(a, now, AlarmStore.rangAt(c, slot), AlarmStore.rangZone(c, slot)).toInstant().toEpochMilli().also { AlarmStore.setNextDue(c, slot, it, now.zone) }
            }
            if (next == null) AlarmStore.setNextDue(c, slot, 0L, now.zone)
            val at = listOfNotNull(AlarmStore.snoozeUntil(c, slot).takeIf { it > nowMs }, next).minOrNull()
            set(c, am, slot, at)
            ActivityLog.alarmSet(c, slot, at)
        }
        if (!stillRinging(c, am, TIMER, nowMs)) {
            val end = AlarmStore.timerEnd(c)
            val waiting = listOf(end, AlarmStore.ringStart(c, TIMER)).filter { it != 0L }.minOrNull()
            val missed = waiting != null && AlarmMath.due(waiting, nowMs) == AlarmMath.Due.MISSED
            if (missed) {
                AlarmStore.clearTimer(c)
                val due = waiting ?: nowMs
                ActivityLog.alarm(c, TIMER) { "MISSED: was due ${LogText.moment(due)}" }
                AlarmStore.addMissed(c, "Timer", Instant.ofEpochMilli(due).atZone(now.zone).toLocalDate(), TimeText.time(due, now.zone))
            }
            set(c, am, TIMER, waiting.takeUnless { missed })
            ActivityLog.alarmSet(c, TIMER, waiting.takeUnless { missed })
        }
        TimerNotice.update(c)
    }

    /**
     * While [slot] waits for Stop, Android holds a check-up ring a minute ahead (renewed each minute by
     * [RingService]), so if the app is killed or the phone restarts mid-ring, it rings again.
     */
    private fun stillRinging(c: Context, am: AlarmManager, slot: Int, now: Long): Boolean {
        val start = AlarmStore.ringStart(c, slot)
        if (start == 0L) return false
        val live = RingService.ringing.value != null
        if (!live && AlarmMath.due(start, now) == AlarmMath.Due.MISSED) return false
        set(c, am, slot, now + if (live) 60_000L else 3_000L)
        return true
    }

    private fun set(c: Context, am: AlarmManager, slot: Int, at: Long?) {
        val ring = PendingIntent.getBroadcast(
            c, slot, Intent(c, AlarmReceiver::class.java).setAction(ACTION_RING).putExtra(EXTRA_SLOT, slot),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) {
            am.cancel(ring)
            return
        }
        // Tapping the alarm icon in the status bar opens WayneUI.
        val show = PendingIntent.getActivity(c, 100, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), ring)
        } catch (_: SecurityException) {
            // Exact alarms not allowed: the closest Android allows, and home shows a warning.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
        }
    }

    fun canExact(c: Context): Boolean =
        c.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: false
}

/** Something that could stop an alarm ringing, with where to fix it. */
enum class AlarmProblem(val text: String) {
    NOTIFICATIONS("Alarm alerts are turned off"),
    FULL_SCREEN("Full-screen alerts are off"),
    EXACT("Alarms can't ring on the minute"),
    DND("Do Not Disturb is blocking alarms"),
    BATTERY("Battery saving may delay alarms"),
}

object AlarmHealth {
    const val CHANNEL = "alarms"
    /** The ringing service's own notification: never a banner over the Stop button. */
    const val QUIET_CHANNEL = "alarms-quiet"

    fun ensureChannel(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(QUIET_CHANNEL) == null) nm.createNotificationChannel(
            NotificationChannel(QUIET_CHANNEL, "Alarm ringing", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Keeps a ringing alarm going, without a banner over the Stop page"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Alarms and timer", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Shows the Stop screen when an alarm or the timer goes off"
                // WayneUI plays the sound and buzz itself, on the alarm volume.
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            },
        )
    }

    /** Most serious first. Empty when no alarm is on. */
    fun problems(c: Context): List<AlarmProblem> {
        if (AlarmStore.alarms(c).none { it.on }) return emptyList()
        val nm = c.getSystemService(NotificationManager::class.java)
        return buildList {
            val channelOff = nm?.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
            if (nm == null || !nm.areNotificationsEnabled() || channelOff) add(AlarmProblem.NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 34 && nm?.canUseFullScreenIntent() == false) add(AlarmProblem.FULL_SCREEN)
            if (!AlarmScheduler.canExact(c)) add(AlarmProblem.EXACT)
            if (nm != null && dndBlocksAlarms(nm)) add(AlarmProblem.DND)
            val pm = c.getSystemService(PowerManager::class.java)
            if (pm?.isIgnoringBatteryOptimizations(c.packageName) == false) add(AlarmProblem.BATTERY)
        }
    }

    private fun dndBlocksAlarms(nm: NotificationManager): Boolean = runCatching {
        when (nm.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_NONE -> true
            NotificationManager.INTERRUPTION_FILTER_PRIORITY ->
                nm.notificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS == 0
            else -> false
        }
    }.getOrDefault(false)

    fun needsNotificationPermission(c: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** The settings page that fixes [p]. */
    fun fix(c: Context, p: AlarmProblem): Intent {
        val pkg = Uri.parse("package:${c.packageName}")
        return when (p) {
            AlarmProblem.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
            AlarmProblem.FULL_SCREEN ->
                if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
                else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
            AlarmProblem.EXACT -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
            AlarmProblem.DND -> Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
            AlarmProblem.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
        }
    }
}

/** An alarm, snooze or the timer is due: start ringing. Only our own PendingIntents reach it. */
class AlarmReceiver : BroadcastReceiver() {
    private companion object {
        /** Kept here because Android drops a wake lock that nothing holds on to. */
        var awake: PowerManager.WakeLock? = null
    }

    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action == AlarmScheduler.ACTION_RING) {
            // Android lets the phone sleep again once this returns: stay awake until RingService has its own lock.
            runCatching {
                awake = c.getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WayneUI:ring-start").apply { acquire(30_000L) }
            }
            ActivityLog.alarm(c, intent.getIntExtra(AlarmScheduler.EXTRA_SLOT, -1)) { "Android says it's time" }
            RingService.start(c, intent.getIntExtra(AlarmScheduler.EXTRA_SLOT, -1))
        }
    }
}

/** Android forgets alarms on a restart; a clock or time zone change or an update can move them. */
class AlarmRestore : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        // Android resets each app's time zone on its own schedule, which can be after this arrives:
        // read the new one now, or the alarms would be worked out in the old zone.
        if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) java.util.TimeZone.setDefault(null)
        ActivityLog.system(c, intent.action)
        AlarmScheduler.scheduleAll(c)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) Updater.backHome(c)
    }
}
