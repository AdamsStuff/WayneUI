package app.waynephone.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import app.waynephone.BuildConfig
import app.waynephone.MainActivity
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.concurrent.thread

/*
 * Lets family send Wayne a fix without him doing anything. About once an hour WayneUI looks at the
 * "wayne" release in the private WayneUI-releases repo, which only changes when family sends a build there (README, "Sending an
 * update"), and installs it over itself while the phone lies unused.
 *
 * Android allows that without asking when an app updates itself, once "Install unknown apps" is
 * allowed for WayneUI. That permission is the on switch: without it nothing is looked up. Android
 * also refuses an APK signed with any other key.
 *
 * That repo is private, so the app carries a GitHub token (UPDATE_KEY) that can only read that repo. When it
 * expires, updates stop until a build with a new one is installed.
 */

/** The build waiting on GitHub: its version code, and the APK's SHA-256. */
data class Offer(val version: Int, val sha256: String)

object UpdateRules {
    /** An update restarts WayneUI, so none this close to an alarm or the timer. */
    const val CLEAR_MS = 15 * 60_000L

    /** After this many failed tries at one version, wait for the next version (or a tap on Check now). */
    const val TRIES = 5

    /** version.txt: "154 <sha256>". Null when it's anything else. */
    fun parse(text: String): Offer? {
        val m = Regex("""(\d{1,9}) ([0-9a-f]{64})""").matchEntire(text.trim()) ?: return null
        return Offer(m.groupValues[1].toInt(), m.groupValues[2])
    }

    /** The address to download [name] from, out of GitHub's description of the release. */
    fun asset(release: String, name: String): String? = runCatching {
        val all = JSONObject(release).getJSONArray("assets")
        (0 until all.length()).map { all.getJSONObject(it) }.firstOrNull { it.getString("name") == name }?.getString("url")
    }.getOrNull()

    /**
     * Whether nobody would notice WayneUI restarting now. A call can have the screen off (held to the ear),
     * so [audioMode] counts too. [nextAlarm] is the phone's next alarm-clock alarm: WayneUI's alarms, snoozes
     * and timer are all set as those, and while one rings another is always set a minute ahead.
     */
    fun quiet(screenOn: Boolean, audioMode: Int, nextAlarm: Long?, now: Long): Boolean =
        !screenOn && audioMode == AudioManager.MODE_NORMAL && (nextAlarm == null || nextAlarm - now > CLEAR_MS)
}

object Updater {
    const val JOB = 41
    const val ACTION_RESULT = "app.waynephone.action.UPDATE_RESULT"
    const val EXTRA_VERSION = "version"
    /** Family tapped Check now, so Android may ask them something. */
    const val EXTRA_BY_HAND = "byHand"
    private const val HOUR = 60 * 60_000L
    /** Asks GitHub for a file itself, not its description. */
    private const val FILE = "application/octet-stream"

    enum class Outcome { OFF, OFFLINE, KEY_EXPIRED, NOTHING_SENT, UP_TO_DATE, NOT_NOW, GAVE_UP, FAILED, INSTALLING }

    fun allowed(c: Context): Boolean = c.packageManager.canRequestPackageInstalls()

    fun allowSettings(c: Context) = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", c.packageName, null))

