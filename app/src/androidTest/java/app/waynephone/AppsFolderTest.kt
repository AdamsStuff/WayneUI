package app.waynephone

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
