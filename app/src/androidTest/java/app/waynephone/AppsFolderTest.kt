package app.waynephone

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** A new phone's own tiles, and the Apps folder's "Add apps" button. */
class AppsFolderTest : WayneTest() {
    override fun configure(c: Context) = Prefs.saveTiles(c, Defaults.tiles(c))

    @Test
    fun addAnAppToTheAppsFolder() {
        assertHome()
        tap("Messaging")
        see("Text messages")
        gone("+  Add apps")
        pressBack()
        assertHome()

        tap("Apps")
        see("All Apps")
        // Back out of the list: still in the folder.
        tap("+  Add apps")
        see("Choose apps")
        pressBack()
        see("+  Add apps")

        tap("+  Add apps")
        tap("Settings")
        tap("Done")
        see("+  Add apps")
        see("Settings")
        assertEquals(
            listOf(AppLauncher.ALL_APPS, "com.android.settings"),
            Prefs.tiles(ctx).first { it.id == "apps" }.packages,
        )

        // Unticking All Apps doesn't take it away: it holds every other app, and Alarms.
        tap("+  Add apps")
        tap("All Apps")
        tap("Done")
        see("+  Add apps")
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
        tap("+  Add apps")
        tap("Alarms")
        tap("Done")
        see("+  Add apps")
        assertEquals(
            listOf(AppLauncher.ALL_APPS, AppLauncher.ALARMS),
            Prefs.tiles(ctx).first { it.id == "apps" }.packages,
        )
        tap("Alarms")
        see("No alarms set")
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
        see("+  Add apps")
        see("1 new") // on the More button
        savePicture("folder-page-1")
        while (!exists(last)) tap("More  ›")
        gone(first)
        see("1 new") // on the app itself
        see("+  Add apps")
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
