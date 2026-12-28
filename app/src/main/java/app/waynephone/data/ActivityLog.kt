package app.waynephone.data

import android.Manifest
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.os.UserManager
import android.provider.Settings
import android.service.notification.NotificationListenerService as Listener
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import app.waynephone.AppLauncher
import app.waynephone.BuildConfig
import app.waynephone.Prefs
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/*
 * A diary of what WayneUI did, so family can find out afterwards why an alarm or a message was missed.
 * It stays on the phone, day by day, for two weeks, and only leaves when someone taps Share log in
 * Home Screen Configuration.
 *
 * Two rules:
 * - Never a name, a phone number, message text or an alarm's name. People are "person 2".
 * - Never in the way of an alarm or a message: everything is caught, and done on a thread of its own,
 *   which only reads WayneUI's settings (see [Prefs.peekUnreadApps]).
 */

/** The wording and the rules, apart from Android so they can be tested. */
object LogText {
    /** Days kept, today included. */
    const val DAYS = 14L

    /** "2026-12-28T08:00:03.120-05:00  alarm    Alarm 1 (8 AM): stopped". One line, whatever [text] holds. */
    fun line(at: ZonedDateTime, kind: String, text: String): String =
        "${TIME.format(at)}  ${kind.padEnd(8)} ${text.replace(Regex("\\s*[\\r\\n]+\\s*"), " ")}"

    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx", Locale.US)

    /** Whether the day file [name] ("2026-12-28.main.txt") is too old to keep. */
    fun expired(name: String, today: LocalDate): Boolean {
        val day = runCatching { LocalDate.parse(name.take(10)) }.getOrNull() ?: return false
        return day <= today.minusDays(DAYS)
    }

    /** Lines from several files, in the order they happened. */
    fun merge(lines: List<String>): List<String> =
        lines.filter { it.isNotBlank() }
            .map { l -> l to (runCatching { OffsetDateTime.parse(l.substringBefore(' ')).toInstant() }.getOrNull() ?: Instant.EPOCH) }
            .sortedBy { it.second }.map { it.first }

