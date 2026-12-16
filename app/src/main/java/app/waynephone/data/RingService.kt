package app.waynephone.data

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import app.waynephone.RingActivity
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What's ringing now, for the Stop screen. */
data class Ringing(val slot: Int, val title: String, val canSnooze: Boolean)

/**
 * Rings an alarm or the timer: the phone's default alarm sound (Samsung's on Wayne's phone) on the
 * alarm volume, which silent mode doesn't mute, plus a buzz, and the full-screen Stop page over the
 * lock screen. An alarm nobody answers rings for [RING_MS], rests [REST_MS], and tries again, up to
 * [ROUNDS] times; then home shows it as missed.
 */
class RingService : Service() {
    companion object {
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val ACTION_SNOOZE = "snooze"
        /** The service's own notification: always quiet, so it never drops a banner over the Stop page. */
        private const val NOTIFICATION = 7
        /** The urgent alert (full-screen Stop page, banner): only while the Stop page isn't on screen. */
        private const val ALERT = 8
        const val SNOOZE_MS = 10 * 60_000L
        private const val RING_MS = 10 * 60_000L
        private const val REST_MS = 5 * 60_000L
        private const val ROUNDS = 3

        private val _ringing = MutableStateFlow<Ringing?>(null)
        val ringing: StateFlow<Ringing?> = _ringing

        fun start(c: Context, slot: Int) {
            c.startForegroundService(Intent(c, RingService::class.java).setAction(ACTION_START).putExtra(AlarmScheduler.EXTRA_SLOT, slot))
        }

        /** The service while it runs, so the Stop page can stop it directly (on the main thread). */
        private var running: RingService? = null

        fun stop(c: Context) {
            running?.let { it.handle(ACTION_STOP); return }
            runCatching { c.startService(Intent(c, RingService::class.java).setAction(ACTION_STOP)) }
        }

        fun snooze(c: Context) {
            running?.let { it.handle(ACTION_SNOOZE); return }
            runCatching { c.startService(Intent(c, RingService::class.java).setAction(ACTION_SNOOZE)) }
        }

        /** Whether the Stop page is on screen; set by [RingActivity]. */
        private val screenUp get() = screens > 0
        /** Counted, as a closing page's "gone" can arrive after the next page's "up". */
        private var screens = 0

        /**
         * The Stop page came up or went away. While it's up the urgent alert is taken away, which also
         * takes its banner off the page (One UI keeps the banner when it's only made quiet); once it's
         * gone the urgent alert comes back, so an alarm left ringing can't be missed.
         */
        fun screenShown(shown: Boolean) {
            screens = (screens + if (shown) 1 else -1).coerceAtLeast(0)
            running?.alert()
        }

        private val timeFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
        private val hourFormat = DateTimeFormatter.ofPattern("h a", Locale.US)
        fun timeOf(a: WayneAlarm): String = LocalTime.of(a.hour, a.minute).let { if (a.minute == 0) hourFormat.format(it) else timeFormat.format(it) }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var restoreVolume = -1
    private val ringOut = Runnable { unanswered() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START) begin(intent.getIntExtra(AlarmScheduler.EXTRA_SLOT, -1))
        else handle(intent?.action)
        return START_NOT_STICKY
    }

    private fun handle(action: String?) {
        android.util.Log.i("WayneRing", "$action while ringing ${_ringing.value}")
        when (action) {
            ACTION_STOP -> {
                _ringing.value?.let {
                    AlarmStore.setRound(this, it.slot, 0)
                    AlarmStore.ended(this, it.slot)
                }
                nextOrFinish()
            }
            ACTION_SNOOZE -> {
                // The timer can't be snoozed: leave it ringing.
                if (_ringing.value?.canSnooze == false) return
                _ringing.value?.let {
                    AlarmStore.setRound(this, it.slot, 0)
                    AlarmStore.ended(this, it.slot, ringAgain = System.currentTimeMillis() + SNOOZE_MS)
                }
                nextOrFinish()
            }
            else -> if (_ringing.value == null) finish()
        }
    }

    private fun begin(slot: Int) {
        android.util.Log.i("WayneRing", "ring slot $slot")
        val current = _ringing.value
        // The check-up for something already ringing (or waiting behind it): only renew it.
        val checkUp = current != null && AlarmStore.ringStart(this, slot) != 0L
        val r = if (checkUp) null else ringingFor(slot)
        if (r == null) {
            // Or turned off / deleted since it was set: nothing to ring. startForegroundService
            // must still be answered with startForeground.
            AlarmHealth.ensureChannel(this)
            val n = current?.let { notification(it, urgent = false) }
                ?: Notification.Builder(this, AlarmHealth.CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).build()
            startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            if (checkUp) AlarmScheduler.scheduleAll(this) else if (current == null) finish()
            return
        }
        ring(r)
    }

    /** What to show for [slot], or null if that alarm was turned off or deleted. */
    private fun ringingFor(slot: Int): Ringing? {
        if (slot == AlarmScheduler.TIMER) return Ringing(slot, "Timer done", canSnooze = false)
        val a = AlarmStore.alarms(this).firstOrNull { it.slot == slot } ?: return null
        val waiting = AlarmStore.snoozeUntil(this, slot) != 0L || AlarmStore.ringStart(this, slot) != 0L
        return if (a.on || waiting) Ringing(slot, a.name, canSnooze = true) else null
    }

