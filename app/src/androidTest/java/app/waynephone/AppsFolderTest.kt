package app.waynephone

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** A new phone's own tiles, and the Apps folder's Edit button: add, move and remove apps. */
class AppsFolderTest : WayneTest() {
    override fun configure(c: Context) = Prefs.saveTiles(c, Defaults.tiles(c))

    @Test
    fun addAnAppToTheAppsFolder() {
        assertHome()
        tap("Messaging")
        see("Text messages")
        gone("Edit")
        pressBack()
        assertHome()

        tap("Apps")
        see("All Apps")
        // Back out of the list: still in the folder.
        tap("Edit")
        tap("Add apps")
        see("Choose apps")
        pressBack()
        see("Edit")

        tap("Edit")
        tap("Add apps")
        tap("Settings")
        tap("Done")
        see("Edit")
        see("Settings")
        assertEquals(
            listOf(AppLauncher.ALL_APPS, "com.android.settings"),
            Prefs.tiles(ctx).first { it.id == "apps" }.packages,
        )

        // Add apps only adds: tapping one that's already in the folder doesn't take it out.
        tap("Edit")
        tap("Add apps")
        tap("All Apps")
        tap("Settings")
        tap("Done")
        see("Edit")
        see("All Apps")
        assertEquals(
            listOf(AppLauncher.ALL_APPS, "com.android.settings"),
            Prefs.tiles(ctx).first { it.id == "apps" }.packages,
        )
        pressBack()
        assertHome()
    }

    @Test
    fun alarmsInTheAppsFolder() {
        tap("Apps")
        tap("Edit")
        tap("Add apps")
        tap("Alarms")
        tap("Done")
        see("Edit")
        assertEquals(
            listOf(AppLauncher.ALL_APPS, AppLauncher.ALARMS),
            Prefs.tiles(ctx).first { it.id == "apps" }.packages,
        )
        tap("Alarms")
        see("No alarms set")
        pressBack()
        assertHome()
    }

    @Test
    fun moveAndRemoveApps() {
        instrumentation.runOnMainSync {
            Prefs.saveTiles(ctx, Prefs.tiles(ctx).map { if (it.id == "apps") it.copy(packages = listOf(AppLauncher.ALL_APPS, AppLauncher.ALARMS, "com.android.settings")) else it })
        }
        compose.activityRule.scenario.recreate()
        fun apps() = Prefs.tiles(ctx).first { it.id == "apps" }.packages

        tap("Apps")
        tap("Edit")
        tap("Move apps")
        tap("Settings")
        see("Moving")
        savePicture("move-apps")
        tap("All Apps")
        gone("Moving")
        assertEquals(listOf("com.android.settings", AppLauncher.ALARMS, AppLauncher.ALL_APPS), apps())
        tap("Done")

        tap("Edit")
        tap("Remove apps")
        see("Always here")
        savePicture("remove-apps")
        tap("Settings")
        see("Remove Settings?")
        tap("Keep it")
        tap("Settings")
        tap("Remove")
        gone("Settings")
        assertEquals(listOf(AppLauncher.ALARMS, AppLauncher.ALL_APPS), apps())
        // Back steps out to the folder, then home.
        pressBack()
        see("Edit")
        pressBack()
        assertHome()
    }

    /** More apps than fit: tapped through a page at a time, and new messages on a later page still show. */
    @Test
    fun fullFolderHasPages() {
        val apps = AppLauncher.installedApps(ctx).map { it.pkg }.distinctBy { AppLauncher.label(ctx, it) }
        assumeTrue("Needs more apps than one page holds", apps.size > 10)
        val first = AppLauncher.label(ctx, apps.first())
        val last = AppLauncher.label(ctx, apps.last())
        instrumentation.runOnMainSync {
            Prefs.saveUnreadApps(ctx, Prefs.unreadApps(ctx) + apps.last())
            Prefs.saveTiles(ctx, Prefs.tiles(ctx).map { if (it.id == "apps") it.copy(packages = apps) else it })
        }
        compose.activityRule.scenario.recreate()
        arrive(message("Gail", "Hello", pkg = apps.last()))

        tap("Apps")
        see(first)
        gone(last)
        see("Edit")
        see("1 new") // on the More button
        savePicture("folder-page-1")
        while (!exists(last)) tap("More  ›")
        gone(first)
        see("1 new") // on the app itself
        see("Edit")
        savePicture("folder-last-page")
        while (!exists(first)) tap("‹  Back")
        pressBack()
        assertHome()
    }

    private fun savePicture(name: String) {
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        device.takeScreenshot(File(dir, "$name.png"))
    }
}
