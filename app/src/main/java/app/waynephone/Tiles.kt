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
enum class TileIcon { PHONE, CHAT, CAMERA, PHOTO, VIDEO, MUSIC, WEB, MAIL, STAR, APPS, SETTINGS, FOLDER, LODGING, AIRPLANE, MONUMENT, GOOGLE }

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
    /** The app for an APP tile (one entry), or the folder's apps in order. Package names, or a folder inside it ([entry]). */
    val packages: List<String>,
    val icon: TileIcon,
    val color: TileColor,
    /** The folders inside this folder. Where each one sits is its [entry] in [packages]. */
    val folders: List<Tile> = emptyList(),
) {
    /** How a folder inside another folder is listed in that folder's [packages]. */
    val entry: String get() = FOLDER_ENTRY + id

    /** Every app in here, also those in folders inside it, so nothing new in them is missed. */
    fun allPackages(): List<String> = packages.flatMap { e ->
        if (e.startsWith(FOLDER_ENTRY)) folders.firstOrNull { it.entry == e }?.allPackages().orEmpty() else listOf(e)
    }

    /** With [folder] inside: in its old place, or new at the end. Apps picked for a new one move into it (All Apps stays too). */
    fun withFolder(folder: Tile): Tile =
        if (folders.any { it.id == folder.id }) copy(folders = folders.map { if (it.id == folder.id) folder else it })
        else copy(
            packages = packages.filter { it == AppLauncher.ALL_APPS || it !in folder.packages } + folder.entry,
            folders = folders + folder,
        )

    /** Without this app or inner folder. */
    fun without(e: String): Tile = copy(packages = packages - e).tidy()

    /** Only folders that are listed, and only listed folders that exist. */
    fun tidy(): Tile {
        val kept = if (kind == TileKind.FOLDER) folders.filter { it.entry in packages } else emptyList()
        return copy(packages = packages.filter { e -> !e.startsWith(FOLDER_ENTRY) || kept.any { it.entry == e } }, folders = kept)
    }
}

/** Starts a folder's entry among another folder's apps; the inner folder's id follows. */
const val FOLDER_ENTRY = "@folder:"

/** The tile or folder with this id, however deep. */
fun List<Tile>.find(id: String): Tile? = firstNotNullOfOrNull { if (it.id == id) it else it.folders.find(id) }

/** The folder that holds the folder with this id; null when it's on home. */
fun List<Tile>.holderOf(id: String): Tile? =
    firstNotNullOfOrNull { t -> if (t.folders.any { it.id == id }) t else t.folders.holderOf(id) }

/** The same tiles with the one with this id changed, however deep. */
fun List<Tile>.change(id: String, how: (Tile) -> Tile): List<Tile> =
    map { if (it.id == id) how(it) else it.copy(folders = it.folders.change(id, how)) }

/** Every folder inside another, by its entry. */
fun List<Tile>.innerFolders(): Map<String, Tile> =
    flatMap { t -> t.folders.map { it.entry to it } + t.folders.innerFolders().toList() }.toMap()

/** The same list with [a] and [b] in each other's place. Unchanged if either isn't in it. */
fun List<String>.swapped(a: String, b: String): List<String> =
    if (a !in this || b !in this) this else map { if (it == a) b else if (it == b) a else it }

/** Saves tiles as JSON. Unknown or damaged entries are skipped rather than crashing home. */
object TileCodec {

    fun encode(tiles: List<Tile>): String = array(tiles).toString()

    private fun array(tiles: List<Tile>): JSONArray = JSONArray().apply {
        tiles.forEach { t ->
            put(
                JSONObject()
                    .put("id", t.id)
                    .put("label", t.label)
                    .put("kind", t.kind.name)
                    .put("packages", JSONArray(t.packages))
                    .put("icon", t.icon.name)
                    .put("color", t.color.name)
                    .apply { if (t.folders.isNotEmpty()) put("folders", array(t.folders)) },
            )
        }
    }

    fun decode(json: String?): List<Tile>? {
        if (json.isNullOrBlank()) return null
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return null
        return tiles(arr)
    }

    private fun tiles(arr: JSONArray): List<Tile> =
        (0 until arr.length()).mapNotNull { i ->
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
                    folders = o.optJSONArray("folders")?.let(::tiles).orEmpty(),
                ).tidy()
            }.getOrNull()
        }

    private inline fun <reified E : Enum<E>> enumOr(name: String, fallback: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: fallback
}
