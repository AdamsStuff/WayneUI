package app.waynephone

import android.content.Context

/** Everything set on the phone in Setup. Stored on the phone only. */
object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("wayne", Context.MODE_PRIVATE)

    /** For [Backup]. */
    internal fun all(c: Context): Map<String, *> = p(c).all

    /** Removes [keys], then puts [values] in. */
    internal fun replace(c: Context, keys: Set<String>, values: Map<String, Any>) {
        val e = p(c).edit()
        keys.forEach { e.remove(it) }
        values.forEach { (k, v) ->
            when (v) {
                is String -> e.putString(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Float -> e.putFloat(k, v)
                is Set<*> -> e.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
        }
        e.commit()
    }

    fun tiles(c: Context): List<Tile> {
        var tiles = TileCodec.decode(p(c).getString("tiles", null)) ?: Defaults.tiles(c).also { saveTiles(c, it) }
        if (!p(c).getBoolean("phonePage", false)) {
            // Once: the Phone tile now opens the Phone page instead of the dialer.
            tiles = Defaults.usePhonePage(tiles) { Defaults.isDialer(c, it) }
            saveTiles(c, tiles)
            p(c).edit().putBoolean("phonePage", true).apply()
        }
        if (p(c).getBoolean("qsTileAdded", false)) return tiles
        // Once: give home a Quick Settings tile, in an unused (not set up) tile's place, else on top.
        val withQs = Defaults.addQuickSettings(tiles)
        saveTiles(c, withQs)
        p(c).edit().putBoolean("qsTileAdded", true).apply()
        return withQs
    }

    fun saveTiles(c: Context, tiles: List<Tile>) {
        p(c).edit().putString("tiles", TileCodec.encode(tiles)).apply()
    }

    /** People on the Phone page, in order (at most [app.waynephone.data.Calls.MAX_FAVORITES]). */
    fun favorites(c: Context): List<app.waynephone.data.Favorite> =
        app.waynephone.data.Calls.decode(p(c).getString("favorites", null))

    fun saveFavorites(c: Context, favs: List<app.waynephone.data.Favorite>) {
        p(c).edit().putString("favorites", app.waynephone.data.Calls.encode(favs)).apply()
    }

    /** Missed calls up to this time (ms) have been seen in the phone's own app. */
    fun missedSeen(c: Context): Long = p(c).getLong("missedSeen", 0L)
    fun setMissedSeen(c: Context, at: Long) {
        p(c).edit().putLong("missedSeen", at).apply()
    }

    /** Callers dealt with one at a time (seen on the Phone page, opened or called back) since [missedSeen]: caller to time. */
    fun missedSeenFrom(c: Context): Map<String, Long> =
        app.waynephone.data.Calls.decodeSeen(p(c).getStringSet("missedSeenFrom", null).orEmpty())

    /** [u]'s caller has been dealt with, for calls up to [at]. */
    fun setMissedSeenFrom(c: Context, u: app.waynephone.data.Unread, at: Long = System.currentTimeMillis()) {
        val who = app.waynephone.data.Calls.callerKey(u)
        val before = missedSeenFrom(c).filterValues { it > missedSeen(c) }
        val seen = before + (who to maxOf(at, before[who] ?: 0L))
        p(c).edit().putStringSet("missedSeenFrom", app.waynephone.data.Calls.encodeSeen(seen)).apply()
    }

    /** Apps whose notifications show as "new" on the home screen. */
    fun unreadApps(c: Context): Set<String> =
        p(c).getStringSet("unreadApps", null)?.toSet() ?: Defaults.unreadApps(c).also { saveUnreadApps(c, it) }

    /**
     * [tiles] and [unreadApps] for the activity log's own thread: they only read. The usual ones save the
     * first-run choices when there are none yet, which from there could land on top of a choice just made.
     */
    internal fun peekTiles(c: Context): List<Tile> = TileCodec.decode(p(c).getString("tiles", null)).orEmpty()
    internal fun peekUnreadApps(c: Context): Set<String> = p(c).getStringSet("unreadApps", null)?.toSet() ?: Defaults.unreadApps(c)

    fun saveUnreadApps(c: Context, apps: Set<String>) {
        p(c).edit().putStringSet("unreadApps", apps).apply()
    }

    /** Always on now (the switch was removed from Setup). */
    fun showCalendar(c: Context): Boolean = true
    fun setShowCalendar(c: Context, on: Boolean) {
        p(c).edit().putBoolean("showCalendar", on).apply()
    }

    /** The town for the weather, or null to hide it. */
    fun place(c: Context): app.waynephone.data.Place? {
        val name = p(c).getString("placeName", null) ?: return null
        return app.waynephone.data.Place(
            name,
            p(c).getFloat("placeLat", 0f).toDouble(),
            p(c).getFloat("placeLon", 0f).toDouble(),
        )
    }

    fun setPlace(c: Context, place: app.waynephone.data.Place?) {
        val e = p(c).edit()
        if (place == null) e.remove("placeName").remove("placeLat").remove("placeLon")
        else e.putString("placeName", place.name).putFloat("placeLat", place.lat.toFloat()).putFloat("placeLon", place.lon.toFloat())
        e.apply()
    }


    /** Calls from numbers not in Contacts go to voicemail (see [app.waynephone.data.UnknownCallers]). Off at first. */
    fun voicemailUnknown(c: Context): Boolean = p(c).getBoolean("voicemailUnknown", false)
    fun setVoicemailUnknown(c: Context, on: Boolean) {
        p(c).edit().putBoolean("voicemailUnknown", on).apply()
    }

    /** With [voicemailUnknown] on, numbers Wayne called in the last 30 days still ring. On at first. */
    fun ringCalledLately(c: Context): Boolean = p(c).getBoolean("ringCalledLately", true)
    fun setRingCalledLately(c: Context, on: Boolean) {
        p(c).edit().putBoolean("ringCalledLately", on).apply()
    }

    /** Weather for wherever the phone is, instead of the town in [place]. */
    fun weatherHere(c: Context): Boolean = p(c).getBoolean("weatherHere", false)
    fun setWeatherHere(c: Context, on: Boolean) {
        p(c).edit().putBoolean("weatherHere", on).apply()
    }

    /** The app that tapping the weather opens, or null to leave the weather as plain text. */
    fun weatherApp(c: Context): String? = p(c).getString("weatherApp", null)
    fun setWeatherApp(c: Context, pkg: String?) {
        p(c).edit().apply { if (pkg == null) remove("weatherApp") else putString("weatherApp", pkg) }.apply()
    }

    /** The app for the VPN row on Quick Settings: "" for no row, null until family chooses (see [app.waynephone.data.Vpn]). */
    fun vpnApp(c: Context): String? = p(c).getString("vpnApp", null)
    fun setVpnApp(c: Context, pkg: String?) {
        p(c).edit().apply { if (pkg == null) remove("vpnApp") else putString("vpnApp", pkg) }.apply()
    }

    /**
     * Settings that raise a home-screen alert when they aren't as expected. All on at first, and
     * entries added in an update start on too (family saw only the older ones when choosing).
     */
    fun watch(c: Context): Set<app.waynephone.data.Watch> {
        val all = app.waynephone.data.Watch.entries
        val saved = p(c).getStringSet("watch", null) ?: return all.toSet()
        val known = p(c).getStringSet("watchKnown", null)
            ?.mapNotNull { n -> all.firstOrNull { it.name == n } }?.toSet()
            ?: app.waynephone.data.ORIGINAL_WATCH
        return all.filter { it.name in saved || it !in known }.toSet()
    }

    fun setWatch(c: Context, w: Set<app.waynephone.data.Watch>) {
        p(c).edit()
            .putStringSet("watch", w.map { it.name }.toSet())
            .putStringSet("watchKnown", app.waynephone.data.Watch.entries.map { it.name }.toSet())
            .apply()
    }

    /** The Ringer tile set the phone to Silent, which makes Android turn Do Not Disturb on too (see PhoneHelp.read). */
    fun silencedHere(c: Context): Boolean = p(c).getBoolean("silencedHere", false)
    fun setSilencedHere(c: Context, on: Boolean) {
        p(c).edit().putBoolean("silencedHere", on).apply()
    }

    /** Whether the first-open permission requests have run. */
    fun askedPermissions(c: Context): Boolean = p(c).getBoolean("askedPermissions", false)
    fun setAskedPermissions(c: Context) {
        p(c).edit().putBoolean("askedPermissions", true).apply()
    }

    /** The look picked in Setup (a [app.waynephone.ui.Theme] name). */
    fun theme(c: Context): app.waynephone.ui.Theme = app.waynephone.ui.Theme.from(p(c).getString("theme", null))
    fun setTheme(c: Context, t: app.waynephone.ui.Theme) {
        p(c).edit().putString("theme", t.name).apply()
    }

    /** How many apps a page of All Apps shows. */
    fun appGrid(c: Context): AppGrid = AppGrid.from(p(c).getString("appGrid", null))
    fun setAppGrid(c: Context, g: AppGrid) {
        p(c).edit().putString("appGrid", g.name).apply()
    }
}
