package app.waynephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TileCodecTest {
    @Test fun swappingTwoApps() {
        assertEquals(listOf("c", "b", "a"), listOf("a", "b", "c").swapped("a", "c"))
        assertEquals(listOf("a", "b"), listOf("a", "b").swapped("a", "gone"))
    }

    private val tiles = listOf(
        Tile("phone", "Phone", TileKind.APP, listOf("com.samsung.android.dialer"), TileIcon.PHONE, TileColor.GREEN),
        Tile("m", "Messaging", TileKind.FOLDER, listOf("com.whatsapp", "com.samsung.android.messaging"), TileIcon.CHAT, TileColor.BLUE),
    )

    @Test fun roundTrips() {
        assertEquals(tiles, TileCodec.decode(TileCodec.encode(tiles)))
    }

    @Test fun nothingSavedMeansNull() {
        assertNull(TileCodec.decode(null))
        assertNull(TileCodec.decode(""))
        assertNull(TileCodec.decode("not json"))
    }

    @Test fun unknownIconOrColorFallsBack() {
        val json = """[{"id":"x","label":"X","kind":"APP","packages":["a.b"],"icon":"ROCKET","color":"MAUVE"}]"""
        val t = TileCodec.decode(json)!!.single()
        assertEquals(TileIcon.APPS, t.icon)
        assertEquals(TileColor.BLUE, t.color)
    }

    @Test fun damagedEntryIsSkipped() {
        val json = """[{"label":"no id"},{"id":"ok","label":"OK","kind":"FOLDER","packages":[],"icon":"STAR","color":"PINK"}]"""
        assertEquals(listOf("ok"), TileCodec.decode(json)!!.map { it.id })
    }
}
