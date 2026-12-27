package app.waynephone

import app.waynephone.data.ClockTimerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimerAndTilesTest {
    @Test fun remaining() {
        assertEquals(272_000L, ClockTimerStore.remainingMs("4:32"))
        assertEquals(3_872_000L, ClockTimerStore.remainingMs("1:04:32"))
        assertNull(ClockTimerStore.remainingMs("0:00"))
    }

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
