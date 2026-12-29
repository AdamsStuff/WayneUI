package app.waynephone.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.waynephone.AppLauncher
import app.waynephone.Prefs

/**
 * The VPN row on Quick Settings. Android doesn't let one app switch another's VPN, but Tailscale takes
 * requests from other apps, so that one is a real on/off switch. Any other VPN app just opens.
 */
object Vpn {
    const val TAILSCALE = "com.tailscale.ipn"

    /** Whether any VPN is connected, whichever app it's from. */
    @Suppress("DEPRECATION") // Listing networks is still the only way to ask without a callback.
    fun isOn(c: Context): Boolean = runCatching {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
    }.getOrDefault(false)

    /** The app the VPN row is for, or null for no row. */
    fun app(c: Context): String? =
        pick(Prefs.vpnApp(c), added(c))?.takeIf { AppLauncher.isInstalled(c, it) }

    /** [saved] is family's choice: an app, "" for no row, or null while they haven't chosen. */
    internal fun pick(saved: String?, added: List<String>): String? = when {
        saved != null -> saved.ifEmpty { null }
        TAILSCALE in added -> TAILSCALE
        else -> added.singleOrNull()
    }

    /** VPN apps someone put on the phone. Ones that came with it (Samsung's Secure Wi-Fi) don't count. */
    private fun added(c: Context): List<String> = runCatching {
        c.packageManager.queryIntentServices(Intent("android.net.VpnService"), 0)
            .filter { it.serviceInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0 }
            .map { it.serviceInfo.packageName }.distinct()
    }.getOrDefault(emptyList())

    fun canSwitch(pkg: String) = pkg == TAILSCALE

    /**
     * Asks Tailscale to connect or disconnect; it takes a second or two. True only means it was asked.
     * Newer versions take it as an invisible page, which also works when Tailscale isn't running;
     * older ones only as a broadcast.
     */
    fun switch(c: Context, on: Boolean): Boolean {
        val action = "$TAILSCALE.${if (on) "CONNECT_VPN" else "DISCONNECT_VPN"}"
        if (AppLauncher.start(c, Intent(action).setComponent(ComponentName(TAILSCALE, "$TAILSCALE.AutomationActivity")))) return true
        return runCatching {
            c.sendBroadcast(Intent(action).setComponent(ComponentName(TAILSCALE, "$TAILSCALE.IPNReceiver")))
        }.isSuccess
    }
}
