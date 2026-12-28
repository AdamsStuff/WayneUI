package app.waynephone

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmMath
import app.waynephone.data.Event
import app.waynephone.data.NextRing
import app.waynephone.data.Unread
import app.waynephone.data.WayneAlarm
import app.waynephone.ui.AllNewScreen
import app.waynephone.ui.HomeScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Not a check: renders home and the See-all list with busy, real-looking data and saves PNGs
 * to the app's files (Android/data/app.waynephone/files/shots) so layout can be looked at.
 */
@RunWith(AndroidJUnit4::class)
class LayoutShots {
    private val updates = QueuedUpdates()
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    private val compose = createComposeRule(updates.dispatcher)
    @get:Rule val rules: org.junit.rules.RuleChain = org.junit.rules.RuleChain.outerRule(updates.runWhenIdle(compose)).around(compose)
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val now = System.currentTimeMillis()

    private fun msg(from: String, text: String, mins: Long) =
        Unread("w|$from|$text", Defaults.WHATSAPP, "⁨$from⁩", text, now - mins * 60_000, missedCall = false, open = null)
    private fun call(from: String, mins: Long, n: Int) = (0 until n).map {
        Unread("c|$from|$it", Defaults.dialer(ctx), from, "", now - (mins + it) * 60_000, missedCall = true, open = null, number = "5551234567")
    }

    private val unread = listOf(
        msg("Gail", "Reacted 🥰 to \"I love YOU\"", 9),
        msg("(838) 240-7668", "We're currently filling 18 spots. If you're interested, reply YES", 280),
        msg("Mom", "❤️ to “Yes!”", 330),
    ) + call("Mike Jennings", 1430, 3) + listOf(
        msg("Joe Fitzgerald-Montgomery", "Reacted ❤️ to an image", 1560),
        msg("+1 234-567-8901", "👍 to “Sent!”", 2100),
    )
    private val tiles = listOf(
        Defaults.quickSettingsTile(),
        Tile("apps", "Apps", TileKind.APP, listOf(AppLauncher.ALL_APPS), TileIcon.APPS, TileColor.PURPLE),
        Tile("phone", "Phone", TileKind.PHONE, listOf(Defaults.dialer(ctx)), TileIcon.PHONE, TileColor.GREEN),
        Tile("messaging", "Messaging", TileKind.FOLDER, listOf(Defaults.WHATSAPP), TileIcon.CHAT, TileColor.BLUE),
    )
    private val event = Event(1, "Work Order Task WOT0012345 - replace router at main office", now + 3_600_000, now + 7_200_000, false)

    private fun shoot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            val base = LocalDensity.current
            val w = LocalConfiguration.current.screenWidthDp.toFloat()
            CompositionLocalProvider(LocalDensity provides Density(base.density * w / 400f, fontScale = 1f)) { content() }
        }
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val events = listOf(
        event,
        Event(2, "Dentist - Dr. Patel", now + 26 * 3_600_000L, now + 27 * 3_600_000L, false),
        Event(3, "Lunch with Bob", now + 50 * 3_600_000L, now + 51 * 3_600_000L, false),
    )

    private fun home(events: List<Event>?, alerts: List<String> = emptyList(), people: List<Unread> = unread, tag: String? = null, soon: NextRing? = null) = @androidx.compose.runtime.Composable {
        HomeScreen(now, null, tiles, people, events, {}, {}, {}, {}, {}, null, {}, alerts, settingsTag = tag, alarmSoon = soon)
    }

    @Test fun homeWithEvent() = shoot("home-event", home(events))
    @Test fun homeOnePerson() = shoot("home-1person", home(events, people = unread.take(1)))
    @Test fun homeTwoPeople() = shoot("home-2people", home(events, people = unread.take(2)))
    @Test fun homeNoEvent() = shoot("home-noevent", home(emptyList()))
    @Test fun homeEventAlert() = shoot("home-event-alert", home(events, listOf("Alarms may not ring"), tag = "Messages silent"))
    @Test fun homeTag() = shoot("home-tag", home(events, tag = "Ringer is off"))
    @Test fun homeTwoAlerts() = shoot("home-two-alerts", home(events, listOf("Missed: Morning tablets, Fri 8 AM", "Alarms may not ring"), emptyList(), tag = "2 to check"))
    // The bar for an alarm within 4 hours: a quiet home, a busy one, and giving way to a warning.
    private val tablets = NextRing(WayneAlarm(0, 20, 0, "Evening tablets", AlarmDays.EVERY_DAY, true), now + 2 * 3_600_000L)
    private val withAlarm = (events + Event(AlarmMath.eventId(0), "Alarm: Evening tablets", tablets.at, tablets.at, false)).sortedBy { it.begin }
    @Test fun homeAlarmSoon() {
        shoot("home-alarm-soon", home(withAlarm, people = emptyList(), soon = tablets))
        compose.onNodeWithText("Alarm at", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Evening tablets").assertIsDisplayed()
        compose.onNodeWithText("Alarm: Evening tablets").assertDoesNotExist()
    }
    @Test fun homeAlarmSoonBusy() = shoot("home-alarm-soon-busy", home(withAlarm, soon = tablets))
    @Test fun homeAlarmSoonAlert() {
        shoot("home-alarm-soon-alert", home(withAlarm, listOf("Alarms may not ring"), emptyList(), soon = tablets))
        compose.onNodeWithText("Alarm at", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Alarm: Evening tablets", substring = true).assertIsDisplayed()
    }
    @Test fun allNew() = shoot("all-new") { AllNewScreen(now, unread) {} }
}
