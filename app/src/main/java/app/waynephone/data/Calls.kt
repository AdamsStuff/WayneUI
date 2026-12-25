package app.waynephone.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import android.telephony.ServiceState
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.provider.ContactsContract.CommonDataKinds.Phone as P
import app.waynephone.AppLauncher
import app.waynephone.TimeText
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A person on the Phone page's "Tap a name to call" grid. Chosen by family in Setup. */
data class Favorite(val name: String, val number: String)

/** Someone in the phone's contacts, with the number to ring (their default one, else the first). */
data class Contact(val name: String, val number: String)

/** One line of "Recent calls". */
data class RecentCall(val name: String, val number: String, val type: Int, val time: Long) {
    val missed get() = type == CallLog.Calls.MISSED_TYPE
}

object Calls {
    /** The Phone page fits this many favorites, two across, without scrolling. */
    const val MAX_FAVORITES = 6
    /** How many calls the Recent tab can page through. */
    const val RECENT_COUNT = 30

    fun encode(favs: List<Favorite>): String = JSONArray().apply {
        favs.forEach { put(JSONObject().put("name", it.name).put("number", it.number)) }
    }.toString()

    fun decode(json: String?): List<Favorite> {
        if (json.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            runCatching { arr.getJSONObject(i).let { Favorite(it.getString("name"), it.getString("number")) } }.getOrNull()
        }.take(MAX_FAVORITES)
    }

