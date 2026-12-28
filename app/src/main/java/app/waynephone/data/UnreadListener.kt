package app.waynephone.data

import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import app.waynephone.Defaults
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A message or missed call waiting for Wayne, taken from a notification. */
data class Unread(
    val key: String,
    val pkg: String,
    /** Who it's from (or the group chat's name). */
    val from: String,
    val text: String,
    val time: Long,
    val missedCall: Boolean,
    /** Opens the chat / call log, as tapping the notification would. */
    val open: PendingIntent?,
    /** A missed call's own "Call back" button, when the phone app offers one. */
    val callBack: PendingIntent? = null,
    /** A missed call's number, when the notification says it (for dialing without [callBack]). */
    val number: String? = null,
    /** A new voicemail, posted by the phone app or Android's own phone service. */
    val voicemail: Boolean = false,
)

/**
 * What the listener currently sees, plus items swiped out of the shade without being opened
 * ("kept"), so an accidental swipe doesn't lose a message. Kept items go once the chat is
 * opened from home or its app is opened from a tile. The home screen filters by the apps
 * chosen in Setup.
 */
object UnreadStore {
    private val _items = MutableStateFlow<List<Unread>>(emptyList())
    val items: StateFlow<List<Unread>> = _items

    private var live: List<Unread> = emptyList()
    private var kept: List<Unread> = emptyList()
    private var loaded = false

    /**
     * Whether Android has the listener connected right now. Without it the home screen would
     * show "No new messages" while messages pile up unseen, so home warns instead ([blind]).
     */
    @Volatile private var connected = false
    private val createdAt = android.os.SystemClock.elapsedRealtime()

    internal fun setConnected(on: Boolean) { connected = on }

    /**
     * True when new messages can't be seen: notification access is off, or Android hasn't
     * connected the listener for a while (a few seconds after starting is normal).
     */
    fun blind(c: Context): Boolean =
        !hasAccess(c) || (!connected && android.os.SystemClock.elapsedRealtime() - createdAt > 20_000)
    private var prefs: android.content.SharedPreferences? = null

    // For the activity log: why Android took a notification away, by its key.
    private var log: Context? = null
    private val reasons = HashMap<String, String>()
    /** What [load] brought back, until it has been published. */
    private var restored = emptySet<String>()

    internal fun removed(key: String, reason: String) { reasons[key] = reason }

    private fun load(c: Context) {
        if (loaded) return
        loaded = true
        log = c.applicationContext
        prefs = c.applicationContext.getSharedPreferences("wayne_kept", Context.MODE_PRIVATE)
        kept = KeptCodec.decode(prefs?.getString("kept", null))
            // The notification's own call-back button didn't survive the restart, so the row needs a number.
            .map { u -> if (u.missedCall && u.number == null) u.copy(number = Calls.numberOf(c, u)) else u }
        // What was showing when the phone restarted (or WayneUI was closed): Android forgets every
        // notification in a restart, and the apps don't all post theirs again.
        live = KeptCodec.decode(prefs?.getString("live", null))
        keepLive(c)
        restored = kept.map { it.key }.toSet()
    }

    /** Shows what was waiting before a restart, without waiting for the listener to connect. */
    fun start(c: Context) {
        if (loaded) return
        load(c)
        publish()
    }

    /** For tests: as on a new phone. */
    internal fun reset(c: Context) {
        load(c)
        live = emptyList()
        kept = emptyList()
        publish()
    }

    /**
     * Nobody is watching the shade: hold on to what was in it, since it could go without us knowing.
     * When the listener is back, an item still in the shade takes its kept copy's place.
     */
    private fun keepLive(c: Context) {
        kept = keepAll(kept, live.filter { u ->
            counts(c, u) && (!u.missedCall || Calls.waiting(u, app.waynephone.Prefs.missedSeen(c), app.waynephone.Prefs.missedSeenFrom(c)))
        })
        live = emptyList()
    }

