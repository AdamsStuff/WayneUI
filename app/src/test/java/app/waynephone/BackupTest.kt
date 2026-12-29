package app.waynephone

import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmMath
import app.waynephone.data.WayneAlarm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {
    private val tiles = TileCodec.encode(listOf(Tile("a", "Camera", TileKind.APP, listOf("cam"), TileIcon.CAMERA, TileColor.TEAL)))
    private val settings = mapOf(
        "tiles" to tiles, "favorites" to "[]", "unreadApps" to setOf("a", "b"),
        "placeName" to "Town", "placeLat" to 39.25f, "weatherHere" to false, "appGrid" to "THREE_BY_FIVE",
    )
    private val alarms = AlarmMath.encode(listOf(WayneAlarm(0, 8, 5, "Morning tablets", AlarmDays.EVERY_DAY, true)))

    @Test fun everythingComesBack() {
        // Which calls were seen belongs to the old phone, so it isn't saved.
        assertEquals(settings to alarms, Backup.decode(Backup.encode(settings + ("missedSeen" to 5L), alarms)))
        assertEquals(settings to "", Backup.decode(Backup.encode(settings, "")))
    }

    @Test fun photoComesBack() {
        val photo = byteArrayOf(1, -1, 0, 127)
        val saved = Backup.encode(settings, alarms, photo)
        assertEquals(settings to alarms, Backup.decode(saved))
        assertEquals(photo.toList(), Backup.photoIn(saved)?.toList())
        // Files saved before there were photos, or without one.
        assertNull(Backup.photoIn(Backup.encode(settings, alarms)))
    }

    @Test fun oldFilesStillLoad() {
        // Files saved before the "Take them off home after" setting was removed.
        val old = Backup.encode(settings, alarms).replace("\"settings\": {", "\"settings\": {\"maxAgeHours\": 24,")
        assertEquals(settings to alarms, Backup.decode(old))
    }

    @Test fun damagedOrOtherFilesAreRefused() {
        val good = Backup.encode(settings, alarms)
        assertNull(Backup.decode(""))
        assertNull(Backup.decode("{}"))
        assertNull(Backup.decode(good.dropLast(20)))
        assertNull(Backup.decode(Backup.encode(settings + ("placeLat" to "lots"), alarms)))
        assertNull(Backup.decode(Backup.encode(settings + ("tiles" to "junk"), alarms)))
        assertNull(Backup.decode(Backup.encode(settings - "tiles", alarms)))
        assertNull(Backup.decode(Backup.encode(settings, "$alarms\njunk")))
    }
}
