package app.waynephone.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import app.waynephone.TileColor

/** Looks family can pick in Home Screen Configuration. [CLASSIC] is the original. */
enum class Theme(val label: String) {
    CLASSIC("Classic dark"),
    SUNSET("Sunset glass"),
    HIFI("Hi-fi"),
    ;

    companion object {
        fun from(name: String?) = entries.firstOrNull { it.name == name } ?: CLASSIC
    }
}

/**
 * High contrast colors for the current [theme]. Every value reads the theme, so changing it
 * recolors the whole app. Yellow (or orange in Hi-fi) means "new, look here".
 */
object Palette {
    var theme by mutableStateOf(Theme.CLASSIC)

    data class TileColors(
        val fill: Color,
        val border: Color,
        /** The picture on the tile. */
        val ink: Color,
        /** The name on the tile. */
        val label: Color = Color.White,
        /** This color as a dot or picture on a dark card (avatars, Setup list). */
        val mark: Color = ink,
    )

    private class Scheme(
        val bg: Color, val card: Color, val cardBorder: Color, val pressed: Color,
        val text: Color, val soft: Color, val muted: Color,
        val accent: Color, val onAccent: Color, val accentBg: Color, val accentLine: Color,
        val seeAll: Color, val blue: Color, val danger: Color,
        val ground: Brush, val homeGround: Brush,
        val homeText: Color, val homeSoft: Color, val homeIcon: Color,
        val tiles: (TileColor) -> TileColors,
    )

    private fun solid(c: Color) = Brush.verticalGradient(listOf(c, c))

    private val classicTiles: (TileColor) -> TileColors = { c ->
        when (c) {
            TileColor.GREEN -> TileColors(Color(0xFF1F3B2A), Color(0xFF3E7A55), Color(0xFF8FE3AE))
            TileColor.BLUE -> TileColors(Color(0xFF1C2B40), Color(0xFF3D6699), Color(0xFF9CC8FF))
            TileColor.PURPLE -> TileColors(Color(0xFF33263F), Color(0xFF6B4F85), Color(0xFFD7B8F5))
            TileColor.ORANGE -> TileColors(Color(0xFF3A2A1C), Color(0xFF80603F), Color(0xFFFFC99A))
            TileColor.TEAL -> TileColors(Color(0xFF173638), Color(0xFF357A7E), Color(0xFF8FE0E4))
            TileColor.PINK -> TileColors(Color(0xFF3D2230), Color(0xFF85496A), Color(0xFFF5B3D3))
        }
    }

    private val classic = Scheme(
        bg = Color(0xFF0E1116), card = Color(0xFF1C222B), cardBorder = Color(0xFF2E3744), pressed = Color(0xFF2E3744),
        text = Color.White, soft = Color(0xFFDDE3EA), muted = Color(0xFFB8C2CE),
        accent = Color(0xFFFFC94D), onAccent = Color(0xFF1A1406), accentBg = Color(0xFF231E10), accentLine = Color(0xFF3A3320),
        seeAll = Color(0xFF252D38), blue = Color(0xFF6FB1FF), danger = Color(0xFFFF7B72),
        ground = solid(Color(0xFF0E1116)), homeGround = solid(Color(0xFF0E1116)),
        homeText = Color.White, homeSoft = Color(0xFFDDE3EA), homeIcon = Color(0xFF6FB1FF),
        tiles = classicTiles,
    )

    /** Smoked-glass panels over a purple-to-orange sky. Panels are dark enough for white text anywhere on it. */
    private val sunsetGlass = Color(0xB8140C2C)
    private fun glass(ink: Long) = Color(ink).let { TileColors(sunsetGlass, it.copy(alpha = 0.55f), it, label = it) }
    private val sunsetSky = Brush.verticalGradient(listOf(Color(0xFF2B1A6B), Color(0xFF6A2478), Color(0xFFB8435F), Color(0xFFE8664A), Color(0xFFF29A4A)))
    private val sunset = Scheme(
        bg = Color(0xFF24154F), card = sunsetGlass, cardBorder = Color(0x33FFFFFF), pressed = Color(0x55FFFFFF),
        text = Color.White, soft = Color(0xFFF1ECF7), muted = Color(0xFFDCD2EA),
        accent = Color(0xFFFFD166), onAccent = Color(0xFF2B1A00), accentBg = Color(0xC03A2A0A), accentLine = Color(0x80FFD166),
        seeAll = Color(0x24FFFFFF), blue = Color(0xFFFFD166), danger = Color(0xFFFF9A8F),
        ground = sunsetSky, homeGround = sunsetSky,
        homeText = Color.White, homeSoft = Color(0xFFF1ECF7), homeIcon = Color(0xFFFFD166),
        tiles = { c ->
            when (c) {
                TileColor.GREEN -> glass(0xFF9FF0B6)
                TileColor.BLUE -> glass(0xFFA9DCFF)
                TileColor.PURPLE -> glass(0xFFD9C2FF)
                TileColor.ORANGE -> glass(0xFFFFB3A0)
                TileColor.TEAL -> glass(0xFF8FE8E0)
                TileColor.PINK -> glass(0xFFFFB3D9)
            }
        },
    )

