package app.waynephone

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class AppInfo(val pkg: String, val label: String)

/** Finds, names and opens apps. */
object AppLauncher {

    /** Not a real app: a folder or tile entry that opens WayneUI's list of every app. */
    const val ALL_APPS = "@all-apps"

    /** Not a real app: first in All Apps, and a folder or tile entry. A second way to WayneUI's alarms and timer besides tapping the time. */
    const val ALARMS = "@alarms"

    private fun la(c: Context) = c.getSystemService(LauncherApps::class.java)

    private fun activity(c: Context, pkg: String): LauncherActivityInfo? =
        runCatching { la(c).getActivityList(pkg, Process.myUserHandle()) }.getOrNull()?.firstOrNull()

    fun isInstalled(c: Context, pkg: String) = activity(c, pkg) != null

    /** Every app with a launcher icon, by name. */
    fun installedApps(c: Context): List<AppInfo> =
        runCatching { la(c).getActivityList(null, Process.myUserHandle()) }.getOrNull().orEmpty()
            .filter { it.componentName.packageName != c.packageName }
            .map { AppInfo(it.componentName.packageName, it.label.toString()) }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }

    /** The app's own name, with plain names for texts and calls. */
    fun label(c: Context, pkg: String): String = when {
        pkg == ALL_APPS -> "All Apps"
        pkg == ALARMS -> "Alarms"
        Defaults.isSms(c, pkg) -> "Text messages"
        Defaults.isDialer(c, pkg) -> "Phone"
        else -> activity(c, pkg)?.label?.toString() ?: when (pkg) {
            // Android can't name an app while it's being updated.
            Defaults.WHATSAPP -> "WhatsApp"
            Defaults.MESSENGER -> "Messenger"
            else -> pkg.substringAfterLast('.')
        }
    }

    private val icons = HashMap<String, ImageBitmap?>()

    fun icon(c: Context, pkg: String): ImageBitmap? = icons.getOrPut(pkg) {
        runCatching {
            val px = (64 * c.resources.displayMetrics.density).toInt()
            activity(c, pkg)?.getIcon(0)?.toBitmap(px, px)?.asImageBitmap()
        }.getOrNull()
    }

    /** Opens [pkg], or says it couldn't. [message]: for a new message or missed call, which then stays on home. */
    fun launch(c: Context, pkg: String, message: Boolean = false): Boolean {
        val info = activity(c, pkg)
        if (info != null) {
            runCatching { la(c).startMainActivity(info.componentName, info.user, null, null) }
                .onSuccess { return true }
        }
        val say = if (message) "${label(c, pkg)} can't open right now. Try again in a minute."
        else "Couldn't open that. Check the tile in Settings (hold the date for 5 seconds)."
        Toast.makeText(c, say, Toast.LENGTH_LONG).show()
        return false
    }

    fun start(c: Context, intent: Intent): Boolean = try {
        c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /** Opens a notification's own target (the chat, the call log). Home is in front, so it may start it. */
    fun send(pi: PendingIntent): Boolean = runCatching {
        val options = if (Build.VERSION.SDK_INT >= 34) {
            @Suppress("DEPRECATION")
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else null
        pi.send(null, 0, null, null, null, null, options)
    }.isSuccess
}