    /** What crashed and where. Never the exception's own message, which can quote a name or a number. */
    fun crash(t: Throwable): String = generateSequence(t) { it.cause }.take(5).joinToString(", caused by ") { e ->
        val frames = e.stackTrace.toList()
        val shown = frames.take(15) + frames.drop(15).filter { it.className.startsWith("app.waynephone") }.take(10)
        e.javaClass.name + " at " + shown.joinToString(" < ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
    }

    /**
     * What changed on home between two lists of waiting items. [why]: what Wayne just did, else
     * [reasons] has why Android took each notification away. [restored]: keys saved before a restart, back on home.
     */
    fun changes(before: List<Unread>, after: List<Unread>, why: String?, reasons: Map<String, String>, restored: Set<String> = emptySet()): List<Pair<Unread, String>> {
        val was = before.associateBy { it.key }
        val now = after.associateBy { it.key }
        return after.mapNotNull { u ->
            val old = was[u.key]
            when {
                old == null -> u to if (u.key in restored) "still waiting on home from before WayneUI started" else "came up on home"
                old.time != u.time || old.text != u.text -> u to "changed on home (another message, most likely)"
                else -> null
            }
        } + before.filter { it.key !in now }.map { it to "gone from home: ${why ?: reasons[it.key] ?: "its notification changed, or was gone when WayneUI looked"}" }
    }

    /** Why Android says a notification went away. */
    fun removal(reason: Int): String = when (reason) {
        Listener.REASON_CLICK -> "opened from the notification shade"
        Listener.REASON_CANCEL -> "swiped away in the notification shade"
        Listener.REASON_CANCEL_ALL -> "Clear all in the notification shade"
        Listener.REASON_APP_CANCEL, Listener.REASON_APP_CANCEL_ALL -> "its app cleared it (usually read there)"
        Listener.REASON_LISTENER_CANCEL, Listener.REASON_LISTENER_CANCEL_ALL, Listener.REASON_ASSISTANT_CANCEL -> "another app cleared it"
        Listener.REASON_PACKAGE_CHANGED -> "its app was updated or changed"
        Listener.REASON_USER_STOPPED -> "its app was stopped"
        Listener.REASON_PACKAGE_BANNED, Listener.REASON_CHANNEL_BANNED, Listener.REASON_CHANNEL_REMOVED -> "its app's notifications were turned off"
        Listener.REASON_GROUP_SUMMARY_CANCELED -> "its group was cleared"
        Listener.REASON_SNOOZED -> "snoozed"
        Listener.REASON_TIMEOUT -> "it timed out"
        else -> "Android's reason $reason"
    }

    /** Why Android says WayneUI stopped, from [ApplicationExitInfo]. */
    fun exit(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "closed itself"
        ApplicationExitInfo.REASON_SIGNALED -> "killed by the system"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "closed by Android: low memory"
        ApplicationExitInfo.REASON_CRASH -> "crashed"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed (in system code)"
        ApplicationExitInfo.REASON_ANR -> "froze"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "couldn't start"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "closed by Android: a permission changed"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "closed by Android: used too much battery or memory"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped from Android's settings, or updated"
        ApplicationExitInfo.REASON_USER_STOPPED -> "stopped with its user"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "closed by Android: something it used stopped"
        16 -> "closed for an update" // REASON_PACKAGE_UPDATED, Android 14+
        else -> "Android's reason $reason"
    }

    /** Ways to stop that are always a fault. */
    fun badExit(reason: Int) = reason in setOf(
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
        ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
    )

    private val WHEN = DateTimeFormatter.ofPattern("EEE MMM d, h:mm:ss a", Locale.US)
    fun moment(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String = WHEN.format(Instant.ofEpochMilli(ms).atZone(zone))
}

object ActivityLog {
    private const val OFF = "off"
    /** So a fault that repeats all day can't fill the phone. */
    private const val MAX_DAY = 400_000L
    private const val MAX_WAITING = 500
    private const val SHARED = "shared-log"

    private val worker = ScheduledThreadPoolExecutor(1) { r -> Thread(r, "activity-log").apply { isDaemon = true } }

    /** The hourly update check has its own process, so its own files. */
    private val process by lazy { if (Application.getProcessName().endsWith(":update")) "update" else "main" }

    // Device-protected, like the alarms: they can ring after a restart before the phone is unlocked.
    private fun dir(c: Context) = File(c.createDeviceProtectedStorageContext().filesDir, "log")
    /** What was last logged, to log only changes. Written with commit, on [worker]: apply can hold up the main thread. */
    private fun last(c: Context): SharedPreferences =
        c.createDeviceProtectedStorageContext().getSharedPreferences("activity_log_$process", Context.MODE_PRIVATE)

    // ---- Writing ----

    /** Notes [text] (null: nothing after all) with the time it is now. Returns at once and never throws; [text] runs on the log's own thread. */
    fun add(c: Context, kind: String, text: () -> String?) = later(c) { app, at -> text()?.let { write(app, at, kind, it) } }

    private fun later(c: Context, job: (Context, ZonedDateTime) -> Unit) {
        runCatching {
            val at = ZonedDateTime.now()
            val app = c.applicationContext ?: c
            if (worker.queue.size < MAX_WAITING) worker.execute { runCatching { job(app, at) } }
        }
    }

    /** [add], but written before this returns, for when WayneUI is about to close. Off the main thread. */
    fun addNow(c: Context, kind: String, text: String) {
        runCatching { write(c, ZonedDateTime.now(), kind, text) }
    }

    @Synchronized
    private fun write(c: Context, at: ZonedDateTime, kind: String, text: String) {
        val dir = dir(c)
        if (File(dir, OFF).exists()) return
        dir.mkdirs()
        val f = File(dir, "${at.toLocalDate()}.$process.txt")
        if (!f.exists()) prune(c, at.toLocalDate())
        if (f.length() > MAX_DAY) return
        f.appendText(LogText.line(at, kind, text) + "\n")
        if (f.length() > MAX_DAY) f.appendText(LogText.line(at, "log", "Full for today: nothing more until tomorrow") + "\n")
    }

    private fun prune(c: Context, today: LocalDate) {
        dir(c).listFiles()?.filter { LogText.expired(it.name, today) }?.forEach { it.delete() }
        // Copies made for sharing. (Out of reach before the first unlock.)
        runCatching { File(c.cacheDir, SHARED).listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 60 * 60_000L }?.forEach { it.delete() } }
    }

    // ---- WayneUI itself ----

    /** From [app.waynephone.WayneApp], as each of WayneUI's processes starts. */
    fun start(app: Application) {
        runCatching {
            val before = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { t, e ->
                try {
                    addNow(app, "app", "Crashed (version ${BuildConfig.VERSION_NAME}, $process): ${LogText.crash(e)}")
                } catch (_: Throwable) {
                } finally {
                    before?.uncaughtException(t, e)
                }
            }
            if (process != "main") return
            later(app) { c, at ->
                exits(c, at)
                write(c, at, "app", "WayneUI started, version ${BuildConfig.VERSION_NAME}")
            }
            watch(app)
            checkPhone(app)
        }
    }

    /** How WayneUI stopped before, as Android tells it. */
    private fun exits(c: Context, at: ZonedDateTime) {
        val since = last(c).getLong("exit", 0L)
        val new = c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 20)
            .filter { it.timestamp > since }.sortedBy { it.timestamp }
        if (new.isEmpty()) return
        new.filter { !it.processName.endsWith(":update") || LogText.badExit(it.reason) }.forEach {
            write(c, at, "app", "${if (it.processName.endsWith(":update")) "The update check" else "WayneUI"} ${LogText.exit(it.reason)}, at ${LogText.moment(it.timestamp)}")
        }
        last(c).edit().putLong("exit", new.last().timestamp).commit()
    }

