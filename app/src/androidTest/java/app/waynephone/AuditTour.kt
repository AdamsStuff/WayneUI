package app.waynephone

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmStore
import app.waynephone.data.Favorite
import app.waynephone.data.HomePhoto
import app.waynephone.data.RingService
import app.waynephone.data.Sky
import app.waynephone.data.WayneAlarm
import app.waynephone.data.Watch
import app.waynephone.data.Weather
import app.waynephone.data.WeatherRepo
import app.waynephone.ui.Palette
import app.waynephone.ui.Theme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.TimeZone

/**
 * Not a check: a UX audit tour. Walks every screen with realistic data (contacts, recent calls,
 * favorites, alarms, calendar events, new messages) and saves a full-screen screenshot of each,
 * system bars and Android's own pop-ups included, to Android/data/app.waynephone/files/audit.
 * `.github/scripts/ux-audit.sh` runs it once per display zoom / font size setting.
 */
@RunWith(AndroidJUnit4::class)
class AuditTour : WayneTest() {
    private val dir = File(ctx.getExternalFilesDir(null), "audit").apply { mkdirs() }
    private val failures = mutableListOf<String>()

    override fun configure(c: android.content.Context) {
        for (p in listOf("READ_CALL_LOG", "READ_CONTACTS", "CALL_PHONE", "READ_CALENDAR", "POST_NOTIFICATIONS")) {
            shell("pm grant ${c.packageName} android.permission.$p")
        }
        Prefs.saveFavorites(c, listOf(
            Favorite("Linda", "5550100001"), Favorite("Gail", "5550100002"), Favorite("Mike Jennings", "5550100003"),
            Favorite("Dr. Patel's office", "5550100004"), Favorite("Joe Fitzgerald-Montgomery", "5550100005"), Favorite("Mom", "5550100006"),
        ))
        AlarmStore.save(c, WayneAlarm(0, 8, 0, "Morning tablets", AlarmDays.EVERY_DAY, true))
        AlarmStore.save(c, WayneAlarm(1, 20, 30, "Evening tablets", AlarmDays.EVERY_DAY, true))
        Prefs.setPlace(c, app.waynephone.data.Place("Baltimore", 39.29, -76.61))
        Prefs.setWatch(c, setOf(Watch.WIFI, Watch.RINGER))
        WeatherRepo.save(c, Weather(41, Sky.PARTLY, "Rain later"))
        fakeData(c)
    }

