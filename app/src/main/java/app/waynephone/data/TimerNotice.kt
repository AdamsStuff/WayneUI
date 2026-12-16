package app.waynephone.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.waynephone.MainActivity

/**
 * While the timer runs (or is paused), an ongoing notification like Samsung Clock's: a live
 * countdown, Stop and +1 min (Resume when paused), on the lock screen too.
 */
object TimerNotice {
    private const val CHANNEL = "timer"
    /** Not 7 or 8: those are [RingService]'s, which would take this one away. */
    private const val ID = 9
    const val ACTION_STOP = "app.waynephone.action.TIMER_STOP"
    const val ACTION_ADD = "app.waynephone.action.TIMER_ADD"
    const val ACTION_RESUME = "app.waynephone.action.TIMER_RESUME"

    /** Shows, updates or removes the notification to match the saved timer. */
    fun update(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        val end = AlarmStore.timerEnd(c).takeIf { it > System.currentTimeMillis() }
        val paused = AlarmStore.timerPaused(c).takeIf { it > 0 }
        if (end == null && paused == null) {
            nm.cancel(ID)
            return
        }
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Timer running", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "The countdown while a timer runs"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
        }
        fun action(a: String, code: Int) = PendingIntent.getBroadcast(
            c, code, Intent(c, TimerActions::class.java).setAction(a), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = PendingIntent.getActivity(c, 101, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
        if (end != null) {
            b.setContentTitle("Timer").setContentText("Goes off at ${app.waynephone.TimeText.time(end, java.time.ZoneId.systemDefault())}")
                .setWhen(end).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .addAction(Notification.Action.Builder(null, "Stop", action(ACTION_STOP, 11)).build())
                .addAction(Notification.Action.Builder(null, "+1 min", action(ACTION_ADD, 12)).build())
        } else {
            val secs = (paused!! + 999) / 1000
            b.setContentTitle("Timer paused").setContentText("%d:%02d left".format(secs / 60, secs % 60)).setShowWhen(false)
                .addAction(Notification.Action.Builder(null, "Stop", action(ACTION_STOP, 11)).build())
                .addAction(Notification.Action.Builder(null, "Resume", action(ACTION_RESUME, 13)).build())
        }
        runCatching { nm.notify(ID, b.build()) }
    }
}

/** The notification's buttons. */
class TimerActions : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val now = System.currentTimeMillis()
        val end = AlarmStore.timerEnd(c)
        val paused = AlarmStore.timerPaused(c)
        when (intent.action) {
            TimerNotice.ACTION_STOP -> AlarmStore.setTimer(c, 0L)
            TimerNotice.ACTION_ADD -> when {
                end > now -> AlarmStore.setTimer(c, end + 60_000L)
                paused > 0 -> AlarmStore.setTimer(c, 0L, paused = paused + 60_000L)
            }
            TimerNotice.ACTION_RESUME -> if (paused > 0) AlarmStore.setTimer(c, now + paused)
        }
    }
}
