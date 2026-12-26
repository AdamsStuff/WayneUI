package app.waynephone.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.AppLauncher
import app.waynephone.Defaults
import app.waynephone.Tile
import app.waynephone.Tour
import app.waynephone.TourPage
import app.waynephone.data.AlarmStore
import app.waynephone.data.Event
import app.waynephone.data.Favorite
import app.waynephone.data.Ringing
import app.waynephone.data.Unread
import app.waynephone.data.Weather

/** Where the parts named by [tourSpot] are on screen. Null outside the tour, so real pages don't track anything. */
val LocalTourSpots = staticCompositionLocalOf<SnapshotStateMap<String, Rect>?> { null }

/** Names a part of a page that the guided tour can light up. Does nothing outside the tour. */
fun Modifier.tourSpot(name: String): Modifier = composed {
    val spots = LocalTourSpots.current ?: return@composed Modifier
    DisposableEffect(name) { onDispose { spots.remove(name) } }
    Modifier.onGloballyPositioned { spots[name] = it.boundsInRoot() }
}

private const val MIN = 60_000L

/**
 * The guided tour: the real pages, with one part lit up and a card that explains it. Next, or a tap
 * on the lit part, moves on. The pages underneath never get a tap, so nothing is called, sent or changed.
 */
@Composable
fun TourScreen(
    now: Long,
    weather: Weather?,
    tiles: List<Tile>,
    favorites: List<Favorite>,
    showCalendar: Boolean,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val steps = remember {
        Tour.steps(
            tiles, showCalendar, hasAlarms = AlarmStore.alarms(context).isNotEmpty(),
            isMessages = { it == Defaults.WHATSAPP || it == Defaults.MESSENGER || Defaults.isSms(context, it) },
            label = { AppLauncher.label(context, it) },
        )
    }
    var index by remember { mutableIntStateOf(0) }
    remember(index) { TapGuard.hold() }
    val step = steps[index]
    val last = index == steps.lastIndex
    val spots = remember { mutableStateMapOf<String, Rect>() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val navBar = WindowInsets.navigationBars.getBottom(density).toFloat()

    val lit: Rect? = when (step.spot) {
        null -> null
        Tour.NAV_BAR -> if (navBar > 0f) Rect(0f, size.height - navBar, size.width.toFloat(), size.height.toFloat()) else null
        else -> spots[step.spot]?.inflate(with(density) { 5.dp.toPx() })
    }
    val next: () -> Unit = { if (last) onDone() else index++ }

    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        // Hidden from screen readers too: only the card is there to use.
        Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            CompositionLocalProvider(LocalTourSpots provides spots) { Page(step.page, now, weather, tiles, favorites, showCalendar) }
        }
        Shade(lit, next)
        // The card goes wherever the lit part leaves more room.
        val onTop = lit != null && lit.top > size.height - lit.bottom
        Column(
            Modifier
                .align(if (step.spot == null) Alignment.Center else if (onTop) Alignment.TopCenter else Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(14.dp)
                .fillMaxWidth()
                .background(Palette.Bg, RoundedCornerShape(26.dp))
                .border(3.dp, Palette.Accent, RoundedCornerShape(26.dp))
                // A tap on the card's text must not reach the lit part behind it.
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("${index + 1} of ${steps.size}", color = Palette.Muted, fontSize = 20.sp)
            Text(step.title, color = Palette.Text, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
            Text(step.text, color = Palette.Soft, fontSize = 23.sp, lineHeight = 30.sp)
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (index == 0) TourButton("Not now", main = false, Modifier.weight(1f), onDone)
                else TourButton("Previous", main = false, Modifier.weight(1f)) { index-- }
                TourButton(if (index == 0) "Start" else if (last) "Finish" else "Next", main = true, Modifier.weight(1f), next)
            }
        }
    }
}

