package app.waynephone

import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.Settings
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Taps through every Wayne screen and checks each one opens, works, and leads back home. */
@RunWith(AndroidJUnit4::class)
class NavigationTest : WayneTest() {

    @Test
    fun homeShowsTheBasics() {
        assertHome()
        see("No alarms set")
        see(hasText("Phone") and hasClickAction(), what = "the Phone tile")
    }

    @Test
    fun backOnHomeStaysOnHome() {
        assertHome()
        repeat(5) { pressBack() }
        assertHome()
        assertTrue("WayneUI should still be in front", device.currentPackageName == ctx.packageName)
    }

    @Test
    fun fiveTapsOnTheDateOpenSetup() {
        assertHome()
        tapDate(4)
        assertHome()
        Thread.sleep(app.waynephone.ui.SETUP_TAPS_MS)
        tapDate()
        see("Done")
        // All the way down the page: Samsung's home screen can be brought back from here.
        tap("Open")
        intended(hasAction(Settings.ACTION_HOME_SETTINGS))
    }

    @Test
    fun quickSettingsEveryTile() {
        tap("Settings")
        see("Quick Settings")
        // Wi-Fi, data and airplane mode open Android's own switch (stubbed here); nothing should crash.
        tap("Wi-Fi")
        intended(hasAction(Settings.Panel.ACTION_WIFI))
        tap("Mobile data")
        intended(hasAction(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        tap("Airplane mode")
        intended(hasAction(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
        // Ringer without Do Not Disturb access: Ring -> Vibrate -> Ring.
        tap("Ringer")
        see("Vibrate")
        tap("Ringer")
        see("Ring")
        // With it: Ring -> Vibrate -> Silent -> Ring.
        val audio = ctx.getSystemService(android.media.AudioManager::class.java)
        shell("cmd notification allow_dnd ${ctx.packageName}")
        try {
            tap("Ringer")
            see("Vibrate")
            tap("Ringer")
            see("Silent")
            assertEquals(android.media.AudioManager.RINGER_MODE_SILENT, audio.ringerMode)
            tap("Ringer")
            see("Ring")
            assertEquals(android.media.AudioManager.RINGER_MODE_NORMAL, audio.ringerMode)
        } finally {
            normalRinger() // while it's still allowed to leave Silent
            shell("cmd notification disallow_dnd ${ctx.packageName}")
        }
        // Restart without the helper turned on: the side-button steps show.
        tap("Restart")
        see("To restart:")
        // Settings opens the phone's own Settings app.
        tap("All settings")
        intended(hasAction(Settings.ACTION_SETTINGS))
        see("Quick Settings")
        pressBack()
        assertHome()
    }

    /** No VPN app, no row; with one that WayneUI can't switch, a tap opens the app. */
    @Test
    fun vpnRow() {
        tap("Settings")
        see("Quick Settings")
        gone("VPN")
        pressBack()
        assertHome()
        val other = AppLauncher.installedApps(ctx).first().pkg
        Prefs.setVpnApp(ctx, other)
        try {
            tap("Settings")
            see("Off. Tap to open ${AppLauncher.label(ctx, other)}")
            see(hasText("VPN") and hasClickAction(), what = "the VPN row")
            pressBack()
            assertHome()
            // Family can take it off again.
            tapDate()
            tap("VPN")
            tap("Remove")
            see("No VPN row")
            assertEquals("", Prefs.vpnApp(ctx))
        } finally {
            Prefs.setVpnApp(ctx, null)
        }
    }

    /** Silent from the Ringer tile is one problem on home, and Ring clears it. */
    @Test
    fun silentShowsAsOneThing() {
        shell("cmd notification allow_dnd ${ctx.packageName}")
        try {
            Prefs.setWatch(ctx, setOf(app.waynephone.data.Watch.RINGER, app.waynephone.data.Watch.DND))
            compose.activityRule.scenario.recreate()
            assertHome()
            tap("Settings")
            tap("Ringer")
            see("Vibrate")
            tap("Ringer")
            see("Silent")
            // Android turns Do Not Disturb on with it: no second row or "2 to check".
            gone("Do Not Disturb")
            pressBack()
            see(hasText("Ringer is off") and hasClickAction(), what = "the tag on the Settings tile")
            tap("Ringer is off")
            tap("Ringer")
            see("Ring")
            pressBack()
            assertHome()
            gone("Ringer is off")
            gone("Do Not Disturb")
        } finally {
            normalRinger()
            shell("cmd notification disallow_dnd ${ctx.packageName}")
            Prefs.setWatch(ctx, emptySet())
        }
    }

    /** A setting that's off is named on the Settings tile, and the tag goes once it's fixed. */
    @Test
    fun settingsTileSaysWhatIsOff() {
        val audio = ctx.getSystemService(android.media.AudioManager::class.java)
        try {
            Prefs.setWatch(ctx, setOf(app.waynephone.data.Watch.RINGER))
            compose.activityRule.scenario.recreate()
            assertHome()
            audio.ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
            // Home looks again when it comes back.
            tap("Settings")
            see("Vibrate")
            pressBack()
            see(hasText("Vibrate only") and hasClickAction(), what = "the tag on the Settings tile")
            tap("Vibrate only")
            tap("Ringer")
            see("Ring")
            pressBack()
            assertHome()
            gone("Vibrate only")
        } finally {
            Prefs.setWatch(ctx, emptySet())
        }
    }

    @Test
    fun messagingFolder() {
        tap("Messaging")
        see("Text messages")
        see("Nothing new")
        // WhatsApp isn't installed on the test phone: tapping it must not crash or leave the folder.
        tap("WhatsApp")
        see("Text messages")
        pressBack()
        assertHome()
    }

    @Test
    fun allAppsFromTheFolder() {
        tap("Messaging")
        tap("All Apps")
        // The folder's "Nothing new" lines are gone: this is the All Apps page.
        gone("Nothing new")
        see("All Apps")
        pressBack()
        assertHome()
    }

    @Test
    fun allAppsSizeFromSetup() {
        val apps = 1 + AppLauncher.installedApps(ctx).size
        tapDate()
        see("Done")
        tap("All Apps size")
        for (g in AppGrid.entries) see("${g.label} (${g.perPage} apps)")
        tap("3x5 (15 apps)")
        assertEquals(AppGrid.THREE_BY_FIVE, Prefs.appGrid(ctx))
        pressHome()
        tap("Messaging")
        tap("All Apps")
        if (apps > 15) see("1 of ${(apps + 14) / 15}")
        tap("Alarms")
        see("No alarms set")
        pressBack()
        assertHome()
    }

    @Test
    fun alarmsFromAllApps() {
        tap("Messaging")
        tap("All Apps")
        tap("Alarms")
        see("No alarms set")
        pressBack()
        assertHome()
    }

    @Test
    fun searchAllApps() {
        tap("Messaging")
        tap("All Apps")
        tap("Search")
        see("Type the first few letters of the app's name.")
        compose.onNode(hasSetTextAction()).performTextInput("zzqq")
        see("No app has that name. Check the spelling, or try fewer letters.")
        compose.onNode(hasSetTextAction()).performTextReplacement("timer")
        tap("Alarms")
        see("No alarms set")
        pressBack()
        assertHome()
    }

    @Test
    fun backFromSearchGoesToAllApps() {
        tap("Messaging")
        tap("All Apps")
        tap("Search")
        see("Type the first few letters of the app's name.")
        // The first Back may only put the keyboard away.
        pressBack()
        Thread.sleep(500)
        if (!exists("All Apps")) pressBack()
        see("All Apps")
        pressBack()
        assertHome()
    }

    @Test
    fun clockPageTimer() {
        tapClock()
        see("No alarms set")
        tap("Timer")
        see("No timer running")
        see("10 min")
        tap("+")
        see("15 min")
        tap("−")
        tap("−")
        see("5 min")
        tap("Start 5 min timer")
        see("Timer started")
        // The confirmation goes back home by itself.
        assertHome(timeoutMs = 10_000)
        val end = app.waynephone.data.AlarmStore.timerEnd(ctx)
        assertTrue(end > System.currentTimeMillis())
        // A countdown notification while it runs; its +1 min and Stop buttons work.
        shell("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        app.waynephone.data.TimerNotice.update(ctx)
        device.openNotification()
        assertTrue("timer notification", device.wait(Until.hasObject(By.text("+1 min")), 10_000))
        device.findObject(By.text("+1 min")).click()
        val until = System.currentTimeMillis() + 5_000
        while (app.waynephone.data.AlarmStore.timerEnd(ctx) != end + 60_000L && System.currentTimeMillis() < until) Thread.sleep(200)
        assertTrue("+1 min added", app.waynephone.data.AlarmStore.timerEnd(ctx) == end + 60_000L)
        device.findObject(By.text("Stop")).click()
        assertTrue(device.wait(Until.gone(By.text("+1 min")), 5_000))
        assertTrue(app.waynephone.data.AlarmStore.timerEnd(ctx) == 0L)
        device.pressBack()
    }

    @Test
    fun timerStepsStopAtTheEnds() {
        tapClock()
        tap("Timer")
        repeat(20) { tap("−") }
        see("1 min")
        repeat(20) { tap("+") }
        see("2 hours")
        pressBack()
        assertHome()
    }

    /** Wayne can change alarms, but turning one off or deleting it always asks first. */
    @Test
    fun addTurnOffAndDeleteAnAlarm() {
        tapClock()
        tap("Add alarm")
        see("New alarm")
        tap("+") // hour: 8 → 9
        tap("Add a name")
        see("Alarm name")
        compose.onNode(hasSetTextAction()).performTextInput("Water the plants")
        tap("Done")
        see("New alarm")
        see("Water the plants")
        tap("Save alarm")
        see("Alarm saved")
        see("9:00", timeoutMs = 8_000)
        see("Water the plants")
        tap("On")
        see("Turn off Water the plants?")
        tap("Keep it on")
        see("On")
        tap("On")
        tap("Turn off")
        see("Off")
        see("All alarms are off")
        tap("Water the plants")
        see("Set alarm")
        // The old name is selected, so typing replaces it.
        tap("Water the plants")
        compose.onNode(hasSetTextAction()).performTextInput("Feed the cat")
        tap("Done")
        see("Feed the cat")
        gone("Water the plants")
        tap("Delete alarm")
        see("Delete Feed the cat?")
        tap("Delete")
        see("No alarms set")
    }

    /** One alarm every 4 hours, then all alarms off and on from the bar on home, which asks each time. */
    @Test
    fun repeatingAlarmAndTheBarOnHome() {
        allowAlarms()
        // No alarms yet: the bar leads to where one is added.
        tap("No alarms set")
        tap("Add alarm")
        tap("Once a day")
        see("How often")
        tap("Every few hours")
        see("Rings at 8 AM, 12 PM, 4 PM and 8 PM")
        tap("+") // 5 hours apart
        see("Rings at 8 AM, 1 PM and 6 PM")
        tap("−")
        see("Rings at 8 AM, 12 PM, 4 PM and 8 PM")
        tap("Done")
        see("Every 4 hours")
        compose.onNode(hasText("Delete alarm")).assertDoesNotExist()
        compose.onNode(hasText("Save alarm")).assertIsDisplayed()
        tap("Save alarm")
        see("Alarm saved")
        see("8 AM to 8 PM", timeoutMs = 8_000)
        val store = app.waynephone.data.AlarmStore
        assertTrue(store.alarms(ctx).single().let { it.every == 4 && it.rings == 4 && it.on })
        // One that was off already stays off when they come back on.
        instrumentation.runOnMainSync {
            store.save(ctx, app.waynephone.data.WayneAlarm(1, 7, 0, "Wake up", app.waynephone.data.AlarmDays.EVERY_DAY, false))
        }
        pressBack()
        tap("Alarms on")
        see("Turn alarms off?")
        tap("Keep them on")
        // Or on to the alarms page, with nothing turned off.
        tap("Alarms on")
        tap("Change alarm schedule")
        see("Add alarm")
        assertTrue(store.alarms(ctx).any { it.on })
        pressBack()
        tap("Alarms on")
        tap("Turn off")
        see("Alarms off")
        assertTrue(store.alarms(ctx).none { it.on })
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        assertTrue("nothing left with Android", am.nextAlarmClock == null)
        tap("Alarms off")
        see("Turn alarms on?")
        tap("Turn on")
        see("Alarms on")
        assertTrue(store.alarms(ctx).filter { it.on }.map { it.slot } == listOf(0))
        assertTrue("back with Android", am.nextAlarmClock != null)
    }

    /** Six alarms fit on the page, and all stay in reach while a missed alarm takes some of the room. */
    @Test
    fun sixAlarmsAllInReach() {
        fun onScreen(m: SemanticsMatcher) = compose.onAllNodes(m)[0].assertIsDisplayed()
        val names = listOf("Wake up", "Lunch", "Call Linda", "Water the plants", "Bedtime")
        allowAlarms()
        instrumentation.runOnMainSync {
            for (i in 0 until 5) app.waynephone.data.AlarmStore.save(ctx, app.waynephone.data.WayneAlarm(i, 7 + 3 * i, 30, names[i], app.waynephone.data.AlarmDays.EVERY_DAY, true))
        }
        tapClock()
        for (n in names.take(5)) onScreen(hasText(n) and hasClickAction())
        onScreen(hasText("Add alarm"))
        // The sixth, and then there's no room for more.
        tap("Add alarm")
        tap("Save alarm")
        see("Alarm saved")
        see("7:30", timeoutMs = 8_000)
        assertTrue(app.waynephone.data.AlarmStore.alarms(ctx).size == 6)
        gone("Add alarm")
        for (n in names.take(5)) onScreen(hasText(n) and hasClickAction())
        instrumentation.runOnMainSync {
            for (d in 0L..4L) app.waynephone.data.AlarmStore.addMissed(ctx, names[0], java.time.LocalDate.now().minusDays(d), "7:30 AM")
        }
        see("Missed alarms")
        gone(names[4])
        tap("More  ›")
        onScreen(hasText(names[4]) and hasClickAction())
        onScreen(hasText("Alarms") and hasClickAction())
        tap("‹  Back")
        see(names[1])
    }

    @Test
    fun aMissedAlarmStaysUntilOk() {
        tapClock()
        see("No alarms set")
        // Missed while the page is open.
        instrumentation.runOnMainSync {
            app.waynephone.data.AlarmStore.addMissed(ctx, "Morning tablets", java.time.LocalDate.now(), "8 AM")
        }
        see("Missed alarm")
        see("Morning tablets, today 8 AM")
        pressBack()
        // Looking didn't clear it, and home's line leads back to it.
        tap("Missed: Morning tablets, today 8 AM")
        see("Missed alarm")
        tap("OK")
        gone("Missed alarm")
        see("No alarms set")
        assertTrue(app.waynephone.data.AlarmStore.missed(ctx).isEmpty())
    }

    /** Ways into each Wayne screen from home. */
    private val screens: List<() -> Unit> = listOf(
        { tap("Settings"); see("Quick Settings") },
        { tap("Messaging"); see("Text messages") },
        { tapClock(); see("Alarms") },
    )

    @Test
    fun aDoubleTapDoesNotPressTheNextPage() {
        assertHome()
        Thread.sleep(app.waynephone.ui.TapGuard.leftMs())
        val phone = device.findObject(By.text("Phone")).visibleCenter
        // Two taps ~100 ms apart in the same spot, as a shaky finger does.
        device.click(phone.x, phone.y)
        Thread.sleep(100)
        device.click(phone.x, phone.y)
        see("Keypad")
        Thread.sleep(700)
        compose.waitForIdle()
        // Still on the page the first tap opened (Favorites), nothing on it pressed.
        assertTrue("guard is over", app.waynephone.ui.TapGuard.leftMs() == 0L)
        assertTrue("on the Phone page", exists("Keypad"))
        assertTrue("not on the keypad", !exists("5"))
        pressBack()
        assertHome()
    }
}
