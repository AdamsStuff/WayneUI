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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.AppLauncher
import app.waynephone.Tile
import app.waynephone.data.Unread
import app.waynephone.data.groupUnread
import java.time.ZoneId

/**
 * A folder tile opened: its apps as big rows, each saying whether anything is new. With [onAddApps],
 * a quiet "Add apps" button sits under them.
 */
@Composable
fun FolderScreen(tile: Tile, unread: List<Unread>, onApp: (String) -> Unit, onAddApps: (() -> Unit)? = null) {
    val context = LocalContext.current
    val colors = Palette.tile(tile.color)
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
            Icon(tile.icon.vector(), contentDescription = null, tint = colors.mark, modifier = Modifier.size(40.dp))
            Text(tile.label, color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // One column of big rows while they fit; otherwise two across, with pages like All Apps. Nothing scrolls.
        BoxWithConstraints(Modifier.weight(1f, fill = false)) {
            val n = tile.packages.size
            val listHeight = 104.dp * n + 14.dp * (n - 1).coerceAtLeast(0)
            if (listHeight <= maxHeight || n < 3) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    tile.packages.forEach { pkg -> AppRow(pkg, unread.filter { it.pkg == pkg }, onApp) }
                }
            } else PagedApps(tile.packages, unread, onApp)
        }
        // For family, mostly: easy to find when looked for, but plain, so it doesn't compete with the apps.
        if (onAddApps != null) Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .height(72.dp)
                .bigTap(RoundedCornerShape(20.dp), Color.Transparent, onTap = onAddApps)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("+  Add apps", color = Palette.Muted, fontSize = 20.sp)
        }
    }
}

@Composable
private fun AppRow(pkg: String, mine: List<Unread>, onApp: (String) -> Unit) {
    val context = LocalContext.current
    val label = remember(pkg) { AppLauncher.label(context, pkg) }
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
    val context = LocalContext.current
    val label = remember(pkg) { AppLauncher.label(context, pkg) }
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
 * Every app on the phone, two across, a page at a time with big Back / More buttons instead of
 * scrolling (taps only). Opened from an "All Apps" entry in a folder or tile. WayneUI's own alarms
 * come first, in case he forgets that the time on home opens them.
 */
@Composable
fun AllAppsScreen(onApp: (String) -> Unit) {
    val context = LocalContext.current
    val apps = remember { listOf(AppLauncher.ALARMS) + AppLauncher.installedApps(context).map { it.pkg } }
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
            AppIcon(AppLauncher.ALL_APPS, 40.dp)
            Text("All Apps", color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        }
        PagedApps(apps, emptyList(), onApp, Modifier.weight(1f))
    }
}

/**
 * Apps two across: all on one page when they fit, otherwise a page at a time with big Back / More
 * buttons. Those buttons say when something new is waiting on a page that isn't showing.
 */
@Composable
private fun PagedApps(apps: List<String>, unread: List<Unread>, onApp: (String) -> Unit, modifier: Modifier = Modifier) {
    var page by remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        fun rowsIn(h: Dp) = ((h + 12.dp) / 132.dp).toInt().coerceAtLeast(1)
        // Leave room for the Back / More buttons only when one page isn't enough.
        val onePage = apps.size <= rowsIn(maxHeight) * 2
        val gridHeight = if (onePage) maxHeight else maxHeight - 86.dp
        val rows = if (onePage) (apps.size + 1) / 2 else rowsIn(gridHeight)
        val perPage = (rows * 2).coerceAtLeast(1)
        val pages = ((apps.size + perPage - 1) / perPage).coerceAtLeast(1)
        val current = page.coerceIn(0, pages - 1)
        val cell = ((gridHeight - 12.dp * (rows - 1)) / rows.coerceAtLeast(1)).coerceAtMost(190.dp)
        Column(if (onePage) Modifier else Modifier.height(maxHeight), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            apps.drop(current * perPage).take(perPage).chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(cell), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { pkg -> AppCell(pkg, unread.filter { it.pkg == pkg }, onApp, Modifier.weight(1f).fillMaxHeight()) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (pages > 1) {
            fun newIn(pkgs: List<String>) = unread.count { it.pkg in pkgs }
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
