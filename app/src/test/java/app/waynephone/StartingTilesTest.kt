package app.waynephone

import org.junit.Assert.assertEquals
import org.junit.Test

class StartingTilesTest {
    private fun tile(id: String, pkgs: List<String>) = Tile(id, id, TileKind.APP, pkgs, TileIcon.STAR, TileColor.BLUE)

    @Test fun quickSettingsTakesUnusedSpot() {
        val out = Defaults.addQuickSettings(listOf(tile("a", emptyList()), tile("b", listOf("x"))))
        assertEquals(listOf("quick-settings", "b"), out.map { it.id })
    }

    @Test fun quickSettingsGoesFirstOtherwise() {
        val out = Defaults.addQuickSettings(listOf(tile("b", listOf("x"))))
        assertEquals(listOf("quick-settings", "b"), out.map { it.id })
        assertEquals(out, Defaults.addQuickSettings(out))
    }

    @Test fun newPhoneStartsWithAllFourTiles() {
        val out = Defaults.tiles("dialer", listOf("sms"))
        assertEquals(listOf("Settings", "Apps", "Phone", "Messaging"), out.map { it.label })
        // The one-time upgrades for older setups leave a new phone's tiles alone.
        assertEquals(out, Defaults.addQuickSettings(Defaults.usePhonePage(out) { it == "dialer" }))
    }
}