    /** Like an old radio: warm gray home with button-like tiles and a dark "display" for messages. */
    private val keyFill = Color(0xFFF2F0EB)
    private val keyLine = Color(0xFF8F8B82)
    private fun key(ink: Long, mark: Long) = TileColors(keyFill, keyLine, Color(ink), label = Color(0xFF151515), mark = Color(mark))
    private val hifi = Scheme(
        bg = Color(0xFF171815), card = Color(0xFF262722), cardBorder = Color(0xFF3B3C36), pressed = Color(0xFF3B3C36),
        text = Color(0xFFF5F3EC), soft = Color(0xFFDAD7CE), muted = Color(0xFFB9B5AA),
        accent = Color(0xFFFF7A00), onAccent = Color(0xFF1A0D00), accentBg = Color(0xFF2E1D0C), accentLine = Color(0xFF55361A),
        seeAll = Color(0xFF31322C), blue = Color(0xFFA5D873), danger = Color(0xFFFF7B72),
        ground = solid(Color(0xFF171815)), homeGround = solid(Color(0xFFD8D5CF)),
        homeText = Color(0xFF151515), homeSoft = Color(0xFF2A2A2A), homeIcon = Color(0xFF2F6B2C),
        tiles = { c ->
            when (c) {
                TileColor.GREEN -> TileColors(Color(0xFF3D7A3A), Color(0xFF2A5A28), Color(0xFFE4F7DA), mark = Color(0xFFA5D873))
                TileColor.ORANGE -> TileColors(Color(0xFFFF7A00), Color(0xFFB85500), Color(0xFF1A0D00), label = Color(0xFF1A0D00), mark = Color(0xFFFFA24D))
                TileColor.BLUE -> key(0xFF1F4E9A, 0xFF9CC8FF)
                TileColor.PURPLE -> key(0xFF5B3A8C, 0xFFD7B8F5)
                TileColor.TEAL -> key(0xFF16676B, 0xFF8FE0E4)
                TileColor.PINK -> key(0xFF9A2F62, 0xFFF5B3D3)
            }
        },
    )

    private val s: Scheme
        get() = when (theme) {
            Theme.CLASSIC -> classic
            Theme.SUNSET -> sunset
            Theme.HIFI -> hifi
        }

    val Bg get() = s.bg
    val Card get() = s.card
    val CardBorder get() = s.cardBorder
    val Pressed get() = s.pressed
    val Text get() = s.text
    val Soft get() = s.soft
    val Muted get() = s.muted
    val Accent get() = s.accent
    val OnAccent get() = s.onAccent
    val AccentBg get() = s.accentBg
    val AccentLine get() = s.accentLine
    /** The "See all recent messages" strip at the bottom of the home card. */
    val SeeAll get() = s.seeAll
    /** Event times and the weather picture. */
    val Blue get() = s.blue
    val Danger get() = s.danger

    /** Behind every screen but home. */
    val Ground get() = s.ground
    /** Behind home, and the colors of what sits straight on it (clock, date, weather). */
    val HomeGround get() = s.homeGround
    val HomeText get() = s.homeText
    val HomeSoft get() = s.homeSoft
    val HomeIcon get() = s.homeIcon

    /** Clock page: neutral panels like home's cards; color only on titles and accents. */
    private val panel get() = if (theme == Theme.CLASSIC) Color(0xFF161B22) else s.card
    val AlarmPanel get() = panel
    val AlarmPanelLine get() = s.cardBorder
    val AlarmList get() = s.card
    val TimerPanel get() = panel
    val TimerPanelLine get() = s.cardBorder

    fun tile(c: TileColor) = s.tiles(c)

    /** Avatar color for a message, by app. */
    val WhatsApp = Color(0xFF25D366)
    val Sms = Color(0xFF6FB1FF)
    val Call = Color(0xFFFF8A65)
    val OtherApp = Color(0xFFA98BFF)
}
