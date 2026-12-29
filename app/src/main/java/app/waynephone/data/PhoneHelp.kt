package app.waynephone.data

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.provider.Settings
import app.waynephone.Prefs

/** The things that most often make a phone "stop working", in one snapshot. */
data class PhoneStatus(
    val wifiOn: Boolean,
    val wifiConnected: Boolean,
    /** Some working internet, and over which: "Wi-Fi", "mobile data", or null for none. */
    val internetVia: String?,
    val ringerOn: Boolean,
    /** AudioManager.RINGER_MODE_NORMAL / VIBRATE / SILENT. */
    val ringerMode: Int,
    val mobileDataOn: Boolean,
    val dndOn: Boolean,
    val airplaneOn: Boolean,
    val ringVolume: Int = 0,
    val ringMax: Int = 0,
    /** Notification volume (texts and WhatsApp): separate on One UI, the same as ring on some phones. */
    val messageVolume: Int = 0,
    val messageMax: Int = 0,
    val vpnOn: Boolean = false,
)

/** Below about a third of full. */
internal fun volumeLow(volume: Int, max: Int) = volume * 3 < max

/** Below half: what [PhoneHelp.ringerOn] turns up, so everything [volumeLow] flags, and never downward. */
internal fun volumeNeedsRaise(volume: Int, max: Int) = volume * 2 < max

/** About 3/4 of full. */
internal fun raisedVolume(max: Int) = (max * 3 + 3) / 4

/**
 * With the ringer on Ring, the one line for a volume too quiet to notice, ring first. Nothing
 * during Do Not Disturb, when muted volumes can read 0.
 */
fun PhoneStatus.lowSound(): String? = when {
    ringerMode != AudioManager.RINGER_MODE_NORMAL || dndOn -> null
    volumeLow(ringVolume, ringMax) -> "Ringer volume is low"
    !volumeLow(messageVolume, messageMax) -> null
    messageVolume == 0 -> "Message sound is off"
    else -> "Message sound is low"
}

/** Set to Ring, yet calls or messages would be missed: the Ringer tile says so and a tap turns them up. */
val PhoneStatus.tooQuiet: Boolean
    get() = ringerMode == AudioManager.RINGER_MODE_NORMAL && !dndOn && (!ringerOn || lowSound() != null)

/**
 * Reads phone state and fixes what an app is allowed to fix. Android doesn't let apps flip
 * Wi-Fi, mobile data or airplane mode; with the helper on, it opens the system's switch and
 * taps it ([flip]); without it, the switch just opens for Wayne to tap.
 */
object PhoneHelp {

    fun read(c: Context): PhoneStatus {
        val wifi = c.getSystemService(WifiManager::class.java)
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val onCell = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val audio = c.getSystemService(AudioManager::class.java)
        val nm = c.getSystemService(NotificationManager::class.java)
        val dnd = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        val silent = audio?.ringerMode == AudioManager.RINGER_MODE_SILENT
        if (!silent && Prefs.silencedHere(c)) Prefs.setSilencedHere(c, false)
        return PhoneStatus(
            wifiOn = wifi?.isWifiEnabled == true,
            wifiConnected = onWifi,
            internetVia = when {
                !online -> null
                onWifi -> "Wi-Fi"
                onCell -> "mobile data"
                else -> "the internet"
            },
            ringerOn = audio != null && audio.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                audio.getStreamVolume(AudioManager.STREAM_RING) > 0,
            ringerMode = audio?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL,
            mobileDataOn = Settings.Global.getInt(c.contentResolver, "mobile_data", 1) == 1,
            // Silent from the Ringer tile brings Android's own Do Not Disturb with it, and Ring takes it
            // away again: that's one setting to Wayne, so only the ringer is reported.
            dndOn = dnd != NotificationManager.INTERRUPTION_FILTER_ALL &&
                dnd != NotificationManager.INTERRUPTION_FILTER_UNKNOWN &&
                !(dnd == NotificationManager.INTERRUPTION_FILTER_PRIORITY && silent && Prefs.silencedHere(c)),
            airplaneOn = Settings.Global.getInt(c.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
            ringVolume = audio?.getStreamVolume(AudioManager.STREAM_RING) ?: 0,
            ringMax = audio?.getStreamMaxVolume(AudioManager.STREAM_RING) ?: 0,
            messageVolume = audio?.getStreamVolume(AudioManager.STREAM_NOTIFICATION) ?: 0,
            messageMax = audio?.getStreamMaxVolume(AudioManager.STREAM_NOTIFICATION) ?: 0,
            vpnOn = Vpn.isOn(c),
        )
    }

    fun wifiPanel() = Intent(Settings.Panel.ACTION_WIFI)
    fun internetPanel() = Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
    fun airplaneSettings() = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
    fun volumePanel() = Intent(Settings.Panel.ACTION_VOLUME)

    /**
     * Ringer to normal, and ring and message volume to about 3/4 where below half. False if not allowed.
     * Straight after Silent the volumes can still read 0, and raising from that could turn a loud one
     * down: they're left alone then, for the caller to check once it has settled.
     */
    fun ringerOn(c: Context): Boolean = runCatching {
        val audio = c.getSystemService(AudioManager::class.java) ?: return false
        val wasSilent = audio.ringerMode == AudioManager.RINGER_MODE_SILENT
        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        if (!wasSilent) listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION).forEach { stream ->
            val max = audio.getStreamMaxVolume(stream)
            if (volumeNeedsRaise(audio.getStreamVolume(stream), max)) {
                audio.setStreamVolume(stream, raisedVolume(max), AudioManager.FLAG_SHOW_UI)
            }
        }
        audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }.getOrDefault(false)