    /** Keeps the hourly check with Android, across restarts too. Safe to call any time. */
    fun schedule(c: Context) {
        val js = c.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB) != null) return
        js.schedule(
            JobInfo.Builder(JOB, ComponentName(c, UpdateJob::class.java))
                .setPeriodic(HOUR)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(10 * 60_000L, JobInfo.BACKOFF_POLICY_LINEAR)
                .setPersisted(true)
                .build(),
        )
    }

    fun quietNow(c: Context): Boolean = UpdateRules.quiet(
        screenOn = c.getSystemService(PowerManager::class.java).isInteractive,
        audioMode = c.getSystemService(AudioManager::class.java).mode,
        nextAlarm = c.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime,
        now = System.currentTimeMillis(),
    )

    /** Looks for a sent build and installs it. Off the main thread. */
    fun run(c: Context, byHand: Boolean): Outcome {
        if (!allowed(c)) return Outcome.OFF
        val release: String
        val offer: Offer
        try {
            val (code, json) = text(BuildConfig.UPDATE_URL, "application/vnd.github+json")
            release = when (code) {
                200 -> json
                401 -> return Outcome.KEY_EXPIRED
                404 -> return Outcome.NOTHING_SENT
                else -> return Outcome.OFFLINE
            }
            // Missing for a moment while a build is being sent.
            val (fileCode, version) = text(UpdateRules.asset(release, "version.txt") ?: return Outcome.NOTHING_SENT, FILE)
            if (fileCode != 200) return Outcome.OFFLINE
            offer = UpdateRules.parse(version) ?: return Outcome.FAILED
        } catch (_: java.io.IOException) {
            return Outcome.OFFLINE
        }
        val apk = File(c.cacheDir, if (byHand) "update-now.apk" else "update.apk")
        if (offer.version <= BuildConfig.VERSION_CODE) {
            apk.delete()
            return Outcome.UP_TO_DATE
        }
        if (!byHand && failures(c, offer.version) >= UpdateRules.TRIES) return Outcome.GAVE_UP
        // Downloaded ahead, and kept, so the install itself takes only a moment once the phone is unused.
        if (!apk.exists() || sha256(apk) != offer.sha256) {
            try {
                val conn = open(UpdateRules.asset(release, "WayneUI.apk") ?: return Outcome.OFFLINE, FILE)
                try {
                    if (conn.responseCode != 200) return Outcome.OFFLINE
                    conn.inputStream.use { i -> apk.outputStream().use { i.copyTo(it) } }
                } finally {
                    conn.disconnect()
                }
            } catch (_: java.io.IOException) {
                return Outcome.OFFLINE
            }
            // Cut short, or caught halfway through being replaced on GitHub: try again later.
            if (sha256(apk) != offer.sha256) return Outcome.OFFLINE
        }
        if (!byHand && !quietNow(c)) return Outcome.NOT_NOW
        return try {
            install(c, apk, offer.version, byHand)
            Outcome.INSTALLING
        } catch (e: Exception) {
            failed(c, offer.version, e.message ?: e.javaClass.simpleName)
            Outcome.FAILED
        }
    }

    private fun install(c: Context, apk: File, version: Int, byHand: Boolean) {
        val installer = c.packageManager.packageInstaller
        // Leftovers from tries that were cut short.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(c.packageName)
            setSize(apk.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { s ->
                s.openWrite("WayneUI.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    s.fsync(out)
                }
                val result = Intent(c, UpdateResult::class.java).setAction(ACTION_RESULT)
                    .putExtra(EXTRA_VERSION, version).putExtra(EXTRA_BY_HAND, byHand)
                runCatching { installing(c).writeText(if (byHand) "hand" else "quiet") }
                ActivityLog.addNow(c, "update", "Installing version 0.1.$version (${if (byHand) "Check now" else "by itself"})")
                // Mutable: Android adds the outcome to it. It names our own receiver, so nobody else can get it.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                s.commit(PendingIntent.getBroadcast(c, id, result, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    /**
     * WayneUI has just been replaced. Android then shows whichever home screen ran last, which can be
     * Samsung's, so put WayneUI back. Only after our own install (not one from a computer), and not over
     * something Wayne has opened in the meantime. The Home app may open itself from the background.
     */
    fun backHome(c: Context) {
        val how = runCatching { installing(c).readText() }.getOrNull() ?: return
        installing(c).delete()
        if (c.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) != true) return
        if (how != "hand" && c.getSystemService(PowerManager::class.java).isInteractive) return
        runCatching {
            c.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setClass(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { android.util.Log.w("WayneUpdate", "Couldn't bring home back", it) }
    }

    /** There while an install of ours is under way. */
    private fun installing(c: Context) = File(c.filesDir, "update-installing.txt")

    // In a file, not Prefs: the hourly check has its own process, and those don't see each other's Prefs changes.
    private fun note(c: Context) = File(c.filesDir, "update-problem.txt")

    private fun failures(c: Context, version: Int): Int =
        lines(c)?.takeIf { it[0].toIntOrNull() == version }?.get(1)?.toIntOrNull() ?: 0

    private fun lines(c: Context): List<String>? =
        runCatching { note(c).readText().split("\n", limit = 3) }.getOrNull()?.takeIf { it.size == 3 }

    internal fun failed(c: Context, version: Int, why: String) {
        android.util.Log.w("WayneUpdate", "Version $version didn't install: $why")
        ActivityLog.add(c, "update") { "Version 0.1.$version didn't install: $why" }
        installing(c).delete()
        runCatching { note(c).writeText("$version\n${failures(c, version) + 1}\n$why") }
    }

    /** Why the last sent build didn't install, or null when there's no problem. */
    fun problem(c: Context): String? =
        lines(c)?.takeIf { (it[0].toIntOrNull() ?: 0) > BuildConfig.VERSION_CODE }?.let { "Version 0.1.${it[0]} didn't install: ${it[2]}" }

    /** The answer's code, and its text when that's 200. */
    private fun text(address: String, accept: String): Pair<Int, String> {
        val conn = open(address, accept)
        try {
            val code = conn.responseCode
            return code to if (code == 200) conn.inputStream.bufferedReader().use { it.readText() } else ""
        } finally {
            conn.disconnect()
        }
    }

    /** GitHub hands a private file over from another address, which must not get the key (and refuses it). */
    private fun open(address: String, accept: String): HttpURLConnection {
        val first = URL(address)
        var url = first
        repeat(4) {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                useCaches = false
                instanceFollowRedirects = false
                setRequestProperty("Accept", accept)
                if (url.authority == first.authority && BuildConfig.UPDATE_KEY.isNotEmpty()) {
                    setRequestProperty("Authorization", "Bearer ${BuildConfig.UPDATE_KEY}")
                }
            }
            if (conn.responseCode !in setOf(301, 302, 307, 308)) return conn
            val next = conn.getHeaderField("Location")
            conn.disconnect()
            url = URL(url, next ?: throw java.io.IOException("Redirect to nowhere"))
        }
        throw java.io.IOException("Too many redirects")
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

/** The hourly check. In its own process (see the manifest), so a home screen that keeps crashing can still be fixed from afar. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "update") {
            val outcome = runCatching { Updater.run(applicationContext, byHand = false) }.getOrDefault(Updater.Outcome.FAILED)
            android.util.Log.i("WayneUpdate", "Hourly check: $outcome")
            ActivityLog.updateCheck(applicationContext, outcome.name)
            // Phone in use or no answer: again in 10 minutes or so, not a whole hour.
            jobFinished(params, outcome == Updater.Outcome.NOT_NOW || outcome == Updater.Outcome.OFFLINE)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/** How an install went. After one that worked, the new version is already running. */
class UpdateResult : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (intent.action != Updater.ACTION_RESULT) return
        val version = intent.getIntExtra(Updater.EXTRA_VERSION, 0)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (intent.getBooleanExtra(Updater.EXTRA_BY_HAND, false) && ask != null) {
                    runCatching { c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                } else {
                    // Never put Android's install question in front of Wayne.
                    runCatching { c.packageManager.packageInstaller.abandonSession(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)) }
                    Updater.failed(c, version, "Android wants someone to confirm it. Tap Check now.")
                }
            }
            else -> Updater.failed(c, version, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "error $status")
        }
    }
}