    /** Contacts, call history and a few calendar events, written as Android's shell user. */
    private fun fakeData(c: android.content.Context) {
        val ui = instrumentation.uiAutomation
        ui.adoptShellPermissionIdentity()
        try {
            val cr = c.contentResolver
            if (cr.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf(ContactsContract.RawContacts._ID), null, null, null)?.use { it.count } == 0) {
                val names = listOf("Adam", "Anne Whitaker", "Bob", "Carol", "Dr. Patel's office", "Gail", "Joe Fitzgerald-Montgomery",
                    "Linda", "Margaret", "Mike Jennings", "Mom", "Pharmacy (CVS)", "Rev. Thomas", "Sam", "Susan", "Tom")
                names.forEachIndexed { i, n ->
                    val ops = arrayListOf(
                        ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build(),
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                            .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, n).build(),
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                            .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, "555%07d".format(200 + i))
                            .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build(),
                    )
                    runCatching { cr.applyBatch(ContactsContract.AUTHORITY, ops) }.onFailure { failures += "contact $n: $it" }
                }
            }
            runCatching { cr.delete(CallLog.Calls.CONTENT_URI, null, null) }
            val now = System.currentTimeMillis()
            listOf(
                Triple("5550100001", CallLog.Calls.OUTGOING_TYPE, 40L), Triple("5550100002", CallLog.Calls.INCOMING_TYPE, 180L),
                Triple("8382407668", CallLog.Calls.INCOMING_TYPE, 300L), Triple("5550100004", CallLog.Calls.OUTGOING_TYPE, 1500L),
                Triple("5550100005", CallLog.Calls.INCOMING_TYPE, 2000L), Triple("5550100006", CallLog.Calls.OUTGOING_TYPE, 3000L),
                Triple("5550100001", CallLog.Calls.INCOMING_TYPE, 4000L), Triple("5550100003", CallLog.Calls.OUTGOING_TYPE, 5000L),
                Triple("5550100002", CallLog.Calls.OUTGOING_TYPE, 6000L),
            ).forEach { (num, type, mins) ->
                runCatching {
                    cr.insert(CallLog.Calls.CONTENT_URI, ContentValues().apply {
                        put(CallLog.Calls.NUMBER, num); put(CallLog.Calls.TYPE, type)
                        put(CallLog.Calls.DATE, now - mins * 60_000); put(CallLog.Calls.DURATION, 60)
                        put(CallLog.Calls.NEW, 0); put(CallLog.Calls.IS_READ, 1)
                    })
                }.onFailure { failures += "call log: $it" }
            }
            runCatching { calendar(c, now) }.onFailure { failures += "calendar: $it" }
        } finally {
            ui.dropShellPermissionIdentity()
        }
    }

    private fun calendar(c: android.content.Context, now: Long) {
        val cr = c.contentResolver
        val acct = "audit"
        val asSync = CalendarContract.Calendars.CONTENT_URI.buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, acct)
            .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()
        val existing = cr.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.ACCOUNT_NAME}=?", arrayOf(acct), null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
        if (existing != null) return
        val cal = cr.insert(asSync, ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, acct)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, "Wayne")
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, "Wayne")
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF3F8EFC.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, acct)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        })!!.lastPathSegment!!.toLong()
        val hour = 3_600_000L
        listOf(
            Triple("Dentist - Dr. Patel, 1200 N Charles St, second floor", 3 * hour, hour),
            Triple("Lunch with Bob", 27 * hour, 2 * hour),
            Triple("Faculty emeritus lecture: The History of Maritime Trade in the Chesapeake", 50 * hour, 2 * hour),
            Triple("Haircut", 74 * hour, hour),
        ).forEach { (title, inMs, len) ->
            cr.insert(CalendarContract.Events.CONTENT_URI, ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, cal); put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, now + inMs); put(CalendarContract.Events.DTEND, now + inMs + len)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            })
        }
    }

    private var n = 0

    /** A screenshot of the whole screen, numbered so the files sort in tour order. */
    private fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(700)
        val f = File(dir, "%02d-%s.png".format(++n, name))
        if (!device.takeScreenshot(f)) failures += "screenshot $name"
    }

    /** One stop on the tour; a failure is noted and the tour goes on from home. */
    private fun stop(name: String, body: () -> Unit) {
        runCatching(body).onFailure {
            failures += "$name: ${it.message?.take(300)}"
            runCatching { shot("$name-FAILED") }
        }
        runCatching { device.pressHome(); compose.waitForIdle(); Thread.sleep(500) }
    }

    /** Swipes a scrolling page down a screen at a time, a shot each, until its end. */
    private fun shotsWhileScrolling(name: String, max: Int = 14) {
        shot("$name-1")
        for (i in 2..max) {
            val list = compose.onAllNodes(hasScrollToNodeAction()).onFirst()
            val range = list.fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            if (range != null && range.value() >= range.maxValue() - 1f) return
            list.performTouchInput { swipeUp(startY = bottom * 0.85f, endY = top + height * 0.2f, durationMillis = 600) }
            shot("$name-$i")
        }
    }

    @Test
    fun tour() {
        stop("home-quiet") {
            assertHome(10_000)
            Thread.sleep(2_000) // calendar + call log load
            shot("home-quiet")
        }
        stop("home-one-message") {
            arrive(message("Linda", "Are you coming on Sunday? Mom is making her lasagna", 4))
            shot("home-one-message")
        }
        stop("home-busy") {
            arrive(
                message("Gail", "Reacted 🥰 to \"I love YOU\"", 9),
                missedCall("Mike Jennings", "5550100003", 25),
                message("(838) 240-7668", "We're currently filling 18 spots. If you're interested, reply YES", 280),
                message("Joe Fitzgerald-Montgomery", "Sent a photo", 1560),
                message("Mom", "❤️ to “Yes!”", 330),
            )
            shot("home-busy")
        }
        stop("see-all") {
            tap("See all recent messages")
            shot("see-all")
        }
        stop("call-back-confirm") {
            tap(callButton, what = "Call back")
            shot("call-back-confirm")
        }
        stop("messaging-folder") {
            tap("Messaging")
            shot("messaging-folder")
            tap("All Apps")
            shot("all-apps")
            tap("Search")
            shot("search")
            compose.onNode(hasSetTextAction()).performTextInput("m")
            shot("search-many")
            compose.onNode(hasSetTextAction()).performTextInput("ess")
            shot("search-one")
        }
        for (grid in AppGrid.entries) stop("all-apps-${grid.label}") {
            Prefs.setAppGrid(ctx, grid)
            tap("Messaging")
            tap("All Apps")
            shot("all-apps-${grid.label}")
            // The emulator's few apps can all fit on one page.
            if (exists("More  ›")) {
                tap("More  ›")
                shot("all-apps-${grid.label}-page-2")
            }
        }
        Prefs.setAppGrid(ctx, AppGrid.TWO_BY_FOUR)
        stop("phone") {
            arrive()
            tap("Phone")
            shot("phone-favorites")
            tap("Recent")
            shot("phone-recent")
            tap("Keypad")
            for (d in "4105551234") tap(d.toString())
            shot("phone-keypad")
            tap("Contacts")
            shot("phone-contacts-letters")
            tap("M")
            shot("phone-contacts-m")
            tap("Mike Jennings")
            shot("phone-call-confirm")
        }
        stop("quick-settings") {
            tap("Settings")
            shot("quick-settings")
            tap("Restart")
            shot("quick-settings-restart")
        }
        stop("home-photo") {
            instrumentation.runOnMainSync { MainScope().launch { HomePhoto.set(ctx, testPhoto()) } }
            compose.waitUntil(10_000) { HomePhoto.image != null }
            for (theme in Theme.entries) {
                instrumentation.runOnMainSync { Palette.theme = theme }
                shot("home-photo-${theme.name.lowercase()}")
            }
            instrumentation.runOnMainSync { Palette.theme = Theme.CLASSIC }
            arrive(message("Linda", "Are you coming on Sunday? Mom is making her lasagna", 4), missedCall("Mike Jennings", "5550100003", 25))
            shot("home-photo-new")
            arrive()
            tapDate()
            see("Done")
            tap("Background photo")
            shot("setup-photo")
            tap("Remove photo")
        }
        stop("clock") {
            tapClock()
            shot("clock-alarms")
            tap("Morning tablets")
            shot("clock-alarm-edit")
            tap("Morning tablets")
            Thread.sleep(1_500) // the keyboard sliding up
            shot("clock-alarm-name")
            pressHome()
            tapClock()
            tap("Add alarm")
            shot("clock-alarm-new")
            pressBack()
            tapClock()
            tap("On")
            shot("clock-turn-off-confirm")
            tap("Keep it on")
            tap("Morning tablets")
            tap("Once a day")
            tap("Every few hours")
            shot("clock-alarm-repeat")
            tap("Done")
            shot("clock-alarm-edit-repeat")
            tap("Save alarm")
            see("Every 4 hours", timeoutMs = 8_000)
            shot("clock-alarms-repeat")
            pressBack()
            shot("home-alarms-on")
            tap("Alarms on")
            shot("home-alarms-off-confirm")
            tap("Turn off")
            shot("home-alarms-off")
            arrive(message("Linda", "Are you coming on Sunday? Mom is making her lasagna", 4), missedCall("Mike Jennings", "5550100003", 25), message("Bob", "Hi", 50))
            shot("home-alarms-off-new")
            tap("Alarms off")
            shot("home-alarms-on-confirm")
            tap("Turn on")
            shot("home-alarms-on-new")
            arrive()
            AlarmStore.save(ctx, WayneAlarm(0, 8, 0, "Morning tablets", AlarmDays.EVERY_DAY, true))
            tapClock()
            tap("Timer")
            shot("clock-timer")
            tap("Start 10 min timer")
            shot("clock-timer-started")
        }
        stop("clock-missed") {
            AlarmStore.save(ctx, WayneAlarm(2, 12, 30, "Midday tablets", AlarmDays.WEEKENDS, true))
            allowAlarms()
            tapClock()
            shot("clock-alarms-3")
            AlarmStore.save(ctx, WayneAlarm(3, 22, 30, "Bedtime tablets", AlarmDays.WEEKDAYS, true))
            AlarmStore.save(ctx, WayneAlarm(4, 6, 45, "Wake up", AlarmDays.WEEKDAYS, false))
            shot("clock-alarms-5")
            AlarmStore.save(ctx, WayneAlarm(5, 16, 0, "Alarm", AlarmDays.EVERY_DAY, true))
            shot("clock-alarms-6")
            pressBack()
            // The fullest this page gets: more alarms than fit under the card, and more missed than it lists at once.
            AlarmStore.delete(ctx, 5)
            val today = java.time.LocalDate.now()
            for (d in 4L downTo 0L) AlarmStore.addMissed(ctx, "Morning tablets", today.minusDays(d), "10:30 AM")
            tapClock()
            shot("clock-missed")
            tap("More  ›")
            shot("clock-missed-more")
            AlarmStore.clearMissed(ctx, AlarmStore.missed(ctx))
            for (s in 2..4) AlarmStore.delete(ctx, s)
        }
        stop("timer-notification") {
            app.waynephone.data.TimerNotice.update(ctx)
            device.openNotification()
            device.wait(Until.hasObject(By.text("+1 min")), 8_000)
            shot("notification-shade-timer")
            device.pressBack()
            AlarmStore.setTimer(ctx, 0L)
            app.waynephone.data.TimerNotice.update(ctx)
        }
        stop("home-alerts") {
            // Home reads the settings as it opens; the 3-second re-check doesn't run under a test clock.
            fun reopenHome() { tap("Settings"); pressBack() }
            shell("svc wifi disable")
            Thread.sleep(2_000)
            reopenHome()
            shot("home-one-setting-off")
            ctx.getSystemService(android.media.AudioManager::class.java).ringerMode = android.media.AudioManager.RINGER_MODE_VIBRATE
            reopenHome()
            shot("home-alerts")
            arrive(message("Gail", "Call me when you can", 2), missedCall("Mike Jennings", "5550100003", 25))
            Thread.sleep(1_000)
            shot("home-alerts-and-new")
            tap("Settings")
            shot("quick-settings-problems")
            shell("svc wifi enable")
            normalRinger()
            arrive()
        }
        stop("alarm-ringing") {
            AlarmStore.setSnooze(ctx, 0, System.currentTimeMillis() + 3_000)
            device.wait(Until.hasObject(By.text("Stop")), 20_000)
            shot("alarm-ringing")
            instrumentation.runOnMainSync { RingService.stop(ctx) }
            Thread.sleep(1_500)
        }
        stop("alarm-ringing-locked") {
            shell("input keyevent KEYCODE_SLEEP")
            Thread.sleep(1_500)
            AlarmStore.setSnooze(ctx, 1, System.currentTimeMillis() + 3_000)
            device.wait(Until.hasObject(By.text("Stop")), 20_000)
            shot("alarm-ringing-locked")
            instrumentation.runOnMainSync { RingService.stop(ctx) }
            Thread.sleep(1_500)
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
        }
        stop("setup") {
            assertHome()
            tapDate()
            see("Done")
            shotsWhileScrolling("setup")
        }
        stop("setup-home-tiles") {
            tapDate()
            see("Done")
            tap("Home tiles")
            shot("setup-home-tiles")
            tap(hasText("Edit") and hasClickAction(), 1, "Edit (Phone tile)")
            shot("setup-edit-tile")
            pressBack()
        }
        File(dir, "failures.txt").writeText(failures.joinToString("\n").ifEmpty { "none" })
    }
}
