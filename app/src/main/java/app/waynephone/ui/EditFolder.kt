package app.waynephone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.AppLauncher
import app.waynephone.TileColor

/** For family, mostly: easy to find when looked for, but plain, so it doesn't compete with the apps. */
@Composable
internal fun EditButton(onTap: () -> Unit) {
    Row(
        Modifier.height(56.dp).bigTap(RoundedCornerShape(16.dp), Color.Transparent, border = Palette.CardBorder, onTap = onTap).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Edit, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(20.dp))
        Text("Edit", color = Palette.Muted, fontSize = 20.sp)
    }
}

/** The editing pages' frame: a title, Done in the corner where Edit was, and what to tap. */
@Composable
private fun EditPage(title: String, hint: String?, onDone: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp)) {
            Text(title, color = Palette.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(
                Modifier.height(56.dp).bigTap(RoundedCornerShape(18.dp), Palette.Accent, onTap = onDone).padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Done", color = Palette.OnAccent, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        }
        // Always two lines tall, so the apps don't shift when the words change.
        if (hint != null) Text(hint, color = Palette.Soft, fontSize = 24.sp, lineHeight = 30.sp, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp))
        content()
    }
}

/** Edit on a folder. [onName] is for a folder inside another: home's own are named in Home Screen Configuration. */
@Composable
fun EditFolderScreen(label: String, onAdd: () -> Unit, onAddFolder: () -> Unit, onName: (() -> Unit)?, onMove: () -> Unit, onRemove: () -> Unit, onDone: () -> Unit) {
    EditPage("Edit $label", null, onDone) {
        Choice(Icons.Outlined.Add, TileColor.GREEN, "Add apps", "Pick from a list", onAdd)
        Choice(Icons.Outlined.CreateNewFolder, TileColor.TEAL, "Add a folder", "To keep apps together", onAddFolder)
        Choice(Icons.Outlined.SwapHoriz, TileColor.BLUE, "Move apps", "Change the order", onMove)
        Choice(Icons.Outlined.Remove, TileColor.PINK, "Remove apps", "Take out of this folder", onRemove)
        if (onName != null) Choice(Icons.Outlined.Edit, TileColor.ORANGE, "Name and picture", "Change how it looks", onName)
    }
}

@Composable
private fun Choice(icon: ImageVector, color: TileColor, title: String, about: String, onTap: () -> Unit) {
    val colors = Palette.tile(color)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 104.dp).bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder, onTap = onTap).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(Modifier.size(64.dp).background(colors.fill, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(40.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
            Text(about, color = Palette.Muted, fontSize = 21.sp, lineHeight = 26.sp)
        }
    }
}

/** Tap an app, then another: they swap places. The one picked stays picked while tapping through pages. */
@Composable
fun MoveAppsScreen(apps: List<String>, onSwap: (String, String) -> Unit, onDone: () -> Unit) {
    var picked by remember { mutableStateOf<String?>(null) }
    val moving = picked?.takeIf { it in apps }
    val hint = when {
        apps.size < 2 -> "Add another app first, then you can move them."
        moving == null -> "Tap the app you want to move."
        else -> "Now tap the app to swap places with ${entryLabel(moving)}."
    }
    EditPage("Move apps", hint, onDone) {
        PagedApps(apps, emptyList(), {}, Modifier.weight(1f)) { pkg, modifier ->
            val look = when (moving) {
                null -> EditLook.PLAIN
                pkg -> EditLook.PICKED
                else -> EditLook.TARGET
            }
            EditCell(pkg, look, if (look == EditLook.PICKED) "Moving" else null, modifier) {
                // A double tap would otherwise pick an app and put it straight back.
                TapGuard.hold()
                when (moving) {
                    null -> if (apps.size > 1) picked = pkg
                    pkg -> picked = null
                    else -> { picked = null; onSwap(moving, pkg) }
                }
            }
        }
    }
}

/** Tap an app to take it out of the folder ([ConfirmRemoveScreen] asks first). With [keepAllApps], All Apps always stays. */
@Composable
fun RemoveAppsScreen(apps: List<String>, keepAllApps: Boolean, page: MutableIntState, onPick: (String) -> Unit, onDone: () -> Unit) {
    val hint = if (apps.any { !keepAllApps || it != AppLauncher.ALL_APPS }) "Tap an app to take it out of this folder." else "There are no apps to take out."
    EditPage("Remove apps", hint, onDone) {
        PagedApps(apps, emptyList(), {}, Modifier.weight(1f), page) { pkg, modifier ->
            if (keepAllApps && pkg == AppLauncher.ALL_APPS) EditCell(pkg, EditLook.PLAIN, "Always here", modifier) {}
            else EditCell(pkg, EditLook.REMOVE, null, modifier) { onPick(pkg) }
        }
    }
}

private enum class EditLook { PLAIN, PICKED, TARGET, REMOVE }

@Composable
private fun EditCell(pkg: String, look: EditLook, note: String?, modifier: Modifier, onTap: () -> Unit) {
    val label = entryLabel(pkg)
    val picked = look == EditLook.PICKED
    val dashes = Palette.Muted
    Box(
        modifier
            .bigTap(
                RoundedCornerShape(22.dp),
                if (picked) Palette.Blue.copy(alpha = 0.18f).compositeOver(Palette.Card) else Palette.Card,
                border = when (look) {
                    EditLook.PICKED -> Palette.Blue
                    EditLook.TARGET -> null
                    else -> Palette.CardBorder
                },
                onTap = onTap,
            )
            .drawBehind {
                if (look == EditLook.TARGET) {
                    val line = 3.dp.toPx()
                    drawRoundRect(
                        dashes,
                        topLeft = Offset(line / 2, line / 2),
                        size = Size(size.width - line, size.height - line),
                        cornerRadius = CornerRadius(22.dp.toPx() - line / 2),
                        style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(line * 3, line * 2))),
                    )
                }
            },
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            AppIcon(pkg, 48.dp)
            // One line when there's a note, so both fit in the shortest cell (~120 dp).
            Text(label, color = Palette.Text, fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = if (note == null) 2 else 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (note != null) Text(note, color = if (picked) Palette.Blue else Palette.Muted, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = if (picked) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        }
        if (look == EditLook.REMOVE) Box(
            Modifier.align(Alignment.TopEnd).padding(10.dp).size(34.dp).background(Palette.Danger, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Remove, contentDescription = null, tint = Color.Black, modifier = Modifier.size(26.dp)) }
    }
}

/** Asked before an app or an inner folder leaves a folder. */
@Composable
fun ConfirmRemoveScreen(pkg: String, onRemove: () -> Unit, onKeep: () -> Unit) {
    val label = entryLabel(pkg)
    Column(
        Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        AppIcon(pkg, 112.dp)
        Text("Remove $label?", color = Palette.Text, fontSize = 38.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text(if (pkg in LocalFolders.current) "The folder goes away. The apps in it stay on the phone, in All Apps." else "It only leaves this folder. $label stays on the phone.", color = Palette.Soft, fontSize = 24.sp, lineHeight = 32.sp, textAlign = TextAlign.Center)
        Box(
            Modifier.fillMaxWidth().height(92.dp).bigTap(RoundedCornerShape(22.dp), Palette.Danger, onTap = onRemove),
            contentAlignment = Alignment.Center,
        ) { Text("Remove", color = Color.Black, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
        Box(
            Modifier.fillMaxWidth().height(92.dp).bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder, onTap = onKeep),
            contentAlignment = Alignment.Center,
        ) { Text("Keep it", color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
    }
}