    /** Ringer to vibrate. Getting back to Ring is [ringerOn]. */
    fun vibrate(c: Context) {
        runCatching { c.getSystemService(AudioManager::class.java)?.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
    }

    /**
     * Opens the switch for Wi-Fi, mobile data or airplane mode, and has the helper tap it if that's
     * safe ([helperMayFlip]). Reads the phone again: the tile he tapped can be a moment out of date.
     */
    fun flip(c: Context, target: Switchable, open: (Intent) -> Unit) {
        val intent = when (target) {
            Switchable.WIFI -> wifiPanel()
            Switchable.DATA -> internetPanel()
            Switchable.AIRPLANE -> airplaneSettings()
        }
        RestartHelper.expect(target.takeIf { canRestart(c) && read(c).helperMayFlip(it) })
        open(intent)
    }

    /**
     * Ringer to silent. False if it didn't take: Android only allows it with Do Not Disturb access
     * ([canControlDnd]). Getting back to Ring is [ringerOn].
     */
    fun silence(c: Context): Boolean = runCatching {
        if (!canControlDnd(c)) return false
        val audio = c.getSystemService(AudioManager::class.java) ?: return false
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        (audio.ringerMode == AudioManager.RINGER_MODE_SILENT).also { Prefs.setSilencedHere(c, it) }
    }.getOrDefault(false)

    /** Whether family has allowed this app to turn Do Not Disturb off and silence the ringer (granted in Setup). */
    fun canControlDnd(c: Context): Boolean =
        c.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    fun dndAccessSettings() = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)

    /** Android's Do Not Disturb page (One UI: Modes), for turning it off by hand. */
    fun dndSettings() = Intent("android.settings.ZEN_MODE_SETTINGS")

    /** The general sound page, if the Do Not Disturb one won't open. */
    fun soundSettings() = Intent(Settings.ACTION_SOUND_SETTINGS)

    /**
     * Asks Android to turn Do Not Disturb off. False if not allowed. True doesn't mean it's off:
     * on Android 15+ one that the user or a Samsung mode turned on stays on, so check again shortly.
     */
    fun dndOff(c: Context): Boolean = runCatching {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return false
        if (!nm.isNotificationPolicyAccessGranted) return false
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        true
    }.getOrDefault(false)

