package app.waynephone

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Plain-English times: "5 min ago", "Today 2 PM", "Sunday". */
object TimeText {
    private val hour = DateTimeFormatter.ofPattern("h a", Locale.US)
    private val hourMin = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val weekday = DateTimeFormatter.ofPattern("EEEE", Locale.US)
    private val shortDay = DateTimeFormatter.ofPattern("EEE", Locale.US)
    private val monthDay = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    fun clock(t: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern("h:mm", Locale.US).format(Instant.ofEpochMilli(t).atZone(zone))

    fun amPm(t: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern("a", Locale.US).format(Instant.ofEpochMilli(t).atZone(zone))

    fun date(t: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US).format(Instant.ofEpochMilli(t).atZone(zone))

    fun time(t: Long, zone: ZoneId): String {
        val z = Instant.ofEpochMilli(t).atZone(zone)
        return (if (z.minute == 0) hour else hourMin).format(z)
    }

    /** "8 AM", "8:30 AM". */
    fun time(t: LocalTime): String = (if (t.minute == 0) hour else hourMin).format(t)

    /** When an alarm rings next: "8 PM" today, "tomorrow 8 AM", "Wednesday 8 AM". */
    fun ring(at: Long, now: Long, zone: ZoneId): String {
        val name = day(Instant.ofEpochMilli(at).atZone(zone).toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
        return when (name) {
            "Today" -> ""
            "Tomorrow" -> "tomorrow "
            else -> "$name "
        } + time(at, zone)
    }

    /** How long ago a message came in. */
    fun ago(now: Long, t: Long, zone: ZoneId): String {
        val mins = (now - t) / 60_000
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        return when {
            mins < 1 -> "just now"
            // No "ago": the shorter text leaves room for a caller's full phone number.
            mins < 60 -> "$mins min"
            day == today -> time(t, zone)
            day == today.minusDays(1) -> "yesterday " + time(t, zone)
            ChronoUnit.DAYS.between(day, today) < 7 -> shortDay.format(day) + " " + time(t, zone)
            else -> monthDay.format(day)
        }
    }

    /** [ago] cut down to fit beside a message: the time today, else just the day ("yesterday", "Tue"). */
    fun agoShort(now: Long, t: Long, zone: ZoneId): String {
        val full = ago(now, t, zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(day, today)
        return if (days in 1..6) full.substringBefore(' ') else full
    }

    /** When something was missed: "today 8 AM", "Fri 8 AM" in the past week, else "Dec 3 8 AM". */
    fun missed(day: LocalDate, time: String, today: LocalDate): String {
        val name = when (ChronoUnit.DAYS.between(day, today)) {
            0L -> "today"
            in 1L..6L -> shortDay.format(day)
            else -> monthDay.format(day)
        }
        return "$name $time".trim()
    }

    /** The day name for an event: Today, Tomorrow, a weekday this week, else "Dec 3". */
    fun day(d: LocalDate, today: LocalDate): String {
        val diff = ChronoUnit.DAYS.between(today, d)
        return when {
            diff <= 0L -> "Today"
            diff == 1L -> "Tomorrow"
            diff < 7 -> weekday.format(d)
            else -> monthDay.format(d)
        }
    }

    /** "Today 2 PM", "Tomorrow", "Sunday 10:30 AM". All-day events show just the day. */
    fun event(begin: Long, allDay: Boolean, now: Long, zone: ZoneId): String {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = Instant.ofEpochMilli(begin).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()
        val d = day(start, today)
        return if (allDay) d else "$d " + time(begin, zone)
    }
}