/** Darkens everything but [lit], and takes every tap; one on the lit part counts as Next. */
@Composable
private fun Shade(lit: Rect?, onLitTap: () -> Unit) {
    val view = LocalView.current
    val rect by rememberUpdatedState(lit)
    val tapped by rememberUpdatedState(onLitTap)
    val ring = Palette.Accent
    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures { at ->
                if (rect?.contains(at) == true && TapGuard.leftMs() == 0L) {
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                    tapped()
                }
            }
        },
    ) {
        val shade = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(0f, 0f, this@Canvas.size.width, this@Canvas.size.height))
            lit?.let { addRoundRect(RoundRect(it, CornerRadius(22.dp.toPx()))) }
        }
        drawPath(shade, Color.Black.copy(alpha = 0.68f))
        lit?.let {
            // Kept inside the screen, so the ring shows on parts that touch its edges (the nav bar).
            val r = it.intersect(Rect(0f, 0f, size.width, size.height)).deflate(2.dp.toPx())
            drawRoundRect(ring, r.topLeft, Size(r.width, r.height), CornerRadius(22.dp.toPx()), style = Stroke(4.dp.toPx()))
        }
    }
}

@Composable
private fun TourButton(text: String, main: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Box(
        modifier.height(72.dp).bigTap(
            RoundedCornerShape(20.dp), if (main) Palette.Accent else Palette.Card,
            pressed = if (main) Palette.AccentLine else Palette.Pressed, border = if (main) null else Palette.CardBorder, onTap = onTap,
        ),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (main) Palette.OnAccent else Palette.Text, fontSize = 25.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/** The real page for a step. His own tiles, favorites and alarms; example messages, calls and appointments. */
@Composable
private fun Page(page: TourPage, now: Long, weather: Weather?, tiles: List<Tile>, favorites: List<Favorite>, showCalendar: Boolean) {
    val context = LocalContext.current
    when (page) {
        TourPage.HOME_BUSY, TourPage.HOME_QUIET, TourPage.HOME_ALERT -> {
            val start = remember { System.currentTimeMillis() }
            val unread = if (page != TourPage.HOME_BUSY) emptyList() else remember {
                listOf(
                    Unread("tour-1", Defaults.WHATSAPP, "Alice", "Are you free for lunch on Sunday?", start - 5 * MIN, missedCall = false, open = null),
                    Unread("tour-2", Defaults.dialer(context), "Ben", "", start - 20 * MIN, missedCall = true, open = null, number = "5550100"),
                )
            }
            val events = remember {
                val today = java.time.LocalDate.now()
                fun at(days: Long, hour: Int) = today.plusDays(days).atTime(hour, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                listOf(
                    Event(1, "Lunch with Alice", at(1, 12), at(1, 13), false),
                    Event(2, "Dentist", at(2, 10), at(2, 11), false),
                )
            }
            HomeScreen(
                now = now, weather = weather, tiles = tiles, unread = unread, events = if (showCalendar) events else null,
                onTile = {}, onUnread = {}, onSeeAll = {}, onEvent = {}, onClockTap = {}, onWeatherTap = null, onDateHold = {},
                alerts = if (page == TourPage.HOME_ALERT) listOf("Ringer is off") else emptyList(),
            )
        }
        TourPage.CONFIRM_CALL -> ConfirmCallScreen("Ben", onCall = {}, onCancel = {}, onWhatsApp = {})
        TourPage.PHONE -> PhoneScreen(
            state = remember { PhoneUiState() }, now = now,
            favorites = favorites.ifEmpty { listOf(Favorite("Alice", ""), Favorite("Ben", "")) },
            recent = emptyList(), missed = emptyList(), onMissedSeen = {}, contacts = emptyList(),
            canReadContacts = true, onAllowContacts = {}, onCall = { _, _ -> },
        )
        TourPage.CLOCK -> ClockScreen(now)
        TourPage.ALARM_RINGING -> RingPreview()
    }
}

@Composable
private fun RingPreview() = app.waynephone.RingScreen(Ringing(0, "Morning tablets", canSnooze = true), holds = 0, onStop = {}, onSnooze = {})
