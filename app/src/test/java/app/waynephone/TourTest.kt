package app.waynephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TourTest {
    private val phone = Tile("phone", "Phone", TileKind.PHONE, listOf("dialer"), TileIcon.PHONE, TileColor.GREEN)
    private val messaging = Tile("m", "Messaging", TileKind.FOLDER, listOf("wa", "sms", "maps"), TileIcon.CHAT, TileColor.BLUE)

    private fun steps(tiles: List<Tile>, calendar: Boolean = true, alarms: Boolean = false) =
        Tour.steps(tiles, calendar, alarms, isMessages = { it == "wa" || it == "sms" }, label = { if (it == "wa") "WhatsApp" else "Text messages" })

    @Test fun namesHisOwnTilesAndMessageApps() {
        val s = steps(listOf(Defaults.quickSettingsTile(), phone, messaging))
        assertEquals("To write to someone, tap Messaging, then choose WhatsApp or Text messages.", s.first { it.spot == "tile-m" }.text)
        assertTrue(s.any { it.spot == "tile-phone" })
        assertTrue(s.last().text.contains("Take the tour"))
    }

    @Test fun leavesOutWhatThisPhoneDoesNotShow() {
        val s = steps(emptyList(), calendar = false)
        assertFalse(s.any { it.page == TourPage.PHONE || it.spot == "events" || it.spot.orEmpty().startsWith("tile-") })
    }

    @Test fun textsStayShort() {
        steps(listOf(Defaults.quickSettingsTile(), phone, messaging)).forEach { assertTrue(it.title, it.text.length <= 130) }
    }
}
