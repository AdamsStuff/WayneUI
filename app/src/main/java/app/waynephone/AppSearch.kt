package app.waynephone

import java.text.Normalizer

/** An app to search: [names] are everything it goes by (its own name, WayneUI's plain name for it). */
data class Findable(val pkg: String, val names: List<String>)

/** Finds apps by a typed name, forgiving about capitals, accents, spaces and hyphens. */
object AppSearch {
    private val accents = Regex("\\p{Mn}+")
    private val gaps = Regex("[^\\p{L}\\p{N}]+")

    private fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(accents, "").lowercase().replace(gaps, " ").trim()

    /** Names starting with [typed] first, then names with a word starting with it, then the rest. Nothing typed finds nothing. */
    fun find(apps: List<Findable>, typed: String): List<String> {
        val q = plain(typed)
        if (q.isEmpty()) return emptyList()
        return apps.mapNotNull { app -> app.names.mapNotNull { rank(plain(it), q) }.minOrNull()?.let { app.pkg to it } }
            .sortedBy { it.second }
            .map { it.first }
    }

    private fun rank(name: String, q: String): Int? = when {
        name.startsWith(q) -> 0
        " $q" in name -> 1
        // "whats app" and "you tube" too.
        q.replace(" ", "") in name.replace(" ", "") -> 2
        else -> null
    }
}
