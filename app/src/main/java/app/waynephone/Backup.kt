package app.waynephone

import android.content.Context
import app.waynephone.data.AlarmMath
import app.waynephone.data.AlarmStore
import org.json.JSONArray
import org.json.JSONObject

/** The whole setup (tiles, people to call, choices, alarms) as one file, for a reset or a new phone. */
object Backup {
    /** What's saved, with the only type each may have: a wrong one from a damaged file would crash home on every start. */
    private val KEYS: Map<String, (JSONObject, String) -> Any> = mapOf(
        "tiles" to { o, k -> o.getString(k).also { require(!TileCodec.decode(it).isNullOrEmpty()) } },
        "favorites" to JSONObject::getString,
        "phonePage" to JSONObject::getBoolean,
        "qsTileAdded" to JSONObject::getBoolean,
        "unreadApps" to ::strings,
        "showCalendar" to JSONObject::getBoolean,
        "placeName" to JSONObject::getString,
        "placeLat" to { o, k -> o.getDouble(k).toFloat() },
        "placeLon" to { o, k -> o.getDouble(k).toFloat() },
        "whatsAppOnWifi" to JSONObject::getBoolean,
        "voicemailUnknown" to JSONObject::getBoolean,
        "weatherHere" to JSONObject::getBoolean,
        "maxAgeHours" to JSONObject::getInt,
        "weatherApp" to JSONObject::getString,
        "watch" to ::strings,
        "watchKnown" to ::strings,
        "theme" to JSONObject::getString,
    )

    private fun strings(o: JSONObject, k: String): Set<String> =
        o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }

    internal fun encode(settings: Map<String, *>, alarms: String): String {
        val s = JSONObject()
        settings.filterKeys { it in KEYS }.forEach { (k, v) -> s.put(k, if (v is Set<*>) JSONArray(v) else v) }
        return JSONObject().put("app", "WayneUI").put("settings", s).put("alarms", alarms).toString(2)
    }

    /** The settings and alarms in a saved file, or null when it isn't one (or is damaged): then nothing is changed. */
    internal fun decode(text: String): Pair<Map<String, Any>, String>? = runCatching {
        val o = JSONObject(text)
        require(o.getString("app") == "WayneUI")
        val s = o.getJSONObject("settings")
        require(s.has("tiles"))
        val alarms = o.getString("alarms")
        require(AlarmMath.decode(alarms).size == alarms.lines().count { it.isNotBlank() })
        KEYS.filterKeys { s.has(it) }.mapValues { (k, read) -> read(s, k) } to alarms
    }.getOrNull()

    fun save(c: Context): String {
        // Reading them first fills in anything still at its first-run default.
        Prefs.tiles(c)
        Prefs.unreadApps(c)
        return encode(Prefs.all(c), AlarmMath.encode(AlarmStore.alarms(c)))
    }

    /** Replaces the setup with the one in [text]. False, and nothing changed, if it isn't a setup file. */
    fun load(c: Context, text: String): Boolean {
        val (settings, alarms) = decode(text) ?: return false
        Prefs.replace(c, KEYS.keys, settings)
        AlarmStore.replaceAll(c, AlarmMath.decode(alarms))
        return true
    }
}
