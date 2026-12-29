package app.waynephone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.AppGrid
import app.waynephone.AppLauncher
import app.waynephone.Prefs
import app.waynephone.Tile
import app.waynephone.data.Unread
import app.waynephone.data.groupUnread
import java.time.ZoneId

/**
 * A folder tile opened: its apps (and folders inside it) as big rows, each saying whether anything is new. With [onEdit],
 * a small "Edit" button sits in the top corner (add, move and remove apps: EditFolder.kt).
 */
@Composable
fun FolderScreen(tile: Tile, unread: List<Unread>, onApp: (String) -> Unit, onEdit: (() -> Unit)? = null, page: MutableIntState = remember { mutableIntStateOf(0) }) {
    val folders = LocalFolders.current
    val colors = Palette.tile(tile.color)
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        // With an Edit button the title stays at the top, so the button is always in the same corner.
        verticalArrangement = Arrangement.spacedBy(18.dp, if (onEdit != null) Alignment.Top else Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(start = 6.dp)) {
            Icon(tile.icon.vector(), contentDescription = null, tint = colors.mark, modifier = Modifier.size(40.dp))
            Text(tile.label, color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (onEdit != null) EditButton(onEdit)
        }
        // One column of big rows while they fit; otherwise two across, with pages like All Apps. Nothing scrolls.
        // Few or many, they sit in the middle of the space under the title.
        BoxWithConstraints(Modifier.weight(1f, fill = onEdit != null).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val n = tile.packages.size
            if (n == 0) Text("No apps here yet.", color = Palette.Soft, fontSize = 24.sp, modifier = Modifier.padding(horizontal = 6.dp))
            val listHeight = 104.dp * n + 14.dp * (n - 1).coerceAtLeast(0)
            if (listHeight <= maxHeight || n < 3) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    tile.packages.forEach { pkg ->
                        val apps = folders.appsIn(pkg)
                        AppRow(pkg, unread.filter { it.pkg in apps }, onApp)
                    }
                }
            } else PagedApps(tile.packages, unread, onApp, pageState = page, centered = true)
        }
    }
}

@Composable
private fun AppRow(pkg: String, mine: List<Unread>, onApp: (String) -> Unit) {
    val label = entryLabel(pkg)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .bigTap(RoundedCornerShape(22.dp), Palette.Card, border = if (mine.isNotEmpty()) Palette.Accent else Palette.CardBorder) { onApp(pkg) }
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        AppIcon(pkg, 64.dp)
        Column(Modifier.weight(1f)) {
            Text(label, color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (pkg == AppLauncher.ALARMS) "Alarms and timer" else newLine(mine), color = if (mine.isEmpty()) Palette.Muted else Palette.Accent,
                fontSize = 21.sp, fontWeight = if (mine.isEmpty()) FontWeight.Normal else FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One app in the two-across layout: icon, name, and "N new" when there is something. */
@Composable
private fun AppCell(pkg: String, mine: List<Unread>, onApp: (String) -> Unit, modifier: Modifier) {
    val label = entryLabel(pkg)
    Column(
        modifier
            .bigTap(RoundedCornerShape(22.dp), Palette.Card, border = if (mine.isNotEmpty()) Palette.Accent else Palette.CardBorder) { onApp(pkg) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        // Sized so a two-line name ("Text messages") fits in the shortest cell (~120 dp).
        AppIcon(pkg, 48.dp)
        Text(label, color = Palette.Text, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (mine.isNotEmpty()) Text("${mine.size} new", color = Palette.Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

private fun newLine(items: List<Unread>): String {
    if (items.isEmpty()) return "Nothing new"
    val people = groupUnread(items).map { it.from }.distinct()
    val who = if (people.size <= 2) people.joinToString(" and ") else "${people.size} people"
    return "${items.size} new from $who"
}

/** Every new message and missed call, one row per person. Opened from "See all N new". */
@Composable
fun AllNewScreen(now: Long, unread: List<Unread>, onOpen: (Unread) -> Unit) {
    val zone = ZoneId.systemDefault()
    val groups = remember(unread) { groupUnread(unread) }
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Column(Modifier.padding(horizontal = 6.dp)) {
            Text(
                if (unread.isEmpty()) "Nothing new" else "${unread.size} new",
                color = Palette.Accent, fontSize = 40.sp, fontWeight = FontWeight.Bold,
            )
            if (unread.isNotEmpty()) Text("Tap one to open it.", color = Palette.Soft, fontSize = 20.sp)
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            groups.forEach { g -> UnreadRow(now, zone, g, onOpen) }
        }
    }
}

/**
 * Every app on the phone, as many to a page as family picked ([AppGrid]), a page at a time with big Back / More buttons instead of
 * scrolling (taps only). Opened from an "All Apps" entry in a folder or tile. WayneUI's own alarms
 * come first, in case he forgets that the time on home opens them. Search finds one by name.
 */
@Composable
fun AllAppsScreen(onApp: (String) -> Unit, onSearch: () -> Unit) {
    val context = LocalContext.current
    val grid = remember { Prefs.appGrid(context) }
    val apps = remember { listOf(AppLauncher.ALARMS) + AppLauncher.installedApps(context).map { it.pkg } }
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(start = 6.dp)) {
            Text("All Apps", color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.weight(1f))
            SearchButton(onSearch)
        }
        PagedApps(apps, emptyList(), onApp, Modifier.weight(1f), centered = true, grid = grid) { pkg, m ->
            if (grid == AppGrid.TWO_BY_FOUR) AppCell(pkg, emptyList(), onApp, m) else SmallAppCell(pkg, grid, onApp, m)
        }
    }
}

/**
 * One app in All Apps' smaller sizes. 2x6 rows are too short for a name under the icon, so it goes beside it.
 * The icon gives way before the name does, and a name shrinks only when its longest word is wider than the button.
 */
@Composable
private fun SmallAppCell(pkg: String, grid: AppGrid, onApp: (String) -> Unit, modifier: Modifier) {
    val beside = grid == AppGrid.TWO_BY_SIX
    val size = when (grid) {
        AppGrid.THREE_BY_SIX -> 17
        AppGrid.THREE_BY_FIVE -> 18
        AppGrid.TWO_BY_SIX -> 21
        else -> 22
    }
    val lineHeight = size + 3
    val label = entryLabel(pkg)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier
            .bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder) { onApp(pkg) }
            .padding(horizontal = if (beside) 9.dp else 6.dp, vertical = 5.dp),
        contentAlignment = if (beside) Alignment.CenterStart else Alignment.Center,
    ) {
        val icon = if (beside) 44.dp else (maxHeight - 2.dp - (2 * lineHeight).dp).coerceIn(28.dp, 46.dp)
        val room = if (beside) maxWidth - icon - 8.dp else maxWidth
        val style = TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp)
        val fitted = remember(label, room, density) {
            val widest = label.split(' ').maxOf { measurer.measure(it, style, softWrap = false, density = density).size.width }
            val scale = (with(density) { room.toPx() } - 1f) / widest.coerceAtLeast(1)
            (size * scale).coerceIn(14f, size.toFloat())
        }
        val name = @Composable {
            Text(
                label, color = Palette.Text, style = style, fontSize = fitted.sp, lineHeight = lineHeight.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis, textAlign = if (beside) TextAlign.Start else TextAlign.Center,
            )
        }
        if (beside) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIcon(pkg, icon)
            name()
        } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AppIcon(pkg, icon)
            name()
        }
    }
}