    /** Whether family chose this item's app to show as new on home. */
    private fun counts(c: Context, u: Unread, chosen: Set<String> = app.waynephone.Prefs.unreadApps(c)) = chosen.let { apps ->
        u.pkg in apps || (u.voicemail && apps.any { app.waynephone.Defaults.isDialer(c, it) })
    }

    /** The listener was disconnected. */
    internal fun lost(c: Context) {
        load(c)
        keepLive(c)
        publish()
    }

    /** [why]: what Wayne just did, for the log. */
    private fun publish(why: String? = null) {
        val liveKeys = live.map { it.key }.toSet()
        val before = _items.value
        _items.value = (live + kept.filter { it.key !in liveKeys }).sortedByDescending { it.time }
        prefs?.edit()?.putString("kept", KeptCodec.encode(kept))?.putString("live", KeptCodec.encode(live))?.apply()
        log?.let { c ->
            ActivityLog.items(c, before, _items.value, why, HashMap(reasons), restored) { counts(c, it, app.waynephone.Prefs.peekUnreadApps(c)) }
            restored = emptySet()
            reasons.keys.retainAll(_items.value.map { it.key }.toSet())
        }
    }

    internal fun set(c: Context, list: List<Unread>) {
        load(c)
        live = list
        publish()
    }

    /** Swiped away (not opened): keep showing it on home. */
    internal fun keep(c: Context, u: Unread) {
        load(c)
        if (counts(c, u, app.waynephone.Prefs.peekUnreadApps(c))) ActivityLog.item(c, u, "notification gone, kept on home: ${reasons.remove(u.key) ?: "not opened"}")
        kept = kept.filter { it.key != u.key } + u
        publish()
    }

    /** Opened from the shade, or cleared by its app (read there): nothing to keep. */
    internal fun drop(c: Context, key: String) {
        load(c)
        if (kept.none { it.key == key }) return
        kept = kept.filter { it.key != key }
        publish()
    }

    /** Wayne opened this chat from home: forget kept items for it. */
    fun opened(c: Context, u: Unread) {
        load(c)
        ActivityLog.item(c, u, "opened or called back from home")
        // A missed call kept from the call log can have another package than its notification.
        val same = { it: Unread -> (it.pkg == u.pkg || u.missedCall) && it.from.equals(u.from, true) && it.missedCall == u.missedCall }
        kept = kept.filterNot(same)
        // Called back or looked at: take that caller's notifications away, as the phone app may not.
        if (u.missedCall) live.filter(same).forEach { UnreadListener.dismiss(it.key) }
        publish("opened or called back from home")
    }

    /** Wayne saw these missed calls among the Phone page's recent calls. */
    fun sawCalls(c: Context, seen: List<Unread>) {
        load(c)
        val keys = seen.map { it.key }.toSet()
        if (kept.none { it.key in keys }) return
        kept = kept.filter { it.key !in keys }
        publish("seen on the Phone page")
    }

    /** Wayne opened this app from a tile or folder: he's seen what was waiting there. */
    fun openedApp(c: Context, pkg: String) {
        load(c)
        if (app.waynephone.Defaults.isDialer(c, pkg)) app.waynephone.Prefs.setMissedSeen(c, System.currentTimeMillis())
        if (kept.none { it.pkg == pkg }) return
        kept = kept.filter { it.pkg != pkg }
        publish("its app was opened from a tile")
    }

    fun hasAccess(c: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName)

    /** The system screen where notification access is turned on for this app. */
    fun accessSettings(c: Context): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(c, UnreadListener::class.java).flattenToString(),
            )
}

/**
 * Keeps [UnreadStore] in step with the notification shade, so new texts and missed calls
 * show on the home screen instead of getting lost in the drawer. They disappear when the
 * app clears its notification (usually once the chat is opened).
 */