    fun canReadLog(c: Context) = c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
    fun canReadContacts(c: Context) = c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
    fun canCall(c: Context) = c.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** The last few calls, one per number, newest first. Empty without call-log permission. */
    fun recent(c: Context, count: Int = RECENT_COUNT): List<RecentCall> {
        if (!canReadLog(c)) return emptyList()
        val out = mutableListOf<RecentCall>()
        runCatching {
            c.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE),
                null, null, CallLog.Calls.DATE + " DESC",
            )?.use { cur ->
                val seen = mutableSetOf<String>()
                while (cur.moveToNext() && out.size < count) {
                    val number = cur.getString(1).orEmpty()
                    val type = cur.getInt(2)
                    if (number.isBlank() || type == CallLog.Calls.BLOCKED_TYPE) continue
                    if (!seen.add(PhoneNumberUtils.normalizeNumber(number))) continue
                    val name = cur.getString(0)?.takeIf { it.isNotBlank() }
                        ?: PhoneNumberUtils.formatNumber(number, Locale.getDefault().country) ?: number
                    out += RecentCall(name, number, type, cur.getLong(3))
                }
            }
        }
        return out
    }

    /**
     * Missed calls the phone still marks as new (not yet seen in the call log), after [since]
     * and not [seen] (see [unseen]).
     * Backs up the notification listener, which doesn't see every phone app's missed-call
     * notification (Samsung's can arrive as a bare group summary, or from another package).
     */
    fun newMissed(c: Context, since: Long, dialerPkg: String, seen: Map<String, Long>): List<Unread> {
        if (!canReadLog(c)) return emptyList()
        val out = mutableListOf<Unread>()
        runCatching {
            c.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls._ID, CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.NEW} = 1 AND ${CallLog.Calls.DATE} > ?",
                arrayOf(CallLog.Calls.MISSED_TYPE.toString(), since.toString()),
                CallLog.Calls.DATE + " DESC",
            )?.use { cur ->
                while (cur.moveToNext() && out.size < 20) {
                    val number = cur.getString(2).orEmpty()
                    val name = cur.getString(1)?.takeIf { it.isNotBlank() }
                        ?: PhoneNumberUtils.formatNumber(number, Locale.getDefault().country)?.takeIf { it.isNotBlank() }
                        ?: number.ifBlank { "Unknown caller" }
                    val u = Unread("calllog|" + cur.getLong(0), dialerPkg, name, "", cur.getLong(3), missedCall = true, open = null, number = number.ifBlank { null })
                    // Left out here, so calls already seen don't use up the places of older ones that weren't.
                    if (unseen(listOf(u), seen).isNotEmpty()) out += u
                }
            }
        }
        return out
    }

    /** Who a missed call is from, for telling callers apart: the number when known, else the name. */
    fun callerKey(u: Unread): String = lastDigits(u.number) ?: u.number?.takeIf { it.isNotBlank() } ?: u.from.lowercase()

    fun encodeSeen(m: Map<String, Long>): Set<String> = m.map { (who, at) -> "$at|$who" }.toSet()
    fun decodeSeen(s: Set<String>): Map<String, Long> = s.mapNotNull { e ->
        e.substringBefore('|').toLongOrNull()?.let { e.substringAfter('|') to it }
    }.toMap()

    /** [missed] without the callers already dealt with; a newer call from one of them still shows. */
    fun unseen(missed: List<Unread>, seen: Map<String, Long>): List<Unread> =
        // By name too: the notification he tapped may have had no number, while the call log does.
        missed.filter { it.time > maxOf(seen[callerKey(it)] ?: 0L, seen[it.from.lowercase()] ?: 0L) }

    /** A notification can be timed at the end of the ringing, the call log's row at the start. */
    private const val RINGING_MS = 60_000L

    /**
     * The [missed] calls that [rows] of the Recent tab show. A row stands for all of that caller's calls
     * up to its time, whatever the newest one was; a call that came in after the rows were read isn't there yet.
     */
    fun shownIn(rows: List<RecentCall>, missed: List<Unread>): List<Unread> = missed.filter { u ->
        rows.any { r ->
            val slack = if (r.missed && !u.key.startsWith("calllog|")) RINGING_MS else 0L
            u.time <= r.time + slack && isFrom(u, r.number, r.name)
        }
    }

    /** The newest of [missed] that came from [number]. */
    fun missedFrom(missed: List<Unread>, number: String): Unread? =
        missed.filter { isFrom(it, number, null) }.maxByOrNull { it.time }

    /** By number when the missed call has one (a notification may put it where the name goes), else by [name]. */
    private fun isFrom(u: Unread, number: String, name: String?): Boolean {
        val from = u.number ?: u.from.takeIf { it.none(Char::isLetter) && lastDigits(it) != null }
        return if (from == null) u.from.equals(name, true)
        else from == number || lastDigits(from).let { it != null && it == lastDigits(number) }
    }

    /** Whether missed call [u] still needs Wayne: not seen on the Phone page, opened or called back since. */
    fun waiting(u: Unread, missedSeen: Long, seen: Map<String, Long>): Boolean =
        u.time > missedSeen && unseen(listOf(u), seen).isNotEmpty()

    /** Adds call-log missed calls that no missed-call notification already shows. */
    fun mergeMissed(fromNotifications: List<Unread>, fromLog: List<Unread>): List<Unread> {
        val shown = fromNotifications.filter { it.missedCall }
        val names = shown.map { it.from.lowercase() }.toSet()
        val numbers = shown.mapNotNull { it.number?.filter(Char::isDigit)?.takeLast(10) }.toSet()
        val extra = fromLog.filter { u ->
            u.from.lowercase() !in names && (u.number?.filter(Char::isDigit)?.takeLast(10) ?: "") !in numbers
        }
        return (fromNotifications + extra).sortedByDescending { it.time }
    }

    /** "Missed call, 10:42 AM", "Called you, yesterday", "You called, Tuesday". */
    fun describe(type: Int, time: Long, now: Long, zone: ZoneId): String {
        val what = when (type) {
            CallLog.Calls.MISSED_TYPE -> "Missed call"
            CallLog.Calls.OUTGOING_TYPE -> "You called"
            CallLog.Calls.REJECTED_TYPE -> "Declined"
            CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail"
            else -> "Called you"
        }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(day, today)
        val `when` = when {
            days <= 0L -> TimeText.time(time, zone)
            days == 1L -> "yesterday"
            days < 7 -> DateTimeFormatter.ofPattern("EEEE", Locale.US).format(day)
            else -> DateTimeFormatter.ofPattern("MMM d", Locale.US).format(day)
        }
        return "$what, $`when`"
    }

    /**
     * Rings [number] straight away when allowed (Wayne already said yes), else opens the keypad with it filled in.
     * With [whatsApp] (Wayne picked "WhatsApp call"), a WhatsApp call instead, if that still works.
     * False if nothing would open.
     */
    fun call(c: Context, number: String, whatsApp: Boolean = false): Boolean {
        if (whatsApp) whatsAppCall(c, number)?.let { if (startWhatsAppCall(c, it)) return true }
        val uri = Uri.parse("tel:" + Uri.encode(number))
        if (canCall(c) && AppLauncher.start(c, Intent(Intent.ACTION_CALL, uri))) return true
        return AppLauncher.start(c, Intent(Intent.ACTION_DIAL, uri))
    }

    /** Whether the phone is on its network, as last reported to [watchService]. Not in airplane mode; the signal bars can be out of date. */
    @Volatile private var inService = true

    private object ServiceWatch : TelephonyCallback(), TelephonyCallback.ServiceStateListener {
        override fun onServiceStateChanged(s: ServiceState) { inService = s.state == ServiceState.STATE_IN_SERVICE }
    }

    /** Keeps [inService] up to date (needs no permission). Android reports the current state straight away. */
    fun watchService(c: Context, on: Boolean) {
        val phone = c.getSystemService(TelephonyManager::class.java) ?: return
        runCatching {
            if (on) phone.registerTelephonyCallback(c.mainExecutor, ServiceWatch) else phone.unregisterTelephonyCallback(ServiceWatch)
        }
    }

    /**
     * Whether calling [u] back can get through right now. If not, the caller stays on home.
     */
    fun canGoOut(c: Context, u: Unread, whatsApp: Boolean = false): Boolean {
        // WhatsApp, and apps that ring back with no number, call over the internet.
        if (whatsApp || u.number == null && !app.waynephone.Defaults.isDialer(c, u.pkg)) return c.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null
        return inService
    }

    const val WHATSAPP = "com.whatsapp"
    /** The "Voice call" row WhatsApp adds to each of its contacts in the address book. */
    private const val WA_VOICE = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call"

    /**
     * The intent that starts a WhatsApp voice call to [number], when that number is on WhatsApp in the
     * contacts (then "Call …?" offers both). Null means phone calls only.
     * Not an official WhatsApp feature, so any failure just falls back to the phone.
     */
    fun whatsAppCall(c: Context, number: String): Intent? {
        if (number.isBlank() || !canReadContacts(c)) return null
        val want = lastDigits(number) ?: return null
        return runCatching {
            c.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DATA1),
                "${ContactsContract.Data.MIMETYPE} = ?", arrayOf(WA_VOICE), null,
            )?.use { cur ->
                while (cur.moveToNext()) {
                    // DATA1 is the WhatsApp id, e.g. "15551234567@s.whatsapp.net".
                    if (lastDigits(cur.getString(1)?.substringBefore('@')) == want) {
                        return@runCatching Intent(Intent.ACTION_VIEW)
                            .setDataAndType(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, cur.getLong(0)), WA_VOICE)
                            .setPackage(WHATSAPP)
                    }
                }
                null
            }
        }.getOrNull()
    }

    /**
     * Starts it the way the Contacts app does: from our own activity, without NEW_TASK. With NEW_TASK
     * Android just brings WhatsApp's open task to the front and the call screen never starts.
     */
    private fun startWhatsAppCall(c: Context, intent: Intent): Boolean = runCatching {
        if (c is android.app.Activity) c.startActivity(intent) else c.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    /** The last 10 digits, enough to match "+1 (555) 123-4567" with "5551234567"; null if too short to trust. */
    fun lastDigits(number: String?): String? =
        number?.filter(Char::isDigit)?.takeLast(10)?.takeIf { it.length >= 7 }

    fun openKeypad(c: Context) = AppLauncher.start(c, Intent(Intent.ACTION_DIAL))

    /** Contacts with a phone number, one entry per person, sorted by name. Empty without permission. */
    fun contacts(c: Context): List<Contact> {
        if (!canReadContacts(c)) return emptyList()

        val all = mutableListOf<Pair<Contact, Int>>()
        runCatching {
            c.contentResolver.query(
                P.CONTENT_URI, arrayOf(P.TYPE, P.DISPLAY_NAME, P.NUMBER, P.IS_SUPER_PRIMARY),
                null, null, null,
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val number = cur.getString(2)?.takeIf { it.isNotBlank() } ?: continue
                    val rank = when { cur.getInt(3) != 0 -> 0; cur.getInt(0) == P.TYPE_MOBILE -> 1; else -> 2 }
                    all += Contact(cur.getString(1)?.takeIf { it.isNotBlank() } ?: number, number) to rank
                }
            }
        }
        return sortContacts(onePerName(all))
    }

    /**
     * One row per name, with the lowest-ranked number (default, then mobile, then any). By name, as the same
     * person is often saved twice (phone and Google, say) and Wayne couldn't tell the two rows apart.
     */
    fun onePerName(all: List<Pair<Contact, Int>>): List<Contact> =
        all.groupBy { it.first.name.trim().lowercase() }.values.map { same -> same.minBy { it.second }.first }

    /**
     * The number for a missed call kept from before a restart, when its notification only had a name:
     * the one that called, from the call log, else that person's in the contacts.
     */
    fun numberOf(c: Context, u: Unread): String? {
        if (lastDigits(u.from) != null && u.from.none(Char::isLetter)) return u.from
        val logged = if (!canReadLog(c) || !app.waynephone.Defaults.isDialer(c, u.pkg)) null else runCatching {
            c.contentResolver.query(
                CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER),
                "${CallLog.Calls.CACHED_NAME} = ? AND ${CallLog.Calls.TYPE} = ${CallLog.Calls.MISSED_TYPE}", arrayOf(u.from),
                "${CallLog.Calls.DATE} DESC",
            )?.use { cur -> if (cur.moveToFirst()) cur.getString(0)?.takeIf { it.isNotBlank() } else null }
        }.getOrNull()
        return logged ?: contacts(c).firstOrNull { it.name.equals(u.from, true) }?.number
    }

    fun sortContacts(list: List<Contact>) = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    /** The letter a name is filed under on the Contacts tab: A to Z, else '#'. */
    fun letterOf(name: String): Char {
        val ch = name.trim().firstOrNull()?.uppercaseChar() ?: return '#'
        val plain = java.text.Normalizer.normalize(ch.toString(), java.text.Normalizer.Form.NFD).first()
        return if (plain in 'A'..'Z') plain else '#'
    }

    /** For Setup's "Add favorite": the contacts app's phone-number picker. */
    fun pickIntent() = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

    /** Reads the picked number (the picker grants access to just that row). */
    fun picked(c: Context, uri: Uri): Favorite? = runCatching {
        c.contentResolver.query(
            uri,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { cur -> if (cur.moveToFirst()) Favorite(cur.getString(0).orEmpty().ifBlank { cur.getString(1) }, cur.getString(1)) else null }
    }.getOrNull()
}