/**
 * Apps in a grid: all on one page when they fit, otherwise a page at a time with big Back / More
 * buttons. Those buttons say when something new is waiting on a page that isn't showing. [centered]
 * puts a page that isn't full in the middle of the space instead of at the top. [grid] sets how many
 * across and down; without it, two across and as many down as fit.
 */
@Composable
internal fun PagedApps(
    apps: List<String>,
    unread: List<Unread>,
    onApp: (String) -> Unit,
    modifier: Modifier = Modifier,
    pageState: MutableIntState = remember { mutableIntStateOf(0) },
    centered: Boolean = false,
    grid: AppGrid? = null,
    cell: @Composable (String, Modifier) -> Unit = { pkg, m ->
        val inside = LocalFolders.current.appsIn(pkg)
        AppCell(pkg, unread.filter { it.pkg in inside }, onApp, m)
    },
) {
    var page by pageState
    val folders = LocalFolders.current
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = if (centered) Alignment.Center else Alignment.TopStart) {
        val columns = grid?.columns ?: 2
        // A picked size keeps its rows unless the screen is so short that they'd be hard to tap.
        fun rowsIn(h: Dp) = ((h + 12.dp) / (if (grid == null || grid == AppGrid.TWO_BY_FOUR) 132.dp else 84.dp)).toInt().coerceIn(1, grid?.rows ?: Int.MAX_VALUE)
        // Leave room for the Back / More buttons only when one page isn't enough.
        val onePage = apps.size <= rowsIn(maxHeight) * columns
        val gridHeight = if (onePage) maxHeight else maxHeight - 86.dp
        val rows = if (onePage) (apps.size + columns - 1) / columns else rowsIn(gridHeight)
        val perPage = (rows * columns).coerceAtLeast(1)
        val pages = ((apps.size + perPage - 1) / perPage).coerceAtLeast(1)
        val current = page.coerceIn(0, pages - 1)
        val cellHeight = ((gridHeight - 12.dp * (rows - 1)) / rows.coerceAtLeast(1)).coerceAtMost(190.dp)
        Column(
            if (onePage) Modifier else Modifier.height(maxHeight).padding(bottom = 86.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, if (centered) Alignment.CenterVertically else Alignment.Top),
        ) {
            apps.drop(current * perPage).take(perPage).chunked(columns).forEach { inRow ->
                Row(Modifier.fillMaxWidth().height(cellHeight), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    inRow.forEach { pkg -> cell(pkg, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - inRow.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (pages > 1) {
            fun newIn(entries: List<String>) = entries.flatMap(folders::appsIn).let { apps -> unread.count { it.pkg in apps } }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PageButton("‹  Back", enabled = current > 0, newIn(apps.take(current * perPage)), Modifier.weight(1f)) { page = current - 1 }
                Text("${current + 1} of $pages", color = Palette.Muted, fontSize = 20.sp)
                PageButton("More  ›", enabled = current < pages - 1, newIn(apps.drop((current + 1) * perPage)), Modifier.weight(1f)) { page = current + 1 }
            }
        }
    }
}

@Composable
private fun PageButton(text: String, enabled: Boolean, newCount: Int, modifier: Modifier, onTap: () -> Unit) {
    Column(
        modifier
            .fillMaxHeight()
            .bigTap(RoundedCornerShape(20.dp), if (enabled) Palette.Card else Palette.Bg, border = if (newCount > 0) Palette.Accent else Palette.CardBorder) { if (enabled) onTap() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, color = if (enabled) Palette.Text else Palette.CardBorder, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
        if (newCount > 0) Text("$newCount new", color = Palette.Accent, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
