package app.waynephone

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.media.AudioManager
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.ComponentNameMatchers.hasPackageName
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.matcher.IntentMatchers.isInternal
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.waynephone.data.Unread
import app.waynephone.data.UnreadStore
import app.waynephone.ui.SETUP_TAPS
import org.hamcrest.Matchers.anyOf
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import java.io.FileInputStream
import java.time.ZoneId

/**
 * Shared setup for the screen tests. Each test starts like a freshly set-up phone: WayneUI is the
 * Home app, three tiles (Settings, Phone, a Messaging folder), no settings alerts and
 * nothing new. Other apps that a tap would open are stubbed out (the intent is recorded instead), so
 * a test can check what Wayne's tap asked for without leaving WayneUI.
 */
abstract class WayneTest(
    /** Turn on WayneUI's notification access, so real notifications reach home. */
    private val listener: Boolean = false,
) {
    protected val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    protected val ctx: Context = instrumentation.targetContext
    protected val device: UiDevice = UiDevice.getInstance(instrumentation)

    /** Extra on-phone settings to save before WayneUI starts. */
    protected open fun configure(c: Context) {}

    private val freshPhone = object : ExternalResource() {
        override fun before() {
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
            shell("cmd package set-home-activity ${ctx.packageName}/.MainActivity")
            shell("cmd notification ${if (listener) "allow" else "disallow"}_listener ${ctx.packageName}/${ctx.packageName}.data.UnreadListener")
            ctx.getSharedPreferences("wayne", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("wayne_kept", Context.MODE_PRIVATE).edit().clear().commit()
            java.io.File(ctx.filesDir, "home_photo.jpg").delete()
            // No alarms or timer left over from another test (they'd ring, or warn on home).
            ctx.createDeviceProtectedStorageContext().getSharedPreferences("alarms", Context.MODE_PRIVATE).edit().clear().commit()
            app.waynephone.data.AlarmScheduler.scheduleAll(ctx)
            app.waynephone.data.RingService.stop(ctx)
            Prefs.saveTiles(ctx, testTiles(ctx))
            ctx.getSharedPreferences("wayne", Context.MODE_PRIVATE).edit().putBoolean("qsTileAdded", true).commit()
            Prefs.setWatch(ctx, emptySet())
            // Skip the first-open permission requests (they'd cover the screen with system dialogs).
            Prefs.setAskedPermissions(ctx)
            configure(ctx)
            instrumentation.runOnMainSync { UnreadStore.reset(ctx) }
            normalRinger()
        }
    }

    private val updates = QueuedUpdates()

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    val compose = createAndroidComposeRule<MainActivity>(updates.dispatcher)

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(freshPhone).around(IntentsRule()).around(updates.runWhenIdle(compose)).around(compose)

    @Before
    fun stubOtherApps() {
        // Anything that would open another app (dialer, clock, Settings panels) is answered
        // straight away instead, and recorded for intended(...) checks. Not the test library's own
        // blank screen, though: it opens that to close WayneUI, and waits 45 s if it never comes up.
        val testLibrary = hasComponent(hasPackageName(instrumentation.context.packageName))
        intending(not(anyOf(isInternal(), testLibrary))).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
    }

    @After
    fun tearDown() {
        normalRinger()
    }

    // ---- Helpers ----

    protected fun shell(cmd: String): String {
        val pfd = instrumentation.uiAutomation.executeShellCommand(cmd)
        return FileInputStream(pfd.fileDescriptor).use { it.readBytes().decodeToString() }.also { pfd.close() }
    }

    /** Everything an alarm needs is allowed, so the Clock page has no "Alarms may not ring" card. */
    protected fun allowAlarms() {
        shell("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        shell("appops set ${ctx.packageName} USE_FULL_SCREEN_INTENT allow")
        shell("dumpsys deviceidle whitelist +${ctx.packageName}")
    }

    protected fun normalRinger() {
        runCatching { ctx.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_NORMAL }
    }

    protected val zone: ZoneId get() = ZoneId.systemDefault()
    protected val todayText: String get() = TimeText.date(System.currentTimeMillis(), zone)

    /** The green Call button on a missed call (an icon on home, so matched by its description). */
    protected val callButton: SemanticsMatcher get() = androidx.compose.ui.test.hasContentDescription("Call") and hasClickAction()

    /** The pencil in a folder's corner (no word on it, so matched by its description). */
    protected val editButton: SemanticsMatcher get() = androidx.compose.ui.test.hasContentDescription("Edit") and hasClickAction()

    protected fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    protected fun exists(text: String) = exists(hasText(text))

    /** Waits for [text] to be on screen. */
    protected fun see(text: String, timeoutMs: Long = 5_000) = see(hasText(text), timeoutMs, text)

    protected fun see(m: SemanticsMatcher, timeoutMs: Long = 5_000, what: String = m.description) {
        try {
            compose.waitUntil(timeoutMs) { exists(m) }
        } catch (e: Throwable) {
            // What WayneUI itself noted: whether the listener was connected, say.
            val log = runCatching { app.waynephone.data.ActivityLog.text(ctx).lines().takeLast(30).joinToString("\n") }.getOrNull()
            throw AssertionError("Expected to see \"$what\" on screen. Log:\n$log", e)
        }
    }

    /** Waits for [text] to leave the screen. */
    protected fun gone(text: String, timeoutMs: Long = 5_000) {
        try {
            compose.waitUntil(timeoutMs) { !exists(text) }
        } catch (e: Throwable) {
            throw AssertionError("Expected \"$text\" to go away", e)
        }
    }

    /** Taps the button showing [text] (scrolling to it first where the page scrolls). */
    protected fun tap(text: String, index: Int = 0) = tap(hasText(text) and hasClickAction(), index, text)

    protected fun tap(m: SemanticsMatcher, index: Int = 0, what: String = m.description) {
        // Lazy lists (Home Screen Configuration) only build what's on screen: scroll it into being.
        if (!exists(m)) runCatching { compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(m) }
        see(m, what = what)
        val node = compose.onAllNodes(m)[index]
        scrollIfNeeded(node)
        // Taps right after a page change are ignored on purpose (see TapGuard).
        waitOutTapGuard()
        node.performClick()
        compose.waitForIdle()
    }

    /** Waits until taps count again, then clears the guard: test touches don't carry the phone's real time. */
    protected fun waitOutTapGuard() {
        Thread.sleep(app.waynephone.ui.TapGuard.leftMs())
        app.waynephone.ui.TapGuard.clear()
    }

    /** The alarm's Stop page ignores taps for a moment once it's showing (see RingActivity). */
    protected fun waitOutStopGuard() {
        Thread.sleep(app.waynephone.ui.TapGuard.ALARM_MS)
        while (app.waynephone.ui.TapGuard.leftMs() > 0L) Thread.sleep(50)
    }

    private fun scrollIfNeeded(node: SemanticsNodeInteraction) {
        runCatching { node.performScrollTo() }
    }

    /** The navbar Back button, as Wayne would press it. */
    protected fun pressBack() {
        device.pressBack()
        compose.waitForIdle()
    }

    /** The navbar Home button. */
    protected fun pressHome() {
        device.pressHome()
        compose.waitForIdle()
    }

    /** Home is showing: the date, the tiles. */
    protected fun assertHome(timeoutMs: Long = 8_000) {
        see(todayText, timeoutMs)
        see(hasText("Settings") and hasClickAction(), timeoutMs, "the Settings tile")
        see(hasText("Messaging") and hasClickAction(), timeoutMs, "the Messaging tile")
    }

    /** The time on home, which opens the alarms and timer page. */
    protected fun tapClock() = tap(hasText(TimeText.amPm(System.currentTimeMillis(), zone)) and hasClickAction(), what = "the clock")

    /** The date on home, [times] quick taps (5 open Home Screen Configuration). */
    protected fun tapDate(times: Int = SETUP_TAPS) {
        compose.onAllNodes(hasText(todayText))[0].performTouchInput {
            repeat(times) { click(); advanceEventTime(100) }
        }
        compose.waitForIdle()
        waitOutTapGuard()
    }

    /** A bright made-up picture (sky, sun, hills; wide, like most photos) in the app's cache. */
    protected fun testPhoto(): android.net.Uri {
        val b = android.graphics.Bitmap.createBitmap(4000, 3000, android.graphics.Bitmap.Config.ARGB_8888)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        android.graphics.Canvas(b).apply {
            paint.shader = android.graphics.LinearGradient(0f, 0f, 0f, 2000f, 0xFFFFFFFF.toInt(), 0xFF8FCBFF.toInt(), android.graphics.Shader.TileMode.CLAMP)
            drawPaint(paint)
            paint.shader = null
            paint.color = 0xFFFFE680.toInt(); drawCircle(2200f, 700f, 260f, paint)
            paint.color = 0xFF7DBB5A.toInt(); drawCircle(1500f, 3400f, 1700f, paint)
            paint.color = 0xFF4E9A46.toInt(); drawCircle(2900f, 3700f, 1700f, paint)
        }
        val f = java.io.File(ctx.cacheDir, "test_photo.jpg")
        f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        return android.net.Uri.fromFile(f)
    }

    /** Shows [items] on home as if their notifications had arrived. */
    protected fun arrive(vararg items: Unread) {
        instrumentation.runOnMainSync { UnreadStore.set(ctx, items.toList()) }
        compose.waitForIdle()
    }

    protected fun message(from: String, text: String, minutesAgo: Long = 5, pkg: String = Defaults.WHATSAPP, key: String = "$pkg|$from|$text") =
        Unread(key, pkg, from, text, System.currentTimeMillis() - minutesAgo * 60_000, missedCall = false, open = null)

    protected fun missedCall(from: String, number: String?, minutesAgo: Long = 3) =
        Unread("call|$from|$minutesAgo", Defaults.dialer(ctx), from, "", System.currentTimeMillis() - minutesAgo * 60_000, missedCall = true, open = null, number = number)

    companion object {
        /** Settings on its own on top; Phone and a Messaging folder (Text messages, WhatsApp, All Apps) below. */
        fun testTiles(c: Context) = listOf(
            Defaults.quickSettingsTile(),
            Tile("phone", "Phone", TileKind.PHONE, listOf(Defaults.dialer(c)), TileIcon.PHONE, TileColor.GREEN),
            Tile("messaging", "Messaging", TileKind.FOLDER, listOf(Defaults.sms(c), Defaults.WHATSAPP, AppLauncher.ALL_APPS), TileIcon.CHAT, TileColor.BLUE),
        )
    }
}