class UnreadListener : NotificationListenerService() {
    companion object {
        private var connected: UnreadListener? = null

        /** Being taken away by WayneUI itself, once dealt with (so not to be kept). */
        private val dismissing = HashSet<String>()

        fun dismiss(key: String) {
            val l = connected ?: return
            dismissing += key
            runCatching { l.cancelNotification(key) }
        }

        /**
         * Gone without Wayne reading it: swiped away, cleared by another app that sees notifications,
         * or its app was updated, stopped, timed it out or had its notifications turned off.
         */
        internal fun unread(reason: Int) = reason in setOf(
            REASON_CANCEL, REASON_CANCEL_ALL, REASON_GROUP_SUMMARY_CANCELED,
            REASON_PACKAGE_CHANGED, REASON_USER_STOPPED, REASON_TIMEOUT, REASON_SNOOZED,
            REASON_PACKAGE_BANNED, REASON_CHANNEL_BANNED, REASON_CHANNEL_REMOVED,
            REASON_LISTENER_CANCEL, REASON_LISTENER_CANCEL_ALL, REASON_ASSISTANT_CANCEL, REASON_LOCKDOWN,
        )

        /** Whether a sender's name is the phone owner's. Blank names (see [redactedText]) say nothing. */
        internal fun sameName(self: String?, sender: String?) = !self.isNullOrBlank() && self == sender

        /**
         * Android 15+ hides texts that look like they hold a sign-in code from apps like this one,
         * and puts this line in their place (null on older versions).
         */
        private val redactedText: String? by lazy {
            runCatching {
                val r = android.content.res.Resources.getSystem()
                r.getString(r.getIdentifier("redacted_notification_message", "string", "android"))
            }.getOrNull()
        }

        /**
         * Who a missed call is from. Samsung's title is "Missed call" with the caller in the text;
         * Google's phone app and WhatsApp can have them the other way round.
         */
        internal fun caller(title: String, text: String): String = when {
            title.contains("missed", true) -> text.ifBlank { title }
            text.isBlank() || text.contains("missed", true) -> title
            else -> text
        }
    }

    /** Each notification as last read, since Android strips the messages out of a removed one. */
    private val read = HashMap<String, Unread?>()

    /** Groups that have had a message of their own: their summary only repeats those. */
    private val withMessages = HashSet<String>()

    override fun onListenerConnected() {
        connected = this
        UnreadStore.setConnected(true)
        ActivityLog.add(this, "message") { "Message alerts connected" }
        ActivityLog.checkPhone(this)
        refresh()
    }

    override fun onListenerDisconnected() {
        connected = null
        read.clear()
        withMessages.clear()
        UnreadStore.setConnected(false)
        ActivityLog.add(this, "message") { "Message alerts DISCONNECTED by Android: new messages can't be seen" }
        ActivityLog.checkPhone(this)
        UnreadStore.lost(this)
        requestRebind(ComponentName(this, UnreadListener::class.java))
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // Something new under a key WayneUI took away before: that one isn't dealt with yet.
        sbn?.let { dismissing.remove(it.key) }
        refresh()
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
        if (sbn != null) {
            val u = if (sbn.key in read) read.remove(sbn.key) else parse(sbn)
            // The phone app clears every missed call as soon as any call is placed: keep the ones
            // Wayne hasn't dealt with.
            val cleared = reason == REASON_APP_CANCEL || reason == REASON_APP_CANCEL_ALL
            val waiting = cleared && u != null && u.missedCall && app.waynephone.Defaults.isDialer(this, u.pkg) &&
                Calls.waiting(u, app.waynephone.Prefs.missedSeen(this), app.waynephone.Prefs.missedSeenFrom(this))
            val ours = dismissing.remove(sbn.key)
            UnreadStore.removed(sbn.key, if (ours) "WayneUI cleared it, as it was dealt with" else LogText.removal(reason))
            if (!ours && (unread(reason) || waiting)) u?.let { UnreadStore.keep(this, it) } else UnreadStore.drop(this, sbn.key)
        }
        refresh()
    }

    private fun refresh() {
        // Android couldn't hand them over just now: keep showing what was there, not "No new messages".
        val all = runCatching { activeNotifications }.getOrNull() ?: return
        withMessages.retainAll(all.map { it.groupKey }.toSet())
        withMessages += all.filterNot { isSummary(it) }.map { it.groupKey }
        UnreadStore.set(this, all.mapNotNull { n -> parse(n).also { read[n.key] = it } })
    }

