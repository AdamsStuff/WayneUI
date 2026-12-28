package app.waynephone

import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmHealth
import app.waynephone.data.AlarmMath
import app.waynephone.data.AlarmScheduler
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
        // A tap that lands while the page is still coming up doesn't stop the alarm.
        onMain { app.waynephone.ui.TapGuard.hold(3_000) }
        device.findObject(By.text("Stop")).click()
        Thread.sleep(500)
        assertEquals("still ringing: ${why()}", 0, RingService.ringing.value?.slot)
        waitOutStopGuard()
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
        android.util.Log.w("WayneRing", "urgent alert up=$up expected; Android has ${nm.activeNotifications.map { it.key + " on " + it.notification.channelId }}")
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
        waitOutStopGuard()
        device.findObject(By.text("Snooze 10 min")).click()
        run { val ok = device.wait(Until.gone(By.text("Stop")), 10_000); assertTrue("after Snooze: ${why()}", ok) }
        val left = AlarmStore.snoozeUntil(ctx, 0) - System.currentTimeMillis()
        assertTrue("snoozed for ~10 min, was $left ms", left in 9 * 60_000L..10 * 60_000L)
    }

    private fun onMain(f: () -> Unit) = instrumentation.runOnMainSync(f)
    private fun waitFor(what: String, ok: () -> Boolean) {
        repeat(80) { if (ok()) return; Thread.sleep(250) }
        throw AssertionError("$what: ${why()}")
    }

    @Test
    fun aTimerDuringAnAlarmDoesNotLoseTheAlarm() {
        ringSoon()
        waitFor("alarm rings") { RingService.ringing.value?.slot == 0 }
        AlarmStore.setTimer(ctx, System.currentTimeMillis() + 1_000)
        waitFor("timer rings") { RingService.ringing.value?.slot == AlarmScheduler.TIMER }
        onMain { RingService.stop(ctx) }
        waitFor("the alarm comes back") { RingService.ringing.value?.slot == 0 }
        onMain { RingService.stop(ctx) }
        waitFor("all stopped") { RingService.ringing.value == null }
        assertEquals(emptyList<Int>(), AlarmStore.ringingSlots(ctx))
    }

    @Test
    fun anAlarmCutOffMidRingRingsAgain() {
        AlarmStore.save(ctx, tablets)
        // As left on disk by a crash or restart while it rang.
        alarmPrefs().edit().putLong("ring0", System.currentTimeMillis() - 60_000).commit()
        AlarmScheduler.scheduleAll(ctx)
        waitFor("rings again") { RingService.ringing.value?.slot == 0 }
        onMain { RingService.stop(ctx) }
        waitFor("stopped") { RingService.ringing.value == null }
    }

    @Test
    fun phoneOffAtAlarmTime() {
        val due = ZonedDateTime.now().minusHours(3).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        val tablets = tablets.copy(hour = due.hour, minute = due.minute)
        AlarmStore.save(ctx, tablets)
        alarmPrefs().edit().putLong("next0", due.toInstant().toEpochMilli()).commit()
        AlarmScheduler.scheduleAll(ctx)
        assertEquals(listOf(AlarmMath.missedLine("Morning tablets", due.toLocalDate(), RingService.timeOf(tablets))), AlarmStore.missed(ctx))
        AlarmScheduler.scheduleAll(ctx)
        assertEquals("only said once", 1, AlarmStore.missed(ctx).size)
        // Off for a few minutes only: it rings late.
        alarmPrefs().edit().putLong("next0", System.currentTimeMillis() - 5 * 60_000L).commit()
        AlarmScheduler.scheduleAll(ctx)
        waitFor("rings late") { RingService.ringing.value?.slot == 0 }
        onMain { RingService.stop(ctx) }
        waitFor("stopped") { RingService.ringing.value == null }
    }

    /** Every 2 hours, and the phone was off for the last two rings and a bit: two missed, and the latest rings late. */
    @Test
    fun aRepeatingAlarmWithThePhoneOff() {
        val first = ZonedDateTime.now().minusHours(4).minusMinutes(5).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        AlarmStore.save(ctx, tablets.copy(hour = first.hour, minute = first.minute, every = 2, rings = 12))
        alarmPrefs().edit().putLong("next0", first.toInstant().toEpochMilli()).putString("zone0", first.zone.id).commit()
        AlarmScheduler.scheduleAll(ctx)
        assertEquals(
            listOf(first, first.plusHours(2)).map { AlarmMath.missedLine("Morning tablets", it.toLocalDate(), TimeText.time(it.toLocalTime())) },
            AlarmStore.missed(ctx),
        )
        waitFor("the latest rings late") { RingService.ringing.value?.slot == 0 }
        onMain { RingService.stop(ctx) }
        waitFor("stopped") { RingService.ringing.value == null }
        // Then the next one, in under 2 hours.
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        assertEquals(first.plusHours(6).toInstant().toEpochMilli(), am.nextAlarmClock?.triggerTime)
        assertEquals(2, AlarmStore.missed(ctx).size)
    }

    /** Off from home cancels a snooze too, but not an alarm that's ringing: that one waits for Stop. */
    @Test
    fun allOffFromHome() {
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        AlarmStore.save(ctx, tablets)
        AlarmStore.setSnooze(ctx, 0, System.currentTimeMillis() + 10 * 60_000L)
        onMain { AlarmStore.allOff(ctx) }
        assertNull(am.nextAlarmClock)
        assertEquals(0L, AlarmStore.snoozeUntil(ctx, 0))
        ringSoon()
        waitFor("rings") { RingService.ringing.value?.slot == 0 }
        onMain { AlarmStore.allOff(ctx) }
        assertEquals("still ringing", 0, RingService.ringing.value?.slot)
        onMain { RingService.stop(ctx) }
        waitFor("stopped") { RingService.ringing.value == null }
        assertNull(am.nextAlarmClock)
    }

    @Test
    fun homeLeadsBackToTheStopPage() {
        ringSoon()
        assertTrue("Stop page: ${why()}", device.wait(Until.hasObject(By.text("Stop")), 20_000))
        device.pressHome()
        val card = By.text("Ringing. Tap here to stop it")
        assertTrue("home shows it's ringing: ${why()}", device.wait(Until.hasObject(card), 10_000))
        // He swipes the banner away.
        assertTrue("banner up", waitForUrgent(true))
        ctx.getSystemService(android.app.NotificationManager::class.java).cancel(8)
        Thread.sleep(1_500)
        device.findObject(card).click()
        assertTrue("back on the Stop page: ${why()}", device.wait(Until.hasObject(By.text("Snooze 10 min")), 10_000))
        waitOutStopGuard()
        device.findObject(By.text("Stop")).click()
        waitFor("stopped") { RingService.ringing.value == null }
    }

    private fun alarmPrefs() = ctx.createDeviceProtectedStorageContext().getSharedPreferences("alarms", android.content.Context.MODE_PRIVATE)
}
