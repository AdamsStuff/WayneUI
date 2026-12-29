package app.waynephone

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** A new phone's own tiles, and the Edit button in a folder: add, move and remove apps. */
class AppsFolderTest : WayneTest() {
    override fun configure(c: Context) = Prefs.saveTiles(c, Defaults.tiles(c))

    @Test
    fun addAnAppToTheAppsFolder() {
        assertHome()
        tap("Messaging")
        see("Text messages")
        pressBack()
        assertHome()

        tap("Apps")
        see("All Apps")
        // Back out of the list: still in the folder.
        tap(editButton)
        tap("Add apps")
        see("Choose apps")
        pressBack()
        see(editButton)

        tap(editButton)
        tap("Add apps")
        tap("Settings")
        tap("Done")
        see(editButton)
        see("Settings")
        assertEquals(
            listOf(AppLauncher.ALL_APPS, "com.android.settings"),
            Prefs.tiles(ctx).first { it.id == "apps" }.packages,
        )

        // Add apps only adds: tapping one that's already in the folder doesn't take it out.
        tap(editButton)
        tap("Add apps")
        tap("All Apps")
        tap("Settings")
        tap("Done")
        see(editButton)
        see("All Apps")
        assertEquals(
            listOf(AppLauncher.ALL_APPS, "com.android.settings"),
            Prefs.tiles(ctx).first { it.id == "apps" }.packages,
        )
        pressBack()
        assertHome()
    }

    /** App and folder names stay on one line, whole, on home, in a folder and in every All Apps size. */
    @Test
    fun namesStayOnOneLine() {
        assertHome()
        oneLine("Messaging")
        tap("Messaging")
        see(editButton)
        oneLine("Messaging")
        oneLine("Text messages")
        pressBack()
        for (grid in AppGrid.entries) {
            Prefs.setAppGrid(ctx, grid)
            tap("Apps")
            tap("All Apps")
            repeat(20) { if (!exists("Text messages")) tap("More  ›") }
            oneLine("Text messages")
            savePicture("names-${grid.label}")
            pressHome()
            assertHome()
        }
    }

    private fun oneLine(name: String) {
        see(name)
        compose.onAllNodes(hasText(name), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val found = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(found)
            val text = found.single()
            assertEquals("\"$name\" lines", 1, text.lineCount)
            assertFalse("\"$name\" is cut off", text.isLineEllipsized(0))
        }
    }

    /** Messaging has Edit too: any app can go in it, not only messaging ones. */
    @Test
    fun addAndRemoveInMessaging() {
        fun apps() = Prefs.tiles(ctx).first { it.id == "messaging" }.packages
        val before = apps()
        tap("Messaging")
        tap(editButton)
        tap("Add apps")
        tap("Settings")
        tap("Done")
        see("Settings")
        assertEquals(before + "com.android.settings", apps())
        savePicture("messaging-edited")

        tap(editButton)
        tap("Remove apps")
        tap("Settings")
        tap("Remove")
        gone("Settings")
        assertEquals(before, apps())
        pressBack()
        see(editButton)
        pressBack()
        assertHome()
    }

    @Test
    fun alarmsInTheAppsFolder() {
        tap("Apps")
        tap(editButton)
        tap("Add apps")
        tap("Alarms")
        tap("Done")
        see(editButton)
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
        val middle = middleOf("All Apps", "Settings")
        val page = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        assertTrue("Apps sit in the middle of the page: $middle of $page", middle / page in 0.45f..0.6f)
        savePicture("folder-3-apps")
        tap(editButton)
        tap("Move apps")
        tap("Settings")
        see("Moving")
        savePicture("move-apps")
        tap("All Apps")
        gone("Moving")
        assertEquals(listOf("com.android.settings", AppLauncher.ALARMS, AppLauncher.ALL_APPS), apps())
        tap("Done")

        tap(editButton)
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
        see(editButton)
        assertEquals("Fewer apps, same middle", middle, middleOf("Alarms", "All Apps"), 2f)
        savePicture("folder-2-apps")
        pressBack()
        assertHome()
    }