    private fun watch(app: Application) {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SHUTDOWN) add(c, "phone") { "Phone turning off or restarting" } else checkPhone(c)
            }
        }
        val f = IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(Intent.ACTION_SHUTDOWN)
        }
        ContextCompat.registerReceiver(app, r, f, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** From [AlarmRestore]: a restart, an update, or the clock was changed. */
    fun system(c: Context, action: String?) = add(c, "phone") {
        when (action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED -> "Phone restarted, not unlocked yet"
            Intent.ACTION_BOOT_COMPLETED -> "Phone unlocked after a restart"
            Intent.ACTION_TIME_CHANGED -> "The phone's clock was set"
            Intent.ACTION_TIMEZONE_CHANGED -> "Time zone is now ${ZoneId.systemDefault()}"
            Intent.ACTION_MY_PACKAGE_REPLACED -> "WayneUI was updated to version ${BuildConfig.VERSION_NAME}"
            else -> null
        }
    }

    /** The hourly update check, when it goes differently from the last one. From its own background thread. */
    fun updateCheck(c: Context, outcome: String) {
        runCatching {
            if (last(c).getString("check", null) == outcome) return
            addNow(c, "update", "Update check: ${outcome.lowercase().replace('_', ' ')}")
            last(c).edit().putString("check", outcome).commit()
        }
    }

    // ---- The phone's settings ----

    private val checking = AtomicBoolean()
    @Volatile private var checkedAt = 0L

    /** Logs whatever changed in the settings that decide if Wayne hears his phone. Waits a moment, as they often change together. */
    fun checkPhone(c: Context) {
        runCatching {
            if (!checking.compareAndSet(false, true)) return
            checkedAt = SystemClock.elapsedRealtime()
            val app = c.applicationContext ?: c
            worker.schedule({
                checking.set(false)
                runCatching { phoneChanges(app) }
            }, 3, TimeUnit.SECONDS)
        }
    }

    /** [checkPhone] at most once a minute, for home's own checks. */
    fun checkPhoneSometimes(c: Context) {
        if (SystemClock.elapsedRealtime() - checkedAt > 60_000L) checkPhone(c)
    }

    private fun phoneChanges(c: Context) {
        val was = last(c)
        val e = was.edit()
        val at = ZonedDateTime.now()
        phone(c).forEach { (what, value) ->
            val old = was.getString("phone.$what", null)
            if (old == value) return@forEach
            write(c, at, "phone", if (old == null) "$what: $value" else "$what: $value (was $old)")
            e.putString("phone.$what", value)
        }
        e.commit()
    }

    private fun phone(c: Context): Map<String, String> = buildMap {
        fun check(what: String, read: () -> String?) { runCatching { read() }.getOrNull()?.let { put(what, it) } }
        fun onOff(on: Boolean) = if (on) "on" else "off"
        fun allowed(ok: Boolean) = if (ok) "allowed" else "NOT allowed"
        val audio = c.getSystemService(AudioManager::class.java)
        val nm = c.getSystemService(NotificationManager::class.java)
        check("Ringer") {
            when (audio.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "Silent"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                else -> "Ring"
            }
        }
        check("Ringer volume") { "${audio.getStreamVolume(AudioManager.STREAM_RING)} of ${audio.getStreamMaxVolume(AudioManager.STREAM_RING)}" }
        check("Message volume") { "${audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION)} of ${audio.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION)}" }
        check("Do Not Disturb") {
            when (nm.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_ALL -> "off"
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "on, some things allowed"
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> "on, alarms only"
                NotificationManager.INTERRUPTION_FILTER_NONE -> "on, total silence"
                else -> null
            }
        }
        check("Airplane mode") { onOff(Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1) }
        check("Wi-Fi") { onOff(c.getSystemService(WifiManager::class.java).isWifiEnabled) }
        check("Mobile data") { onOff(Settings.Global.getInt(c.contentResolver, "mobile_data", 1) == 1) }
        check("VPN") { onOff(Vpn.isOn(c)) }
        check("Notification access") { allowed(UnreadStore.hasAccess(c)) }
        check("Call log") { allowed(Needs.granted(c, Manifest.permission.READ_CALL_LOG)) }
        check("Calling") { allowed(Needs.granted(c, Manifest.permission.CALL_PHONE)) }
        check("Contacts") { allowed(Needs.granted(c, Manifest.permission.READ_CONTACTS)) }
        check("Calendar") { allowed(Needs.granted(c, Manifest.permission.READ_CALENDAR)) }
        check("Alarm problems") { AlarmHealth.problems(c).joinToString(", ") { it.text }.ifEmpty { "none" } }
        check("Home app") { if (c.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)) "WayneUI" else "NOT WayneUI" }
        check("Installing updates") { allowed(Updater.allowed(c)) }
        // Needs the family's settings, which can't be read before the first unlock.
        check("Message apps with notifications off") {
            if (c.getSystemService(UserManager::class.java).isUserUnlocked) Needs.silenced(c, Prefs.peekTiles(c), Prefs.peekUnreadApps(c))?.let { AppLauncher.label(c, it) } ?: "none" else null
        }
    }

    // ---- Alarms ----

    /** "Alarm 1 (8 AM)". Its name is left out: it can say what he takes. */
    private fun alarmName(c: Context, slot: Int): String =
        if (slot == AlarmScheduler.TIMER) "Timer"
        else "Alarm ${slot + 1}" + (AlarmStore.alarms(c).firstOrNull { it.slot == slot }?.let { " (${RingService.timeOf(it)})" } ?: "")

    fun alarm(c: Context, slot: Int, text: () -> String) = add(c, "alarm") { "${alarmName(c, slot)}: ${text()}" }

    /** When [slot] rings next, as given to Android (null: not at all). Logged when that changes. */
    fun alarmSet(c: Context, slot: Int, at: Long?) = later(c) { app, now ->
        val new = at ?: 0L
        if (last(app).getLong("set$slot", 0L) != new) {
            write(app, now, "alarm", "${alarmName(app, slot)}: " + if (at == null) "not set to ring" else "set to ring ${LogText.moment(at)}")
            last(app).edit().putLong("set$slot", new).commit()
        }
    }

    // ---- Messages and calls ----

    /** "WhatsApp, person 2" or "missed call, Phone, person 3". Only on [worker]. */
    private fun who(c: Context, u: Unread): String {
        val app = AppLauncher.label(c, u.pkg)
        return when {
            u.voicemail -> "voicemail, $app"
            u.missedCall -> "missed call, $app, ${person(c, u.from)}"
            u.from == app -> "$app, sender not shown"
            else -> "$app, ${person(c, u.from)}"
        }
    }

    /** The same number for the same name every time. Only a scrambled form of the name is kept, and that never leaves the phone. */
    private fun person(c: Context, name: String): String {
        val p = c.getSharedPreferences("activity_log_people", Context.MODE_PRIVATE)
        val salt = p.getString("salt", null) ?: UUID.randomUUID().toString().also { p.edit().putString("salt", it).commit() }
        val key = MessageDigest.getInstance("SHA-256").digest((salt + name.trim().lowercase()).toByteArray()).joinToString("") { "%02x".format(it) }
        val n = p.getInt(key, 0).takeIf { it > 0 }
            ?: (p.getInt("people", 0) + 1).also { p.edit().putInt(key, it).putInt("people", it).commit() }
        return "person $n"
    }

    /** [text] about one waiting item. */
    fun item(c: Context, u: Unread, text: String) = later(c) { app, at -> write(app, at, "message", "${who(app, u)}: $text") }

    /** Home's waiting items went from [before] to [after]; see [LogText.changes]. Only those [shown] picks (the apps family chose for home). */
    fun items(c: Context, before: List<Unread>, after: List<Unread>, why: String?, reasons: Map<String, String>, restored: Set<String>, shown: (Unread) -> Boolean) =
        later(c) { app, at ->
            LogText.changes(before, after, why, reasons, restored).filter { shown(it.first) }.forEach { (u, text) ->
                write(app, at, "message", "${who(app, u)}: $text${dated(u, text, at)}")
            }
        }

    /** When the message or call says it's from, if that's well before it came up: it reached the phone, or home, late. */
    private fun dated(u: Unread, text: String, at: ZonedDateTime): String =
        if (text.startsWith("gone") || at.toInstant().toEpochMilli() - u.time < 120_000L) "" else ", dated ${LogText.moment(u.time)}"

    /** Only touched on [worker]. */
    private var callLogRows = emptyList<Unread>()

    /** Missed calls home shows from the phone's call log, with no notification seen for them. */
    fun callLog(c: Context, rows: List<Unread>) = later(c) { app, at ->
        LogText.changes(callLogRows, rows, "seen or called back, or its notification turned up", emptyMap()).forEach { (u, text) ->
            write(app, at, "message", "${who(app, u)}, from the call log: $text${dated(u, text, at)}")
        }
        callLogRows = rows
    }

    // ---- Home Screen Configuration ----

    fun isOn(c: Context): Boolean = !File(dir(c), OFF).exists()

    /** Off also deletes everything logged so far. Not on the main thread. */
    @Synchronized
    fun setOn(c: Context, on: Boolean) {
        val dir = dir(c).apply { mkdirs() }
        if (on) File(dir, OFF).delete()
        else {
            File(dir, OFF).writeText("")
            dir.listFiles()?.filter { it.name != OFF }?.forEach { it.delete() }
            File(c.cacheDir, SHARED).deleteRecursively()
            c.getSharedPreferences("activity_log_people", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    /** Everything logged, as text, once all that's waiting is written. Not on the main thread. */
    fun text(c: Context): String {
        runCatching { worker.submit {}.get(10, TimeUnit.SECONDS) }
        val lines = dir(c).listFiles().orEmpty().filter { it.name.endsWith(".txt") }.sortedBy { it.name }.flatMap { it.readLines() }
        return buildString {
            appendLine("WayneUI log, made ${LogText.moment(System.currentTimeMillis())} (${ZoneId.systemDefault()})")
            appendLine("Version ${BuildConfig.VERSION_NAME}, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.DISPLAY})")
            appendLine("Names, phone numbers, message text and alarm names are left out. It only has what WayneUI saw.")
            appendLine()
            appendLine("The phone now:")
            phone(c).forEach { (what, value) -> appendLine("  $what: $value") }
            AlarmStore.alarms(c).forEach { appendLine("  Alarm ${it.slot + 1}: ${RingService.timeOf(it)}, ${it.days.label.lowercase()}, ${if (it.on) "on" else "off"}") }
            appendLine()
            LogText.merge(lines).forEach { appendLine(it) }
        }
    }

    /** Android's share page with the log as a file. Not on the main thread. */
    fun share(c: Context): Intent {
        val f = File(File(c.cacheDir, SHARED).apply { mkdirs() }, "WayneUI log ${LocalDate.now()}.txt")
        f.writeText(text(c))
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, uri)
        return Intent.createChooser(send, null)
    }
}