    /** The one on screen is dealt with: ring what it interrupted, if anything, else stop. */
    private fun nextOrFinish() {
        for (slot in AlarmStore.ringingSlots(this)) {
            ringingFor(slot)?.let { return ring(it) }
            AlarmStore.ended(this, slot)
        }
        finish()
    }

    private fun ring(r: Ringing) {
        // A second alarm while one rings takes over the same screen and sound; the first one
        // stays in AlarmStore.ringingSlots and comes back after Stop.
        quiet()
        // A double tap on Stop must not also stop the next alarm.
        app.waynephone.ui.TapGuard.hold()
        _ringing.value = r
        AlarmStore.began(this, r.slot)
        AlarmHealth.ensureChannel(this)
        startForeground(NOTIFICATION, notification(r, urgent = false), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        alert()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WayneUI:ring").apply { acquire(RING_MS + 60_000L) }
        sound()
        buzz()
        handler.postDelayed(ringOut, RING_MS)
        // Phone in use (full-screen alerts then only show a banner): open the Stop page anyway
        // when Android allows it, e.g. with WayneUI on screen.
        runCatching { startActivity(Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun unanswered() {
        val r = _ringing.value ?: return finish()
        var again = 0L
        if (r.slot != AlarmScheduler.TIMER) {
            val round = AlarmStore.round(this, r.slot) + 1
            val a = AlarmStore.alarms(this).firstOrNull { it.slot == r.slot }
            if (round >= ROUNDS || a == null) {
                AlarmStore.setRound(this, r.slot, 0)
                AlarmStore.addMissed(this, if (a != null) "${a.name}, ${timeOf(a)}" else r.title)
            } else {
                AlarmStore.setRound(this, r.slot, round)
                again = System.currentTimeMillis() + REST_MS
            }
        }
        AlarmStore.ended(this, r.slot, ringAgain = again)
        nextOrFinish()
    }

    /** Posts the urgent alert while something rings and the Stop page isn't showing; otherwise removes it. */
    private fun alert() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val r = _ringing.value
        handler.removeCallbacks(clearAlert)
        android.util.Log.i("WayneRing", "alert: ringing=${r != null} pages=$screens")
        if (r != null && !screenUp) {
            runCatching { nm.notify(ALERT, notification(r, urgent = true)) }
        } else {
            runCatching { nm.cancel(ALERT) }
            // Android drops a cancel that overtakes the alert it's still posting, which would leave
            // the banner over the Stop page: ask again.
            for (ms in longArrayOf(300, 1_000, 3_000)) handler.postDelayed(clearAlert, ms)
        }
    }

    private val clearAlert = Runnable {
        if (_ringing.value == null || screenUp) runCatching { getSystemService(NotificationManager::class.java).cancel(ALERT) }
    }

    private fun notification(r: Ringing, urgent: Boolean): Notification {
        val screen = PendingIntent.getActivity(
            this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(a: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, RingService::class.java).setAction(a), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, if (urgent) AlarmHealth.CHANNEL else AlarmHealth.QUIET_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(r.title)
            .setContentText("Tap to open the Stop button")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .apply { if (urgent) setFullScreenIntent(screen, true) }
            .setContentIntent(screen)
            .addAction(Notification.Action.Builder(null, "Stop", action(ACTION_STOP, 1)).build())
            .apply { if (r.canSnooze) addAction(Notification.Action.Builder(null, "Snooze 10 min", action(ACTION_SNOOZE, 2)).build()) }
            .build()
    }

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun sound() {
        val am = getSystemService(AudioManager::class.java)
        // Loud enough to hear from another room, whatever the alarm volume was left at.
        runCatching {
            val now = am.getStreamVolume(AudioManager.STREAM_ALARM)
            val want = (am.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 0.85f).roundToInt().coerceAtLeast(1)
            if (now < want) {
                am.setStreamVolume(AudioManager.STREAM_ALARM, want, 0)
                restoreVolume = now
            }
        }
        // The phone's default alarm sound, then fallbacks: a silent alarm is the one thing it can't be.
        val sounds = listOfNotNull(
            runCatching { RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM) }.getOrNull(),
            Settings.System.DEFAULT_ALARM_ALERT_URI,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
        )
        for (uri in sounds) {
            player = play(uri) ?: continue
            return
        }
        beep()
    }

    private fun play(uri: Uri): MediaPlayer? {
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(attrs)
            mp.setDataSource(this, uri)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            mp
        } catch (_: Exception) {
            mp.release()
            null
        }
    }

    private val beeper = object : Runnable {
        override fun run() {
            tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 800)
            handler.postDelayed(this, 1_200)
        }
    }

    private fun beep() {
        tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull()
        handler.post(beeper)
    }

    private fun buzz() = runCatching {
        @Suppress("DEPRECATION")
        getSystemService(VibratorManager::class.java).defaultVibrator
            .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0), attrs)
    }

    private fun quiet() {
        handler.removeCallbacks(ringOut)
        handler.removeCallbacks(beeper)
        player?.runCatching { stop(); release() }
        player = null
        tone?.release()
        tone = null
        runCatching { getSystemService(VibratorManager::class.java).defaultVibrator.cancel() }
        if (restoreVolume >= 0) {
            runCatching { getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, restoreVolume, 0) }
            restoreVolume = -1
        }
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun finish() {
        quiet()
        _ringing.value = null
        alert()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running === this) running = null
        quiet()
        _ringing.value = null
        runCatching { getSystemService(NotificationManager::class.java).cancel(ALERT) }
        super.onDestroy()
    }
}