    /** Going back from a changed folder asks to save it; with nothing changed it doesn't. */
    @Test
    fun goingBackAsksToSave() {
        fun apps() = Prefs.tiles(ctx).first { it.id == "apps" }

        tap("Apps")
        tap(editButton)
        tap("Add apps")
        tap("Alarms")
        pressBack()
        see("Save your changes?")
        savePicture("ask-to-save")
        tap("Don't save")
        see(editButton)
        assertEquals(listOf(AppLauncher.ALL_APPS), apps().packages)

        tap(editButton)
        tap("Add a folder")
        pressBack()
        see(editButton) // nothing changed: straight back

        tap(editButton)
        tap("Add a folder")
        tap("Choose apps")
        tap("Alarms")
        pressBack() // the ticks are kept
        see("New folder")
        pressBack()
        see("Save your changes?")
        pressBack() // go on editing
        gone("Save your changes?")
        pressBack()
        tap("Save")
        see("All Apps")
        assertEquals(listOf(AppLauncher.ALARMS), apps().folders.single().packages)
    }

    /** A folder inside the Apps folder: made, opened, renamed and removed, with new messages in it showing outside. */
    @Test
    fun folderInsideTheAppsFolder() {
        val settings = "com.android.settings"
        instrumentation.runOnMainSync {
            Prefs.saveUnreadApps(ctx, Prefs.unreadApps(ctx) + settings)
            Prefs.saveTiles(ctx, Prefs.tiles(ctx).map { if (it.id == "apps") it.copy(packages = listOf(AppLauncher.ALL_APPS, settings)) else it })
        }
        compose.activityRule.scenario.recreate()
        fun apps() = Prefs.tiles(ctx).first { it.id == "apps" }

        tap("Apps")
        tap(editButton)
        savePicture("edit-folder")
        tap("Add a folder")
        compose.onNode(hasSetTextAction()).performTextReplacement("Extras")
        tap("Choose apps")
        tap("Alarms")
        tap("Settings")
        tap("Done")
        savePicture("new-inner-folder")
        tap("Save")
        see("Extras")
        gone("Settings") // it moved into the new folder
        assertEquals(listOf(AppLauncher.ALARMS, settings), apps().folders.single().packages)
        assertEquals(listOf(AppLauncher.ALL_APPS, apps().folders.single().entry), apps().packages)

        arrive(message("Gail", "Hello", pkg = settings))
        see("1 new from Gail") // on the inner folder
        savePicture("folder-with-inner-folder")
        tap("Extras")
        see("Alarms")
        see("1 new from Gail") // on the app
        savePicture("inner-folder")
        // Back steps out one folder at a time.
        pressBack()
        see("All Apps")
        see("Extras")
        pressBack()
        assertHome()

        tap("Apps")
        tap("Extras")
        tap(editButton)
        savePicture("edit-inner-folder")
        tap("Name and picture")
        compose.onNode(hasSetTextAction()).performTextReplacement("Other")
        tap("Save")
        see("Other")
        see("Alarms")
        pressHome()
        assertHome()

        tap("Apps")
        tap(editButton)
        tap("Remove apps")
        tap("Other")
        see("Remove Other?")
        savePicture("remove-inner-folder")
        tap("Remove")
        gone("Other")
        assertEquals(listOf(AppLauncher.ALL_APPS), apps().packages)
        assertEquals(emptyList<Tile>(), apps().folders)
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
        see(editButton)
        see("1 new") // on the More button
        savePicture("folder-page-1")
        while (!exists(last)) tap("More  ›")
        gone(first)
        see("1 new") // on the app itself
        see(editButton)
        savePicture("folder-last-page")
        while (!exists(first)) tap("‹  Back")
        pressBack()
        assertHome()
    }

    /** Halfway between the top of the [first] app's row and the bottom of the [last] one's, in pixels. */
    private fun middleOf(first: String, last: String): Float {
        fun row(name: String) = compose.onNode(hasText(name) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        see(first)
        see(last)
        return (row(first).top + row(last).bottom) / 2
    }

    private fun savePicture(name: String) {
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        device.takeScreenshot(File(dir, "$name.png"))
    }
}
