package app.waynephone.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.AppLauncher
import app.waynephone.Tile
import app.waynephone.TileColor

/**
 * Wayne may double-tap. When a page has just changed, taps are ignored for a moment, so the
 * second tap doesn't press whatever the new page has in the same spot.
 */
object TapGuard {
    const val HOLD_MS = 500L
    /** For the alarm's Stop page, which can come up over another app while he's tapping there. */
    const val ALARM_MS = 1_000L
    private var until = 0L
    fun hold(ms: Long = HOLD_MS) { until = later(until, android.os.SystemClock.uptimeMillis(), ms) }
    /** A new hold never shortens one already running. */
    internal fun later(until: Long, now: Long, ms: Long): Long = maxOf(until, now + ms)
    /** Whether a finger that went down at [downAt] (uptime) did so before the last hold was over. */
    fun covers(downAt: Long): Boolean = downAt < until
    /** For the screen tests only: their made-up touches carry a clock that starts at 0, so [covers] would drop every one. */
    internal fun clear() { until = 0L }
    fun leftMs(): Long = (until - android.os.SystemClock.uptimeMillis()).coerceAtLeast(0L)
}

/**
 * Tap only (no long-press or double-tap), with a firm buzz and a visible press, so every
 * tap is felt and seen. [pressed] color replaces [fill] while a finger is down.
 */
fun Modifier.bigTap(
    shape: RoundedCornerShape,
    fill: Color,
    pressed: Color = Palette.Pressed,
    border: Color? = null,
    onTap: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val view = LocalView.current
    this
        .clip(shape)
        .background(if (down) pressed else fill, shape)
        .then(if (border != null) Modifier.border(3.dp, border, shape) else Modifier)
        .clickable(interactionSource = source, indication = null) {
            if (TapGuard.leftMs() > 0L) return@clickable
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onTap()
        }
}

/**
 * Hidden, for family only: [times] taps within [withinMs] buzz and call [onTaps]. Fewer do nothing.
 */
fun Modifier.secretTaps(times: Int, withinMs: Long, onTaps: () -> Unit): Modifier = composed {
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    var taps by remember { mutableStateOf(listOf<Long>()) }
    clickable(interactionSource = source, indication = null) {
        val t = android.os.SystemClock.uptimeMillis()
        taps = (taps + t).filter { t - it < withinMs }
        if (taps.size >= times) {
            taps = emptyList()
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onTaps()
        }
    }
}

/** Drops a touch that began while taps were held, however late the finger lifts. */
internal fun Modifier.ignoreEarlyTouch(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (TapGuard.covers(down.uptimeMillis)) down.consume()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            // Checked again: another alarm may have taken over the page under his finger.
            if (TapGuard.covers(down.uptimeMillis)) event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

/** Folders inside folders, by their entry among a folder's apps. */
internal val LocalFolders = staticCompositionLocalOf<Map<String, Tile>> { emptyMap() }

/** The apps behind a folder's entry: one app, or everything in an inner folder. */
internal fun Map<String, Tile>.appsIn(entry: String): List<String> = this[entry]?.allPackages() ?: listOf(entry)

/** The name of an app or a folder, always on one line: it shrinks to fit, and is cut off only if it still doesn't fit at 12 sp. */
@Composable
internal fun OneLineName(text: String, color: Color, maxSp: Int, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Bold) {
    BasicText(
        text, modifier,
        style = TextStyle(color = color, fontSize = maxSp.sp, fontWeight = weight, textAlign = TextAlign.Center),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = maxSp.sp, stepSize = 0.5.sp),
    )
}

/** The name of an app, or of a folder inside a folder. */
@Composable
internal fun entryLabel(entry: String): String {
    val context = LocalContext.current
    return LocalFolders.current[entry]?.label ?: remember(entry) { AppLauncher.label(context, entry) }
}

/** An app's real icon, or its first letter if the icon can't be loaded. An inner folder shows its own picture. */
@Composable
fun AppIcon(pkg: String, size: Dp) {
    val context = LocalContext.current
    // WayneUI's own entries, which aren't real apps.
    val folder = LocalFolders.current[pkg]
    val own = if (folder != null) folder.icon.vector() to folder.color else when (pkg) {
        AppLauncher.ALL_APPS -> Icons.Outlined.Apps to TileColor.PINK
        AppLauncher.ALARMS -> Icons.Outlined.Alarm to TileColor.ORANGE
        else -> null
    }
    if (own != null) {
        val (picture, color) = own
        val tile = Palette.tile(color)
        Box(Modifier.size(size).background(tile.fill, RoundedCornerShape(size / 4)), contentAlignment = Alignment.Center) {
            Icon(picture, contentDescription = null, tint = tile.ink, modifier = Modifier.size(size * 0.62f))
        }
        return
    }
    val icon = remember(pkg) { AppLauncher.icon(context, pkg) }
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = Modifier.size(size))
    } else {
        Box(
            Modifier.size(size).background(Palette.OtherApp, RoundedCornerShape(size / 4)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                AppLauncher.label(context, pkg).take(1).uppercase(),
                color = Palette.Bg, fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold,
            )
        }
    }
}
