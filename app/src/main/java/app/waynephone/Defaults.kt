package app.waynephone

import android.content.Context
import android.provider.Telephony
import android.telecom.TelecomManager

/** The first-run tiles, based on what's installed. Everything here can be changed in Setup. */
object Defaults {
    const val WHATSAPP = "com.whatsapp"
    const val MESSENGER = "com.facebook.orca"
    private const val SAMSUNG_DIALER = "com.samsung.android.dialer"
    private const val SAMSUNG_MESSAGES = "com.samsung.android.messaging"
    private const val GOOGLE_DIALER = "com.google.android.dialer"
    private const val GOOGLE_MESSAGES = "com.google.android.apps.messaging"
    /** Android's own phone service: posts the carrier's "new voicemail" notice on many phones. */
    const val PHONE_SERVICE = "com.android.phone"

    fun dialer(c: Context): String =
        c.getSystemService(TelecomManager::class.java)?.defaultDialerPackage ?: SAMSUNG_DIALER

    fun sms(c: Context): String = Telephony.Sms.getDefaultSmsPackage(c) ?: SAMSUNG_MESSAGES

    /** Packages that count as texts or calls (for friendly names and missed-call handling). */
    fun isDialer(c: Context, pkg: String) = pkg == dialer(c) || pkg == SAMSUNG_DIALER || pkg == GOOGLE_DIALER
    fun isSms(c: Context, pkg: String) = pkg == sms(c) || pkg == SAMSUNG_MESSAGES || pkg == GOOGLE_MESSAGES

    /**
     * Settings and Apps on top, Phone and Messaging below, so a new phone works without any setup.
     * Family can change them in Setup.
     */
    fun tiles(c: Context): List<Tile> {
        val messaging = listOf(WHATSAPP, sms(c), MESSENGER).filter { AppLauncher.isInstalled(c, it) }
            .ifEmpty { listOf(sms(c)) }
        return tiles(dialer(c), messaging)
    }

    fun tiles(dialer: String, messaging: List<String>): List<Tile> = listOf(
        quickSettingsTile(),
        Tile("apps", "Apps", TileKind.FOLDER, listOf(AppLauncher.ALL_APPS), TileIcon.APPS, TileColor.PURPLE),
        Tile("phone", "Phone", TileKind.PHONE, listOf(dialer), TileIcon.PHONE, TileColor.GREEN),
        Tile("messaging", "Messaging", TileKind.FOLDER, messaging, TileIcon.CHAT, TileColor.BLUE),
    )

    fun quickSettingsTile() = Tile("quick-settings", "Settings", TileKind.SETTINGS, emptyList(), TileIcon.SETTINGS, TileColor.ORANGE)

    /** Adds a Quick Settings tile where an unused tile is, else first. No change if one exists. */
    fun addQuickSettings(tiles: List<Tile>): List<Tile> {
        if (tiles.any { it.kind == TileKind.SETTINGS }) return tiles
        val empty = tiles.indexOfFirst { it.packages.isEmpty() }
        return if (empty >= 0) tiles.toMutableList().apply { set(empty, quickSettingsTile()) }
        else listOf(quickSettingsTile()) + tiles
    }

    /** Turns an old "opens the dialer" tile into the Phone page. Other tiles are left alone. */
    fun usePhonePage(tiles: List<Tile>, isDialer: (String) -> Boolean): List<Tile> = tiles.map { t ->
        if (t.kind == TileKind.APP && t.packages.size == 1 && isDialer(t.packages[0])) t.copy(kind = TileKind.PHONE) else t
    }

    fun unreadApps(c: Context): Set<String> = setOf(
        WHATSAPP, MESSENGER, sms(c), dialer(c), SAMSUNG_DIALER, SAMSUNG_MESSAGES, GOOGLE_DIALER, GOOGLE_MESSAGES,
    )
}
