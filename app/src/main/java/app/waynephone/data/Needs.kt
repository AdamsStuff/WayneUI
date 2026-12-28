package app.waynephone.data

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * Permissions WayneUI relies on that Android (or a tap in Settings) can take away later.
 * Each missing one shows as a home alert, right after a missed alarm, because without it the home screen
 * quietly shows less than it should. Alarm permissions are watched separately ([AlarmHealth]).
 */
enum class Need(val alert: String, val title: String) {
    MESSAGES("New messages aren't showing", "New messages"),
    /** Android's notifications are off for WhatsApp, texts or the like ([Needs.silenced]). */
    APP_NOTIFICATIONS("Message notifications are off", "Message notifications"),
    CALLS("Calls need permission again", "Calls"),
    CALENDAR("Calendar needs permission again", "Calendar"),
}

object Needs {
    /** Missing ones, most serious first. [calendarOn]: the calendar is turned on in Setup. */
    fun missing(c: Context, calendarOn: Boolean): List<Need> = buildList {
        if (UnreadStore.blind(c)) add(Need.MESSAGES)
        if (silenced(c) != null) add(Need.APP_NOTIFICATIONS)
        if (permissions(Need.CALLS).any { !granted(c, it) }) add(Need.CALLS)
        if (calendarOn && !granted(c, Manifest.permission.READ_CALENDAR)) add(Need.CALENDAR)
    }

    /** The runtime permissions a [Need] asks for again (none for notification access, a settings page). */
    fun permissions(n: Need): Array<String> = when (n) {
        Need.MESSAGES, Need.APP_NOTIFICATIONS -> emptyArray()
        Need.CALLS -> arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS)
        Need.CALENDAR -> arrayOf(Manifest.permission.READ_CALENDAR)
    }

    /**
     * The first app Wayne gets messages or calls in whose notifications are turned off in Android,
     * so nothing from it can reach home. Only apps on his tiles, or the phone's own for calls and
     * texts: one he never opens shouldn't warn. Android 13+ (before that, apps can't tell).
     */
    fun silenced(c: Context, tiles: List<app.waynephone.Tile> = app.waynephone.Prefs.tiles(c), new: Set<String> = app.waynephone.Prefs.unreadApps(c)): String? {
        if (android.os.Build.VERSION.SDK_INT < 33) return null
        val his = tiles.flatMap { it.allPackages() } + app.waynephone.Defaults.sms(c) + app.waynephone.Defaults.dialer(c)
        return his.distinct().filter { it in new }.firstOrNull { notificationsOff(c, it) }
    }

    private fun notificationsOff(c: Context, pkg: String): Boolean = runCatching {
        val pm = c.packageManager
        val asks = pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        Manifest.permission.POST_NOTIFICATIONS in asks &&
            pm.checkPermission(Manifest.permission.POST_NOTIFICATIONS, pkg) != android.content.pm.PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false) // not installed

    fun granted(c: Context, p: String) = c.checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** WayneUI's App info page, where a permission Android won't ask for again is turned back on. */
    fun appInfo(c: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
}
