package app.waynephone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * End to end: real notifications (posted by the test, standing in for WhatsApp and the phone app)
 * go through WayneUI's notification listener to the home screen, and leave when they're cleared.
 */
@RunWith(AndroidJUnit4::class)
class RealNotificationsTest : WayneTest(listener = true) {

    private val nm get() = ctx.getSystemService(NotificationManager::class.java)
    private val me = Person.Builder().setName("Me").setKey("me").build()
    private val linda = Person.Builder().setName("Linda").setKey("linda").build()

    // The test app stands in for the messaging app, so it must count as "new" on home.
    override fun configure(c: Context) = Prefs.saveUnreadApps(c, setOf(c.packageName))

    @Before
    fun channel() {
        shell("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Test messages", NotificationManager.IMPORTANCE_DEFAULT))
    }

    @After
    fun clear() {
        nm.cancelAll()
        shell("cmd notification disallow_listener ${ctx.packageName}/${ctx.packageName}.data.UnreadListener")
    }

    private fun base() = Notification.Builder(ctx, CHANNEL)
        .setSmallIcon(Icon.createWithResource(ctx, android.R.drawable.sym_action_chat))

    private fun postMessage(id: Int, vararg lines: Pair<String, Person?>) {
        val style = Notification.MessagingStyle(me)
        lines.forEachIndexed { i, (text, from) ->
            style.addMessage(Notification.MessagingStyle.Message(text, System.currentTimeMillis() - (lines.size - i) * 1_000L, from))
        }
        nm.notify(id, base().setContentTitle("Linda").setStyle(style).build())
    }

    @Test
    fun aMessageArrivesOnHomeAndLeavesWhenCleared() {
        assertHome()
        postMessage(1, "Are you coming Sunday?" to linda)
        see("Are you coming Sunday?", timeoutMs = 20_000)
        see("Linda")
        see("1 NEW")
        // The app clears its notification (Wayne read it there): it leaves home.
        nm.cancel(1)
        see("No new messages or calls", timeoutMs = 10_000)
    }

    @Test
    fun yourOwnReplyIsNotShownAsNew() {
        assertHome()
        // Wayne replied from the notification: the newest line is his own.
        postMessage(2, "Are you coming Sunday?" to linda, "Yes, see you then" to null)
        // Give the listener time to see it, then check home still says nothing new.
        postMessage(3, "Bring the photos" to linda)
        see("Bring the photos", timeoutMs = 20_000)
        assertTrue(!exists("Yes, see you then"))
        assertTrue(!exists("Are you coming Sunday?"))
    }

    @Test
    fun aMissedCallShowsWithItsOwnCallBackButton() {
        val pressed = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) = pressed.countDown()
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(CALL_BACK), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            val callBack = PendingIntent.getBroadcast(
                ctx, 0, Intent(CALL_BACK).setPackage(ctx.packageName), PendingIntent.FLAG_IMMUTABLE,
            )
            nm.notify(
                4,
                base()
                    .setCategory(Notification.CATEGORY_MISSED_CALL)
                    .setContentTitle("Missed call")
                    .setContentText("Linda")
                    .addAction(Notification.Action.Builder(null as Icon?, "Call back", callBack).build())
                    .addAction(Notification.Action.Builder(null as Icon?, "Message", callBack).build())
                    .build(),
            )
            see("Missed call", timeoutMs = 20_000)
            see("Linda")
            tap(callButton, what = "the Call button")
            // "Call Linda?" first (see NewMessagesTest.missedCallHasCallBack).
            see("Call Linda?")
            tap("Call")
            assertTrue("Call back should press the notification's own Call back", pressed.await(10, TimeUnit.SECONDS))
        } finally {
            ctx.unregisterReceiver(receiver)
        }
    }

    @Test
    fun callingOneBackKeepsTheOtherMissedCaller() {
        val call = PendingIntent.getBroadcast(ctx, 0, Intent(CALL_BACK).setPackage(ctx.packageName), PendingIntent.FLAG_IMMUTABLE)
        fun missed(id: Int, title: String, text: String) = nm.notify(
            id,
            base().setCategory(Notification.CATEGORY_MISSED_CALL).setContentTitle(title).setContentText(text)
                .addAction(Notification.Action.Builder(null as Icon?, "Call back", call).build()).build(),
        )
        missed(5, "Missed call", "Linda")
        see("Linda", timeoutMs = 20_000)
        Thread.sleep(1_100)
        // The other way round, as Google's phone app does it.
        missed(6, "Bob", "Missed call")
        see("Bob", timeoutMs = 20_000)
        tap(callButton, what = "the top Call button")
        see("Call Bob?")
        tap("Call")
        pressHome()
        see("Linda", timeoutMs = 10_000)
        gone("Bob", timeoutMs = 10_000)
    }

    private companion object {
        const val CHANNEL = "test-messages"
        const val CALL_BACK = "app.waynephone.test.CALL_BACK"
    }
}