    /** Turns the flashlight on or off. False if the phone has none or the camera is busy. */
    fun torch(c: Context, on: Boolean): Boolean = runCatching {
        val cam = c.getSystemService(CameraManager::class.java) ?: return false
        val id = cam.cameraIdList.firstOrNull {
            cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return false
        cam.setTorchMode(id, on)
        true
    }.getOrDefault(false)

    /** Whether the restart helper (an accessibility service) is turned on in Android settings. */
    fun canRestart(c: Context): Boolean {
        val on = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        return on.split(':').any { ComponentName.unflattenFromString(it)?.let { cn -> cn.packageName == c.packageName && cn.className == RestartHelper::class.java.name } == true }
    }

    fun accessibilitySettings() = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    /** Opens Android's power menu (Restart / Power off). False if the helper isn't on. */
    fun showPowerMenu(): Boolean = RestartHelper.powerMenu()
}

/** System switches the helper can tap, and words that label each in Settings' panels. */
enum class Switchable(val words: List<String>) {
    WIFI(listOf("wi-fi", "wifi", "wlan")),
    DATA(listOf("mobile data", "cellular data", "data")),
    AIRPLANE(listOf("airplane", "aeroplane", "flight")),
}

/**
 * The helper family turns on in Accessibility. It opens Android's power menu for "Restart", and
 * right after Quick Settings opens a system switch panel it taps that one switch and closes the
 * panel, so Wi-Fi, mobile data and airplane mode are one tap for Wayne. It looks at the screen
 * only for those few seconds, and only for that switch.
 */
class RestartHelper : AccessibilityService() {
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    private val closePanel = Runnable { confirming = false; performGlobalAction(GLOBAL_ACTION_BACK) }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        if (event?.packageName == packageName) return
        if (event?.packageName == WHATSAPP_PKG && System.currentTimeMillis() < waUntil) { tapWhatsApp(); return }
        if (confirming) {
            // Turning mobile data off asks "Turn off mobile data?" first. Back would cancel it
            // (the bug in Adam's 2026-12-04 recording), so tap its confirm button, then close.
            val root = rootInActiveWindow ?: return
            val ok = findConfirm(root) ?: return
            confirming = false
            main.removeCallbacks(closePanel)
            ok.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            main.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 700)
            return
        }
        val target = pending ?: return
        if (System.currentTimeMillis() > pendingUntil) { pending = null; return }
        val root = rootInActiveWindow ?: return
        val node = findSwitch(root, target) ?: return
        pending = null
        var n: android.view.accessibility.AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        (n ?: node).performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
        // Close the panel so Wayne lands back on Quick Settings; a confirm question gets
        // answered first, so wait a little longer for one to show.
        confirming = target == Switchable.DATA
        main.postDelayed(closePanel, if (confirming) 1500L else 700L)
    }

    /** The "Turn off" button of a "Turn off mobile data?" question, if one is showing. */
    private fun findConfirm(root: android.view.accessibility.AccessibilityNodeInfo): android.view.accessibility.AccessibilityNodeInfo? {
        val texts = mutableListOf<String>()
        val buttons = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 30) return
            n.text?.toString()?.lowercase()?.trim()?.let { t ->
                texts += t
                if (t in CONFIRM_WORDS) {
                    var c: android.view.accessibility.AccessibilityNodeInfo? = n
                    while (c != null && !c.isClickable) c = c.parent
                    if (c != null) buttons += c
                }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        val asksAboutData = texts.any { it.contains("data") && (it.contains("turn off") || it.contains("?")) }
        return if (asksAboutData) buttons.firstOrNull() else null
    }

    override fun onInterrupt() = Unit

    /**
     * In the WhatsApp chat WayneUI just opened: tap its voice call button, then the "Call" of a
     * "Start voice call?" question if one shows. Only for a few seconds after Wayne's tap.
     */
    private fun tapWhatsApp() {
        val root = rootInActiveWindow ?: return
        if (root.packageName != WHATSAPP_PKG) return
        val found = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        var asksToCall = false
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 30) return
            val desc = n.contentDescription?.toString()?.lowercase()?.trim()
            val text = n.text?.toString()?.lowercase()?.trim()
            if (!waTapped && desc != null && isWaCallButton(desc)) found += n
            if (waTapped && text != null && "voice call" in text && "?" in text) asksToCall = true
            if (waTapped && text in WA_CONFIRM) found += n
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        if (waTapped && !asksToCall) return
        val node = found.firstOrNull() ?: return
        var c: android.view.accessibility.AccessibilityNodeInfo? = node
        while (c != null && !c.isClickable) c = c.parent
        if (c?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) != true) return
        if (waTapped) waUntil = 0L
        else { waTapped = true; waUntil = System.currentTimeMillis() + 3_000 }
    }

    /** The checkable switch whose row mentions [t]; or the only switch on a Wi-Fi panel. */
    private fun findSwitch(root: android.view.accessibility.AccessibilityNodeInfo, t: Switchable): android.view.accessibility.AccessibilityNodeInfo? {
        val switches = mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 30) return
            if (n.isCheckable && n.isEnabled) switches += n
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        fun label(n: android.view.accessibility.AccessibilityNodeInfo): String {
            val parts = mutableListOf<CharSequence?>(n.text, n.contentDescription)
            var p = n.parent
            repeat(2) {
                p?.let { row -> for (i in 0 until row.childCount) row.getChild(i)?.let { parts += it.text; parts += it.contentDescription } }
                p = p?.parent
            }
            return parts.filterNotNull().joinToString(" ").lowercase()
        }
        // Prefer the more specific words first ("mobile data" before "data").
        t.words.forEach { w -> switches.firstOrNull { label(it).contains(w) }?.let { return it } }
        return if (t == Switchable.WIFI && switches.size == 1) switches.first() else null
    }

    companion object {
        private var instance: RestartHelper? = null
        @Volatile private var pending: Switchable? = null
        @Volatile private var pendingUntil = 0L
        @Volatile private var confirming = false
        private val CONFIRM_WORDS = setOf("turn off", "ok", "turn off data", "turn off mobile data")

        private const val WHATSAPP_PKG = "com.whatsapp"
        /** WhatsApp's chat-screen call button, by its spoken label (varies by version). */
        private val WA_CALL_BUTTONS = setOf("voice call", "audio call", "call", "phone call")
        /** "Voice call", "Audio call", "Call", or a longer label with those words; never the video call button. */
        internal fun isWaCallButton(desc: String): Boolean =
            "video" !in desc && (desc in WA_CALL_BUTTONS || "voice call" in desc || "audio call" in desc)
        private val WA_CONFIRM = setOf("call", "voice call", "start call")
        @Volatile private var waUntil = 0L
        @Volatile private var waTapped = false

        /** Whether the helper is on, so it can start a WhatsApp call by itself. */
        val isOn get() = instance != null

        /** Tap the voice call button in the WhatsApp chat that opens within a few seconds. */
        fun expectWhatsAppCall() {
            if (instance == null) return
            waTapped = false
            waUntil = System.currentTimeMillis() + 8_000
        }

        fun powerMenu(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) == true

        /** Tap [t]'s switch in the next system panel that opens within a few seconds; null taps nothing. */
        fun expect(t: Switchable?) {
            if (instance == null) return
            pending = t
            pendingUntil = System.currentTimeMillis() + 6_000
        }
    }
}