    private fun isSummary(sbn: StatusBarNotification) = sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

    /**
     * Never throws: another app's odd notification (extras that won't unparcel, say) must not crash
     * WayneUI, which would take the home screen and a ringing alarm down with it.
     */
    private fun parse(sbn: StatusBarNotification): Unread? = runCatching { parseOrThrow(sbn) }
        .onFailure { android.util.Log.w("WayneUnread", "skipped ${sbn.packageName}", it) }.getOrNull()

    private fun parseOrThrow(sbn: StatusBarNotification): Unread? {
        val n = sbn.notification ?: return null
        // Group summaries ("3 messages from 2 chats") aren't messages.
        // But a summary with nothing under it is the only sign of a new message. (Not for the phone
        // app's: the call log has each missed call, so its "2 missed calls" would show them twice.)
        if (isSummary(sbn) && (sbn.groupKey in withMessages || Defaults.isDialer(this, sbn.packageName))) return null
        if (n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return null

        val extras = n.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""
        val text = lastMessage(extras)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: ""
        if (title.isBlank() && text.isBlank()) return null
        val hidden = text.isNotBlank() && text == redactedText

        val isDialer = Defaults.isDialer(this, sbn.packageName)
        val isPhoneService = sbn.packageName == Defaults.PHONE_SERVICE
        val missed = n.category == Notification.CATEGORY_MISSED_CALL ||
            (isDialer && (n.channelId?.contains("missed", true) == true || title.contains("missed", true)))
        // Replied from the notification: the chat's newest line is ours, so nothing is waiting.
        // (Not for missed calls: Google's phone app posts those as a chat with the caller as "self".)
        if (!missed && lastIsMine(extras)) return null
        val voicemail = !missed && (isDialer || isPhoneService) && isVoicemail(n.channelId, title, text)
        // Ongoing ones (a call in progress) aren't messages. Some carriers make voicemail ongoing, so it can't be swiped away.
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0 && !voicemail) return null
        // From the phone app (and Android's phone service), only missed calls and voicemail count
        // (not voicemail setup, call reminders, network notices, etc.).
        if ((isDialer || isPhoneService) && !missed && !voicemail) return null

        return Unread(
            key = sbn.key,
            pkg = sbn.packageName,
            from = when {
                missed -> caller(title, text)
                voicemail -> "Voicemail"
                // Android hid who it's from, or the app didn't say: name the app instead.
                hidden || title.isBlank() -> app.waynephone.AppLauncher.label(this, sbn.packageName)
                else -> cleanTitle(title)
            },
            text = when {
                missed -> ""
                // "Voicemail from Linda", or the service's own line ("1 new voicemail").
                voicemail -> title.takeUnless { it.equals("voicemail", true) || it.equals("new voicemail", true) }
                    ?: text.ifBlank { "New voicemail" }
                hidden -> "New message. Tap to read it."
                else -> text
            },
            time = n.`when`.takeIf { it > 0 } ?: sbn.postTime,
            missedCall = missed,
            open = n.contentIntent,
            callBack = if (missed) n.actions?.firstOrNull { a ->
                val t = a.title?.toString().orEmpty()
                t.contains("call", true) && !t.contains("message", true) && !t.contains("text", true)
            }?.actionIntent else null,
            number = if (missed) callerNumber(extras, text, title) else null,
            voicemail = voicemail,
        )
    }

    /** A voicemail notice, by its channel or its words (Samsung and Android's phone service differ). */
    private fun isVoicemail(channel: String?, title: String, text: String): Boolean {
        if (channel != null && (channel.contains("voicemail", true) || channel.contains("voice_mail", true))) {
            // Not "Set up your voicemail" or a voicemail-settings notice.
            return !title.contains("set up", true) && !title.contains("setup", true)
        }
        return Regex("""(new|unheard) voice ?mails?|voice ?mails? from""", RegexOption.IGNORE_CASE).containsMatchIn("$title $text")
    }

