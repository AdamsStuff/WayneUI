package app.waynephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Folders inside folders. */
class InnerFoldersTest {
    private fun folder(id: String, vararg apps: String) = Tile(id, id, TileKind.FOLDER, apps.toList(), TileIcon.FOLDER, TileColor.TEAL)

    private val deep = folder("deep", "chess")
    private val games = folder("games", "cards").withFolder(deep)
    private val tiles = listOf(folder("messaging", "sms"), folder("apps", AppLauncher.ALL_APPS, "camera").withFolder(games))

    @Test fun savedAndReadBack() = assertEquals(tiles, TileCodec.decode(TileCodec.encode(tiles)))

    @Test fun olderSetupsStillLoad() {
        val json = """[{"id":"apps","label":"Apps","kind":"FOLDER","packages":["camera"],"icon":"APPS","color":"PURPLE"}]"""
        assertEquals(Tile("apps", "Apps", TileKind.FOLDER, listOf("camera"), TileIcon.APPS, TileColor.PURPLE), TileCodec.decode(json)!!.single())
    }

    /** What home's count goes by. */
    @Test fun appsInInnerFoldersCount() = assertEquals(listOf(AppLauncher.ALL_APPS, "camera", "cards", "chess"), tiles[1].allPackages())

    @Test fun foundAndChangedAnyDepth() {
        assertEquals(deep, tiles.find("deep"))
        assertEquals("games", tiles.holderOf("deep")?.id)
        assertEquals("apps", tiles.holderOf("games")?.id)
        assertNull(tiles.holderOf("apps"))
        val changed = tiles.change("deep") { it.copy(packages = it.packages + "go") }
        assertEquals(listOf("chess", "go"), changed.find("deep")?.packages)
        assertEquals(tiles[0], changed[0])
        assertEquals(setOf(games.entry, deep.entry), tiles.innerFolders().keys)
    }

    @Test fun appsPickedForANewFolderMoveIntoIt() {
        val out = folder("apps", AppLauncher.ALL_APPS, "camera", "maps").withFolder(folder("trips", AppLauncher.ALL_APPS, "maps"))
        assertEquals(listOf(AppLauncher.ALL_APPS, "camera", "@folder:trips"), out.packages)
    }

    @Test fun savingAnInnerFolderAgainKeepsItsPlace() {
        val out = tiles[1].copy(packages = listOf(games.entry, "camera")).withFolder(games.copy(label = "Fun"))
        assertEquals(listOf(games.entry, "camera"), out.packages)
        assertEquals(listOf("Fun"), out.folders.map { it.label })
    }

    @Test fun removedFolderLeavesNothingBehind() {
        val out = tiles[1].without(games.entry)
        assertEquals(listOf(AppLauncher.ALL_APPS, "camera"), out.packages)
        assertEquals(emptyList<Tile>(), out.folders)
    }

    @Test fun damagedInnerFolderIsLeftOut() {
        val json = """[{"id":"apps","label":"Apps","kind":"FOLDER","packages":["camera","@folder:x"],"icon":"APPS","color":"PURPLE","folders":[{"label":"no id"}]}]"""
        assertEquals(listOf("camera"), TileCodec.decode(json)!!.single().packages)
    }
}
