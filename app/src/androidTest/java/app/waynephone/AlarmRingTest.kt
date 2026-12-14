package app.waynephone

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmHealth
import app.waynephone.data.AlarmMath
import app.waynephone.data.AlarmStore
import app.waynephone.data.RingService
import app.waynephone.data.WayneAlarm
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Wayne's alarms ring through Android's real alarm path, over a locked, dark screen. */
@RunWith(AndroidJUnit4::class)
class AlarmRingTest : WayneTest() {
    private val tablets = WayneAlarm(0, 8, 0, "Morning tablets", AlarmDays.EVERY_DAY, true)

    /** Saves [tablets] and has it ring a few seconds from now (as a snooze would). */
    private fun ringSoon() {
        // The Stop page comes through a full-screen notification.
        shell("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        AlarmStore.save(ctx, tablets)
        AlarmStore.setSnooze(ctx, 0, System.currentTimeMillis() + 4_000)
    }

    /** What was on screen and in the log, for a failure message. */
    private fun why(): String {
        val out = java.io.ByteArrayOutputStream()
        runCatching { device.dumpWindowHierarchy(out) }
        val texts = Regex("text=\"([^\"]+)\"").findAll(out.toString()).map { it.groupValues[1] }.toList()
        return "ringing=${RingService.ringing.value} screen=$texts log=${shell("logcat -d -t 60 -s WayneRing:I ActivityTaskManager:I ActivityManager:W")}"
    }

    @Test
    fun scheduledWithAndroid() {
        AlarmStore.save(ctx, tablets)
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        assertEquals(AlarmMath.next(tablets, ZonedDateTime.now()).toInstant().toEpochMilli(), am.nextAlarmClock?.triggerTime)
        AlarmStore.save(ctx, tablets.copy(on = false))
        assertNull(am.nextAlarmClock)
    }

    @Test
    fun ringsOverTheLockScreenAndStops() {
        shell("input keyevent KEYCODE_SLEEP")
        Thread.sleep(1_500)
        ringSoon()
        run { val ok = device.wait(Until.hasObject(By.text("Stop")), 20_000); assertTrue("Stop page: ${why()}", ok) }
        assertTrue(device.hasObject(By.text("Morning tablets")))
        assertTrue("screen on", device.isScreenOn)
        // No banner over the Stop page: the ringing notification is on the quiet channel.
        assertTrue("no banner while Stop page shows: ${why()}", waitForUrgent(false))
        device.findObject(By.text("Stop")).click()
        run { val ok = device.wait(Until.gone(By.text("Snooze 10 min")), 10_000); assertTrue("after Stop: ${why()}", ok) }
        assertNull(RingService.ringing.value)
        // Tomorrow's ring is back with Android.
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        assertEquals(AlarmMath.next(tablets, ZonedDateTime.now()).toInstant().toEpochMilli(), am.nextAlarmClock?.triggerTime)
    }

    /** Whether the urgent alert (the one with the banner) is up, once it is [up], within a few seconds. */
    private fun waitForUrgent(up: Boolean): Boolean {
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        repeat(20) {
            if (nm.activeNotifications.any { it.notification.channelId == AlarmHealth.CHANNEL } == up) return true
            Thread.sleep(250)
        }
        return false
    }

    @Test
    fun leavingTheStopPageBringsBackTheUrgentAlert() {
        ringSoon()
        run { val ok = device.wait(Until.hasObject(By.text("Stop")), 20_000); assertTrue("Stop page: ${why()}", ok) }
        assertTrue("no banner: ${why()}", waitForUrgent(false))
        device.pressHome()
        assertTrue("urgent again after leaving: ${why()}", waitForUrgent(true))
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync { RingService.stop(ctx) }
        assertNull(RingService.ringing.value)
    }

    @Test
    fun snoozeRingsAgainInTenMinutes() {
        ringSoon()
        run { val ok = device.wait(Until.hasObject(By.text("Snooze 10 min")), 20_000); assertTrue("Stop page: ${why()}", ok) }
        device.findObject(By.text("Snooze 10 min")).click()
        run { val ok = device.wait(Until.gone(By.text("Stop")), 10_000); assertTrue("after Snooze: ${why()}", ok) }
        val left = AlarmStore.snoozeUntil(ctx, 0) - System.currentTimeMillis()
        assertTrue("snoozed for ~10 min, was $left ms", left in 9 * 60_000L..10 * 60_000L)
    }
}