    /** The newest message in a chat-style notification. */
    private fun lastMessage(extras: Bundle): String? {
        @Suppress("DEPRECATION")
        val msgs = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return null
        return (msgs.lastOrNull() as? Bundle)?.getCharSequence("text")?.toString()
    }

    /**
     * Whether the newest message in a chat-style notification was sent by the phone's owner
     * (Android shows it as "You"). Own messages have no sender, or the same person as the
     * notification's "self".
     */
    @Suppress("DEPRECATION")
    private fun lastIsMine(extras: Bundle): Boolean {
        val last = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle ?: return false
        val person = last.getParcelable<android.app.Person>("sender_person")
        val sender = last.getCharSequence("sender")?.toString()
        if (person == null && sender.isNullOrBlank()) return true
        val self = extras.getParcelable<android.app.Person>(Notification.EXTRA_MESSAGING_PERSON)
        val selfName = self?.name?.toString() ?: extras.getCharSequence(Notification.EXTRA_SELF_DISPLAY_NAME)?.toString()
        if (person != null && self != null) {
            if (person.key != null && person.key == self.key) return true
            if (person.uri != null && person.uri == self.uri) return true
        }
        val name = person?.name?.toString() ?: sender
        return sameName(selfName, name)
    }

    /** The caller's number: from the notification's person ("tel:…"), or text that is a number. */
    @Suppress("DEPRECATION")
    private fun callerNumber(extras: Bundle, vararg texts: String): String? {
        val people = extras.getParcelableArrayList<android.app.Person>(Notification.EXTRA_PEOPLE_LIST)
        people?.firstNotNullOfOrNull { it.uri?.takeIf { u -> u.startsWith("tel:") }?.removePrefix("tel:") }?.let { return it }
        return texts.firstOrNull { it.matches(Regex("""[+()\d\s.-]{7,}""")) }?.trim()
    }

    /** "Linda (3 messages)" → "Linda". */
    private fun cleanTitle(t: String) = t.replace(Regex("""\s*\(\d+ (new )?messages?\)$"""), "").trim()
}

/** New items from one person in one app, shown as a single row ("Linda · 2"). */
data class UnreadGroup(val latest: Unread, val count: Int) {
    val pkg get() = latest.pkg
    val from get() = latest.from
    val missedCall get() = latest.missedCall
}

/** Groups by person, app and kind (message vs missed call); newest group first. */
fun groupUnread(items: List<Unread>): List<UnreadGroup> =
    items.groupBy { Triple(it.pkg, it.from.lowercase(), it.missedCall) }
        .values
        .map { list -> UnreadGroup(list.maxBy { it.time }, list.size) }
        .sortedByDescending { it.latest.time }

/** [kept] with [more] added; the newer copy wins when both have the same notification. */
internal fun keepAll(kept: List<Unread>, more: List<Unread>): List<Unread> {
    val keys = more.map { it.key }.toSet()
    return kept.filter { it.key !in keys } + more
}

/** Kept items on disk (the open action can't be saved; the app opens instead). */
internal object KeptCodec {
    fun encode(list: List<Unread>): String = org.json.JSONArray().apply {
        list.forEach { u ->
            put(
                org.json.JSONObject().put("key", u.key).put("pkg", u.pkg).put("from", u.from)
                    .put("text", u.text).put("time", u.time).put("missed", u.missedCall)
                    .put("voicemail", u.voicemail).put("number", u.number),
            )
        }
    }.toString()

    fun decode(json: String?): List<Unread> = runCatching {
        val a = org.json.JSONArray(json ?: return emptyList())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Unread(
                o.getString("key"), o.getString("pkg"), o.getString("from"), o.optString("text"), o.getLong("time"),
                o.optBoolean("missed"), null, number = o.optString("number").ifBlank { null }, voicemail = o.optBoolean("voicemail"),
            )
        }
    }.getOrDefault(emptyList())
}