/**
 * Whether the helper may tap [t]'s switch for Wayne. It turns mobile data on and airplane mode off, never
 * the other way: one stray tap would stop his calls and texts.
 */
internal fun PhoneStatus.helperMayFlip(t: Switchable): Boolean = when (t) {
    Switchable.WIFI -> true
    Switchable.DATA -> !mobileDataOn
    Switchable.AIRPLANE -> airplaneOn
}

/** The settings family expects; any that differ show as an alert on the home screen. */
enum class Watch(val label: String) {
    RINGER("Ringer on Ring"),
    WIFI("Wi-Fi on"),
    DATA("Mobile data on"),
    AIRPLANE("Airplane mode off"),
    DND("Do Not Disturb off"),
    /** Notification access, calls and calendar permissions (see [Needs]). */
    PERMISSIONS("WayneUI's permissions on"),
}

/** Watch entries that existed before family could choose new ones; newer ones start on. */
internal val ORIGINAL_WATCH = setOf(Watch.RINGER, Watch.WIFI, Watch.DATA, Watch.AIRPLANE)

/** One plain line per watched setting that isn't as expected, most serious first. */
fun PhoneStatus.alerts(watch: Set<Watch>): List<String> = buildList {
    if (Watch.AIRPLANE in watch && airplaneOn) add("Airplane mode is on")
    // Silences calls and texts even with the ringer on Ring, so the ringer alert can't catch it.
    if (Watch.DND in watch && dndOn) add("Do Not Disturb is on")
    if (Watch.RINGER in watch) {
        if (!ringerOn) add(
            when (ringerMode) {
                AudioManager.RINGER_MODE_VIBRATE -> "Ringer is on vibrate"
                AudioManager.RINGER_MODE_SILENT -> "Ringer is off"
                else -> "Ringer volume is all the way down"
            },
        ) else lowSound()?.let { add(it) }
    }
    // In airplane mode these are off too; one line for that is enough.
    if (!airplaneOn) {
        if (Watch.WIFI in watch && !wifiOn) add("Wi-Fi is off")
        if (Watch.DATA in watch && !mobileDataOn) add("Mobile data is off")
    }
}
