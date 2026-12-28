package app.waynephone.data

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract.PhoneLookup
import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * "Send unknown callers to voicemail" (Setup, Phone page; off at first). Android asks the
 * phone's call screening app about each incoming call from a number that isn't in Contacts;
 * WayneUI becomes that app when family turns the switch on.
 */
object UnknownCallers {
    /**
     * Whether to turn the call away (the caller gets voicemail, as when Wayne taps Decline).
     * Anything unsure lets the call ring: a withheld number (often a doctor or hospital), no
     * Contacts permission, or a failed lookup ([inContacts] null). A number Wayne rang himself lately
     * ([calledLately], e.g. the pharmacy or a doctor's office calling back) isn't a stranger either.
     */
    fun sendToVoicemail(on: Boolean, incoming: Boolean, number: String?, inContacts: Boolean?, calledLately: Boolean = false): Boolean =
        on && incoming && !number.isNullOrBlank() && inContacts == false && !calledLately

    /** How far back a call Wayne made lets that number ring through. */
    const val CALLED_LATELY_MS = 30L * 24 * 60 * 60_000

    /** Whether [number] matches any of [calledOut] (numbers Wayne rang), by their last digits. */
    fun calledBefore(number: String, calledOut: List<String>): Boolean {
        val want = Calls.lastDigits(number) ?: return false
        return calledOut.any { Calls.lastDigits(it) == want }
    }

    /** Numbers Wayne rang in the last [CALLED_LATELY_MS]; empty without call-log permission. */
    fun calledOut(c: Context, now: Long = System.currentTimeMillis()): List<String> {
        if (!Calls.canReadLog(c)) return emptyList()
        return runCatching {
            c.contentResolver.query(
                CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER),
                "${CallLog.Calls.TYPE} = ${CallLog.Calls.OUTGOING_TYPE} AND ${CallLog.Calls.DATE} > ?",
                arrayOf((now - CALLED_LATELY_MS).toString()), null,
            )?.use { cur -> buildList { while (cur.moveToNext()) cur.getString(0)?.let { add(it) } } }
        }.getOrNull().orEmpty()
    }

    /** Whether [number] is in Contacts, or null when that can't be told. */
    fun inContacts(c: Context, number: String): Boolean? {
        if (!Calls.canReadContacts(c)) return null
        return runCatching {
            val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            c.contentResolver.query(uri, arrayOf(PhoneLookup._ID), null, null, null)?.use { it.count > 0 }
        }.getOrNull()
    }

    private fun roles(c: Context) = c.getSystemService(RoleManager::class.java)

    /** WayneUI is the phone's call screening ("Caller ID and spam") app. */
    fun canScreen(c: Context): Boolean =
        runCatching { roles(c).isRoleHeld(RoleManager.ROLE_CALL_SCREENING) }.getOrDefault(false)

    /** Android's "Set WayneUI as your caller ID and spam app?" question. */
    fun askToScreen(c: Context): Intent? =
        runCatching { roles(c).takeIf { it.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) }?.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING) }.getOrNull()
}

/** Turns away calls from numbers not in Contacts while the Setup switch is on; every other call rings as usual. */
class UnknownCallScreen : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val ok = CallResponse.Builder().build()
        val response = runCatching {
            val incoming = details.callDirection == Call.Details.DIRECTION_INCOMING
            val number = details.handle?.schemeSpecificPart
            val on = app.waynephone.Prefs.voicemailUnknown(this)
            val known = if (on && incoming && !number.isNullOrBlank()) UnknownCallers.inContacts(this, number) else null
            val calledLately = known == false && app.waynephone.Prefs.ringCalledLately(this) && UnknownCallers.calledBefore(number.orEmpty(), UnknownCallers.calledOut(this))
            if (UnknownCallers.sendToVoicemail(on, incoming, number, known, calledLately)) {
                ActivityLog.add(this, "message") { "A call from a number not in Contacts was sent to voicemail" }
                CallResponse.Builder()
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    // No missed-call item on home for a stranger; a voicemail they leave still shows there,
                    // and the call stays in Recent (as "Declined").
                    .setSkipNotification(true)
                    .setSkipCallLog(false)
                    .build()
            } else ok
        }.getOrDefault(ok)
        respondToCall(details, response)
    }
}
