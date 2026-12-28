package app.waynephone

import org.json.JSONArray
import org.json.JSONObject

/** What a home tile does when tapped. */
enum class TileKind {
    /** Opens one app. */
    APP,

    /** Opens a full-screen folder listing several apps (e.g. "Messaging"). */
    FOLDER,

    /** Opens WayneUI's own Quick Settings page (ringer, Wi-Fi, restart...). */
    SETTINGS,

    /** Opens WayneUI's Phone page: favorite people, recent calls and the keypad. */
    PHONE,
}

/** The picture on a tile. Drawn by ui/Icons.kt. */
enum class TileIcon { PHONE, CHAT, CAMERA, PHOTO, VIDEO, MUSIC, WEB, MAIL, STAR, APPS, SETTINGS }

/** A tile's color family. The actual colors are in ui/Palette.kt. */
enum class TileColor { GREEN, BLUE, PURPLE, ORANGE, TEAL, PINK }

/**
 * One button on the home screen. Tiles are edited on the phone in Setup and saved by [Prefs],
 * so nothing about Wayne's apps is baked into the code.
 */
data class Tile(
    val id: String,
    val label: String,
    val kind: TileKind,
    /** The app for an APP tile (one entry), or the folder's apps in order. Package names. */
    val packages: List<String>,
    val icon: TileIcon,
    val color: TileColor,
)

/** The same list with [a] and [b] in each other's place. Unchanged if either isn't in it. */
fun List<String>.swapped(a: String, b: String): List<String> =
    if (a !in this || b !in this) this else map { if (it == a) b else if (it == b) a else it }

/** Saves tiles as JSON. Unknown or damaged entries are skipped rather than crashing home. */
object TileCodec {

    fun encode(tiles: List<Tile>): String = JSONArray().apply {
        tiles.forEach { t ->
            put(
                JSONObject()
                    .put("id", t.id)
                    .put("label", t.label)
                    .put("kind", t.kind.name)
                    .put("packages", JSONArray(t.packages))
                    .put("icon", t.icon.name)
                    .put("color", t.color.name),
            )
        }
    }.toString()

    fun decode(json: String?): List<Tile>? {
        if (json.isNullOrBlank()) return null
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return null
        return (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                val pkgs = o.optJSONArray("packages") ?: JSONArray()
                Tile(
                    id = o.getString("id"),
                    label = o.getString("label"),
                    kind = enumOr(o.optString("kind"), TileKind.APP),
                    packages = (0 until pkgs.length()).map { pkgs.getString(it) },
                    icon = enumOr(o.optString("icon"), TileIcon.APPS),
                    color = enumOr(o.optString("color"), TileColor.BLUE),
                )
            }.getOrNull()
        }
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: fallback
}
