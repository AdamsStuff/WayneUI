package app.waynephone

import android.media.AudioManager
import app.waynephone.data.AlertOpens
import app.waynephone.data.HomeAlert
import app.waynephone.data.Need
import app.waynephone.data.PhoneStatus
import app.waynephone.data.Switchable
import app.waynephone.data.Watch
import app.waynephone.data.alerts
import app.waynephone.data.helperMayFlip
import app.waynephone.data.homeAlerts
import app.waynephone.data.raisedVolume
import app.waynephone.data.settingsTag
import app.waynephone.data.tagWords
import app.waynephone.data.tooQuiet
import app.waynephone.data.volumeLow
import app.waynephone.data.volumeNeedsRaise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertsTest {
    private val fine = PhoneStatus(
        wifiOn = true, wifiConnected = true, internetVia = "Wi-Fi", ringerOn = true,
        ringerMode = AudioManager.RINGER_MODE_NORMAL, mobileDataOn = true, dndOn = false, airplaneOn = false,
    )
    private val all = Watch.entries.toSet()

    @Test fun nothingWhenAllAsExpected() = assertEquals(emptyList<String>(), fine.alerts(all))

    @Test fun ringerAndWifi() = assertEquals(
        listOf("Ringer is on vibrate", "Wi-Fi is off"),
        fine.copy(ringerOn = false, ringerMode = AudioManager.RINGER_MODE_VIBRATE, wifiOn = false).alerts(all),
    )

    @Test fun airplaneHidesWifiAndData() = assertEquals(
        listOf("Airplane mode is on"),
        fine.copy(airplaneOn = true, wifiOn = false, mobileDataOn = false).alerts(all),
    )

    @Test fun doNotDisturbEvenWithRingerOn() = assertEquals(
        listOf("Do Not Disturb is on"),
        fine.copy(dndOn = true).alerts(all),
    )

    @Test fun helperOnlyPutsDataAndAirplaneModeRight() {
        assertFalse(fine.helperMayFlip(Switchable.DATA))
        assertFalse(fine.helperMayFlip(Switchable.AIRPLANE))
        assertTrue(fine.copy(mobileDataOn = false).helperMayFlip(Switchable.DATA))
        assertTrue(fine.copy(airplaneOn = true).helperMayFlip(Switchable.AIRPLANE))
    }

    // Ring and message volume out of 7, as on the CI emulator (5 and 5 by default).
    private fun volumes(ring: Int, message: Int, max: Int = 7) =
        fine.copy(ringerOn = ring > 0, ringVolume = ring, ringMax = max, messageVolume = message, messageMax = max)

    @Test fun usualVolumesAreFine() {
        assertEquals(emptyList<String>(), volumes(5, 5).alerts(all))
        assertEquals(emptyList<String>(), volumes(3, 3).alerts(all))
        assertFalse(volumes(5, 5).tooQuiet)
    }

    @Test fun quietVolumesOneLineRingFirst() {
        assertEquals(listOf("Ringer volume is low"), volumes(2, 0).alerts(all))
        assertEquals(listOf("Ringer volume is all the way down"), volumes(0, 0).alerts(all))
        assertEquals(listOf("Message sound is off"), volumes(5, 0).alerts(all))
        assertEquals(listOf("Message sound is low"), volumes(5, 2).alerts(all))
        assertEquals(listOf("Message sound is low"), volumes(12, 4, max = 15).alerts(all))
        assertEquals(emptyList<String>(), volumes(5, 5, max = 15).alerts(all))
        assertEquals(emptyList<String>(), volumes(2, 0).alerts(all - Watch.RINGER))
        assertTrue(volumes(0, 5).tooQuiet)
        assertTrue(volumes(5, 0).tooQuiet)
    }

    @Test fun noVolumeLineOnVibrateOrDoNotDisturb() {
        val vibrate = volumes(0, 0).copy(ringerMode = AudioManager.RINGER_MODE_VIBRATE)
        assertEquals(listOf("Ringer is on vibrate"), vibrate.alerts(all))
        assertFalse(vibrate.tooQuiet)
        val dnd = volumes(5, 0).copy(dndOn = true)
        assertEquals(listOf("Do Not Disturb is on"), dnd.alerts(all))
        assertFalse(dnd.tooQuiet)
    }

    @Test fun turningUpClearsEveryLowVolumeAndNeverLowers() {
        for (max in 1..30) for (v in 0..max) {
            if (volumeLow(v, max)) assertTrue("$v of $max", volumeNeedsRaise(v, max))
            if (volumeNeedsRaise(v, max)) {
                assertTrue("$v of $max", raisedVolume(max) in v + 1..max)
                assertFalse("$v of $max", volumeLow(raisedVolume(max), max))
            }
        }
    }

    @Test fun unwatchedIsIgnored() = assertEquals(
        emptyList<String>(),
        fine.copy(wifiOn = false).alerts(all - Watch.WIFI),
    )

    @Test fun settingsTagNamesOneAndCountsMore() {
        fun tag(vararg phone: String) = settingsTag(homeAlerts(listOf("Morning tablets"), listOf(Need.CALLS), alarmsMayNotRing = true, phone = phone.toList()))
        assertEquals(null, tag())
        assertEquals("Ringer is off", tag("Ringer is off"))
        assertEquals("2 to check", tag("Do Not Disturb is on", "Wi-Fi is off"))
    }

    @Test fun everySettingsTagFitsTheTile() {
        val off = listOf(
            fine.copy(airplaneOn = true), fine.copy(dndOn = true), fine.copy(wifiOn = false), fine.copy(mobileDataOn = false),
            fine.copy(ringerOn = false, ringerMode = AudioManager.RINGER_MODE_VIBRATE),
            fine.copy(ringerOn = false, ringerMode = AudioManager.RINGER_MODE_SILENT),
            volumes(0, 0), volumes(2, 5), volumes(5, 0), volumes(5, 2),
        ).map { tagWords(it.alerts(all).single()) }
        assertEquals("a tag for each", off.size, off.distinct().size)
        off.forEach { assertTrue(it, it.length <= 15) }
    }

    @Test fun aMissedAlarmComesFirstOnHome() {
        val out = homeAlerts(listOf("Morning tablets, Fri 8 AM"), listOf(Need.CALLS), alarmsMayNotRing = true, phone = listOf("Wi-Fi is off"))
        assertEquals(
            listOf("Missed: Morning tablets, Fri 8 AM", "Calls need permission again", "Alarms may not ring", "Wi-Fi is off"),
            out.map { it.text },
        )
        assertEquals(listOf(AlertOpens.CLOCK, AlertOpens.NEED, AlertOpens.CLOCK, AlertOpens.SETTINGS), out.map { it.opens })
        assertEquals(emptyList<HomeAlert>(), homeAlerts(emptyList(), emptyList(), alarmsMayNotRing = false, phone = emptyList()))
    }
}
