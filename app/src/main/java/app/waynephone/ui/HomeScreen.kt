package app.waynephone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AlarmOff
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Voicemail
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import app.waynephone.AppLauncher
import app.waynephone.Defaults
import app.waynephone.TileColor
import app.waynephone.data.UnreadStore
import app.waynephone.TimeText
import app.waynephone.Tile
import app.waynephone.TileKind
import app.waynephone.data.Event
import app.waynephone.data.NextRing
import app.waynephone.data.Unread
import app.waynephone.data.Weather
import app.waynephone.data.UnreadGroup
import app.waynephone.data.groupUnread
import java.time.ZoneId

private val Round22 = RoundedCornerShape(22.dp)
private val Round16 = RoundedCornerShape(16.dp)

/** People listed on home before the "See all" button. */
private const val MAX_UNREAD = 3

/** Quick taps on the date that open Setup, and the time they must fit in. */
const val SETUP_TAPS = 5
const val SETUP_TAPS_MS = 4_000L

@Composable
fun HomeScreen(
    now: Long,
    /** Null when no town is set in Setup, or nothing has loaded yet. */
    weather: Weather?,
    tiles: List<Tile>,
    unread: List<Unread>,
    /** Null when the calendar is turned off in Setup. */
    events: List<Event>?,
    onTile: (Tile) -> Unit,
    onUnread: (Unread) -> Unit,
    onSeeAll: () -> Unit,
    onEvent: (Event) -> Unit,
    /** Opens the alarms and timer page. */
    onClockTap: () -> Unit,
    onWeatherTap: (() -> Unit)?,
    /** Hidden: 5 quick taps on the date open Setup. */
    onDateTaps: () -> Unit,
    /** Lines under the clock (a missed alarm, a lost permission); empty hides the alert. */
    alerts: List<String> = emptyList(),
    /** Opens whatever the first one is about. */
    onAlertTap: () -> Unit = {},
    /** Yellow tag on the Settings tile when a watched setting is off ("Ringer is off", "2 to check"). */
    settingsTag: String? = null,
    /** The bar that's always there (but for a ringing alarm, below): alarms on, with the next one, or off. */
    alarms: AlarmBar = AlarmBar.None,
    onAlarms: () -> Unit = {},
    /** The alarm or timer ringing right now: takes the alerts' place, and opens its Stop page. */
    ringing: String? = null,
    onRinging: () -> Unit = {},
    /** The family's background photo, instead of the theme's background. */
    photo: ImageBitmap? = null,
) {
    val groups = remember(unread) { groupUnread(unread) }
    val zone = ZoneId.systemDefault()
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .then(if (photo != null) Modifier.photoGround(photo) else Modifier.background(Palette.HomeGround))
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
    // How many people fit on home while the tiles keep at least ~90 dp rows. Rough sizes measured
    // on an A54-shaped emulator: clock 112, card header + "See all" 90, a person 74, the next
    // event 98, or 50 squeezed to one line, which it is with 2+ people new, the alarm bar 72.
    val hasEvent = !events.isNullOrEmpty()
    val eventLines = if (groups.size > 1) 1 else 2
    // With several unread, names stay beside their times and cut off if long. The budget below doesn't
    // count the height this saves, so it goes to the tiles rather than to more people or events.
    val oneLineEvents = unread.size > 1
    val budget = maxHeight - 112.dp - 90.dp - TILE_ROW_RESERVE * 2 - 12.dp - 12.dp * 3 -
        (if (hasEvent) (if (eventLines == 1) 50.dp else 98.dp) else 0.dp) - when {
            ringing != null -> RINGING_HEIGHT
            else -> alertHeight(alerts) + 72.dp
        }
    val maxRows = (budget / 74.dp).toInt().coerceIn(1, MAX_UNREAD)
    // Room left once the people are shown (no "See all" bar frees ~53 dp) goes to more events:
    // "Coming up" with 2 events costs ~88 dp more than one event, with 3 ~150.
    val spare = budget - 74.dp * minOf(groups.size, maxRows) + (if (groups.size <= maxRows) 53.dp else 0.dp)
    val eventCount = when {
        events.isNullOrEmpty() -> 0
        spare >= 150.dp -> 3
        spare >= 88.dp -> 2
        else -> 1
    }.coerceAtMost(events?.size ?: 0)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Clock(now, zone, weather, onClockTap, onWeatherTap, onDateTaps, onPhoto = photo != null)
        if (ringing != null) RingingCard(ringing, onRinging)
        else {
            if (alerts.isNotEmpty()) AlertLine(alerts, onAlertTap)
            AlarmsLine(alarms, now, zone, short = groups.isNotEmpty(), onAlarms)
        }
        if (groups.isEmpty()) {
            // Nothing new: the calendar gets the room instead.
            // 3 events fit unless an alert or a ringing alarm takes their room: ~150 dp spare for the third.
            val quietEvents = if ((alerts.isEmpty() && ringing == null) || budget >= 150.dp) 3 else 2
            if (!events.isNullOrEmpty()) ComingUp(now, zone, events.take(quietEvents), onEvent)
        } else {
            // As many people as fit (see maxRows), then "See all".
            NewCard(now, zone, groups, unread.size, maxRows, onUnread, onSeeAll)
            // The next event always keeps its spot; the tiles get shorter instead.
            if (eventCount > 1) ComingUp(now, zone, events!!.take(eventCount), onEvent, oneLine = oneLineEvents)
            else if (eventCount == 1) NextEvent(now, zone, events!!.first(), onEvent, compact = oneLineEvents)
        }
        TileGrid(tiles, unread, settingsTag, onTile, Modifier.weight(1f))
    }
    }
}

/** Darkens a photo enough for white words on even a white one; most at the top, behind the time and date. */
private val photoShade = Brush.verticalGradient(0f to Color(0x99000000), 0.25f to Color(0x99000000), 0.45f to Color(0x59000000), 1f to Color(0x59000000))

/** [photo] filling the whole space (its edges cut off if the shape differs), darkened. */
internal fun Modifier.photoGround(photo: ImageBitmap): Modifier =
    clipToBounds()
        .paint(BitmapPainter(photo), sizeToIntrinsics = false, contentScale = ContentScale.Crop)
        .background(photoShade)

@Composable
private fun Clock(now: Long, zone: ZoneId, weather: Weather?, onClockTap: () -> Unit, onWeatherTap: (() -> Unit)?, onDateTaps: () -> Unit, onPhoto: Boolean) {
    // On a photo: white in every theme, with a soft shadow, whatever the picture is.
    val strong = if (onPhoto) Color.White else Palette.HomeText
    val soft = if (onPhoto) Color.White else Palette.HomeSoft
    val style = if (onPhoto) LocalTextStyle.current.copy(shadow = Shadow(Color.Black, blurRadius = 12f)) else LocalTextStyle.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The time is a button: alarms and timer.
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .bigTap(RoundedCornerShape(16.dp), Color.Transparent, pressed = Palette.Card) { onClockTap() }
                    .padding(horizontal = 4.dp),
            ) {
                Text(TimeText.clock(now, zone), color = strong, style = style, fontSize = 64.sp, fontWeight = FontWeight.Bold, lineHeight = 66.sp, maxLines = 1, softWrap = false)
                Text(
                    TimeText.amPm(now, zone), color = soft, style = style, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                )
            }
            // The spacer takes all the slack, so the weather keeps its full width.
            Spacer(Modifier.weight(1f).width(8.dp))
            if (weather != null) {
                // A button when family picked a weather app in Setup; otherwise just text.
                val tap = if (onWeatherTap != null) {
                    Modifier.bigTap(RoundedCornerShape(16.dp), Color.Transparent, pressed = Palette.Card) { onWeatherTap() }.padding(horizontal = 6.dp, vertical = 2.dp)
                } else Modifier
                Column(horizontalAlignment = Alignment.End, modifier = tap) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(weather.sky.vector(), contentDescription = null, tint = if (onPhoto) Color.White else Palette.HomeIcon, modifier = Modifier.size(34.dp))
                        Text("${weather.temp}°", color = strong, style = style, fontSize = 36.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp, maxLines = 1, softWrap = false)
                    }
                    Text(weather.words, color = soft, style = style, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text(
            TimeText.date(now, zone), color = soft, style = style, fontSize = 26.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier
                .secretTaps(SETUP_TAPS, SETUP_TAPS_MS, onDateTaps)
                .padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun NewCard(
    now: Long,
    zone: ZoneId,
    groups: List<UnreadGroup>,
    total: Int,
    maxRows: Int,
    onOpen: (Unread) -> Unit,
    onSeeAll: () -> Unit,
) {
    // One flat card: a slim header, rows split by thin lines, and "See all" as its bottom edge.
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Round22)
            .background(Palette.Card, Round22)
            .border(2.dp, Palette.CardBorder, Round22),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(12.dp).background(Palette.Accent, CircleShape))
            Text("$total NEW", color = Palette.Soft, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        }
        groups.take(maxRows).forEachIndexed { i, g ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(2.dp).background(Palette.CardBorder))
            UnreadRow(now, zone, g, onOpen, flat = true)
        }
        if (groups.size > maxRows) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .bigTap(RoundedCornerShape(0.dp), Palette.SeeAll, pressed = Palette.Pressed) { onSeeAll() },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("See all recent messages", color = Palette.Text, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(30.dp))
            }
        }
    }
}

/**
 * One person's new messages or missed calls: name, count, time, and up to two lines of the
 * latest message. Tapping opens the chat or the call log. [flat] rows sit inside the home card;
 * otherwise (the See-all list) each row is its own card.
 */
@Composable
fun UnreadRow(now: Long, zone: ZoneId, g: UnreadGroup, onOpen: (Unread) -> Unit, flat: Boolean = false) {
    val u = g.latest
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .bigTap(if (flat) RoundedCornerShape(0.dp) else Round16, if (flat) Palette.Card else Palette.Card) { onOpen(u) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.padding(top = 2.dp).size(48.dp).background(avatarColor(u.pkg), CircleShape), contentAlignment = Alignment.Center) {
            if (u.voicemail) {
                Icon(Icons.Outlined.Voicemail, contentDescription = null, tint = Palette.Bg, modifier = Modifier.size(28.dp))
            } else if (u.missedCall) {
                Icon(Icons.Outlined.Call, contentDescription = null, tint = Palette.Bg, modifier = Modifier.size(26.dp))
            } else if (cleanName(u.from).firstOrNull()?.isLetter() == true) {
                Text(cleanName(u.from).take(1).uppercase(), color = Palette.Bg, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            } else {
                // Not a saved contact (just a number): a person icon instead of "(" or a digit.
                Icon(Icons.Outlined.Person, contentDescription = null, tint = Palette.Bg, modifier = Modifier.size(28.dp))
            }
        }
        val line = when {
            u.missedCall && g.count > 1 -> "${g.count} missed calls"
            u.missedCall -> "Missed call"
            u.text.isNotBlank() -> u.text
            else -> appWord(u.pkg)
        }
        val canCall = u.missedCall && (u.callBack != null || u.number != null)
        // On home, a missed call puts an icon-only Call button at the right edge.
        val callAtRight = flat && canCall
        val ago = TimeText.ago(now, u.time, zone)
        // Name and time share the top line when they fit; a long name or number gets the whole
        // line and the time moves beside the message (on home, so every row stays 2 lines and
        // 3 people fit, Adam 2026-12-04) or under it (See all, where the name may wrap).
        val name = cleanName(u.from)
        val nameStyle = TextStyle(fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
        val timeStyle = TextStyle(fontSize = 20.sp)
        val measurer = rememberTextMeasurer()
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
            val badgeW = if (g.count > 1) 44.dp else 0.dp
            val nameW = with(LocalDensity.current) { measurer.measure(name, nameStyle, softWrap = false).size.width.toDp() }
            val timeW = with(LocalDensity.current) { measurer.measure(ago, timeStyle, softWrap = false).size.width.toDp() }
            val timeOnTop = nameW + badgeW + 12.dp + timeW <= maxWidth
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            name, color = Palette.Text, style = nameStyle,
                            maxLines = if (timeOnTop || flat) 1 else 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (g.count > 1) {
                            Text(
                                g.count.toString(), color = Palette.OnAccent, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .background(Palette.Accent, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 9.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (timeOnTop) Text(ago, color = Palette.Muted, style = timeStyle, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 12.dp))
                }
                if (flat && !timeOnTop) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(line, color = Palette.Soft, fontSize = 21.sp, lineHeight = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(TimeText.agoShort(now, u.time, zone), color = Palette.Muted, style = timeStyle, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 10.dp))
                } else Text(line, color = Palette.Soft, fontSize = 21.sp, lineHeight = 26.sp, maxLines = if (flat) 1 else 2, overflow = TextOverflow.Ellipsis)
                if (!timeOnTop && !flat) Text(ago, color = Palette.Muted, style = timeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!flat && canCall) Box(Modifier.padding(top = 8.dp)) { CallBack(u, "Call back") }
            }
        }
        if (callAtRight) Box(Modifier.align(Alignment.CenterVertically)) { CallBack(u, null) }
    }
}

/** Drops the invisible direction marks that messaging apps wrap around names and numbers. */
private fun cleanName(s: String) = s.filterNot { it in "\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069" }.trim()

/** Set by MainActivity: shows "Call …?" for a missed call, then rings it. */
val LocalCallBack = androidx.compose.runtime.staticCompositionLocalOf<(Unread) -> Unit> { {} }

/** After "Call …?": rings the number straight away when allowed, else the app's own call-back action. False if neither would start. */
fun placeCallBack(context: android.content.Context, u: Unread, whatsApp: Boolean = false): Boolean {
    val number = u.number
    return if (number != null) app.waynephone.data.Calls.call(context, number, whatsApp)
    else u.callBack?.let { AppLauncher.send(it) } ?: false
}

@Composable
private fun CallBack(u: Unread, label: String?) {
    val onCallBack = LocalCallBack.current
    val green = Palette.tile(TileColor.GREEN)
    Row(
        Modifier
            .heightIn(min = 52.dp)
            .bigTap(RoundedCornerShape(16.dp), green.fill, border = green.border) { onCallBack(u) }
            // Icon only (on home): a square green phone button, so the caller's number fits.
            .then(if (label == null) Modifier.widthIn(min = 64.dp) else Modifier)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(Icons.Outlined.Call, contentDescription = "Call", tint = green.ink, modifier = Modifier.size(if (label == null) 30.dp else 24.dp))
        if (label != null) Text(label, color = Palette.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun avatarColor(pkg: String): Color {
    val c = LocalContext.current
    return when {
        pkg == Defaults.WHATSAPP -> Palette.WhatsApp
        Defaults.isSms(c, pkg) -> Palette.Sms
        Defaults.isDialer(c, pkg) || pkg == Defaults.PHONE_SERVICE -> Palette.Call
        else -> Palette.OtherApp
    }
}

@Composable
private fun appWord(pkg: String): String {
    val c = LocalContext.current
    return when {
        pkg == Defaults.WHATSAPP -> "WhatsApp"
        pkg == Defaults.MESSENGER -> "Messenger"
        Defaults.isSms(c, pkg) -> "Text"
        else -> app.waynephone.AppLauncher.label(c, pkg)
    }
}

/** Rough height of [AlertLine] for the home layout budget: one line ~70 dp, ~27 dp per extra line. */
private fun alertHeight(alerts: List<String>): Dp = when {
    alerts.isEmpty() -> 0.dp
    else -> 70.dp + (if (alerts.first().length > 21) 27.dp else 0.dp) + (if (alerts.size > 1) 26.dp else 0.dp)
}

private val RINGING_HEIGHT = 108.dp

@Composable
private fun RingingCard(title: String, onTap: () -> Unit) {
    val orange = Palette.tile(TileColor.ORANGE)
    Column(
        Modifier
            .fillMaxWidth()
            .height(RINGING_HEIGHT - 12.dp)
            .bigTap(Round22, orange.mark, pressed = orange.border) { onTap() }
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = Color.Black, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("Ringing. Tap here to stop it", color = Color.Black, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Something Wayne or family should see to (a missed alarm, a lost permission). Settings go on their tile instead. */
@Composable
private fun AlertLine(alerts: List<String>, onTap: () -> Unit) {
    // The most serious change in full (it may wrap), then "and 1 more" when there are others,
    // rather than one joined line that gets cut off.
    BarLine(Icons.Outlined.Info, alerts.first(), if (alerts.size > 1) "and ${alerts.size - 1} more" else null, onTap)
}

/** What the alarm bar on home says. */
sealed interface AlarmBar {
    /** No alarms set up. */
    data object None : AlarmBar
    data object Off : AlarmBar
    data class On(val next: NextRing) : AlarmBar
}

/**
 * Whether his alarms are on, and when the next one rings. Off is in the warning color: he may be counting on one.
 * [short] puts it all on one line, to leave room for new messages.
 */
@Composable
private fun AlarmsLine(bar: AlarmBar, now: Long, zone: ZoneId, short: Boolean, onTap: () -> Unit) {
    val off = bar == AlarmBar.Off
    val ink = if (off) Palette.OnAccent else Palette.Text
    val title = when (bar) {
        AlarmBar.None -> "No alarms set"
        AlarmBar.Off -> "Alarms off"
        is AlarmBar.On -> "Alarms on"
    }
    val more = when (bar) {
        AlarmBar.None -> "Tap to add one"
        AlarmBar.Off -> "Tap to turn on"
        is AlarmBar.On -> {
            val time = TimeText.ring(bar.next.at, now, zone)
            if (short) time.replaceFirstChar { it.uppercase() }
            else "Next: $time" + if (bar.next.alarm.named) ", ${bar.next.alarm.name}" else ""
        }
    }
    val moreInk = if (off) Palette.OnAccent else Palette.Soft
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (short) 60.dp else 72.dp)
            .bigTap(Round22, if (off) Palette.Accent else Palette.Card, border = if (off) Palette.Accent else Palette.CardBorder) { onTap() }
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            if (off) Icons.Outlined.AlarmOff else Icons.Outlined.Alarm, contentDescription = null,
            tint = if (off) Palette.OnAccent else Palette.Blue, modifier = Modifier.size(28.dp),
        )
        if (short) {
            Text(title, color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            // Shrinks a little rather than cut off a time ("Wednesday 10:30 AM").
            androidx.compose.foundation.text.BasicText(
                more, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = moreInk, fontSize = 20.sp, textAlign = TextAlign.End),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = 20.sp, stepSize = 1.sp),
            )
        } else Column(Modifier.weight(1f)) {
            Text(title, color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp, maxLines = 1)
            Text(more, color = moreInk, fontSize = 20.sp, lineHeight = 25.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The bar under the clock. */
@Composable
private fun BarLine(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, more: String?, onTap: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .bigTap(Round22, Palette.Card, border = Palette.CardBorder) { onTap() }
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Palette.Blue, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                lineHeight = 27.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (more != null) Text(more, color = Palette.Muted, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun NextEvent(now: Long, zone: ZoneId, e: Event, onEvent: (Event) -> Unit, compact: Boolean = false) {
    val whenText = TimeText.event(e.begin, e.allDay, now, zone)
    Row(
        Modifier
            .fillMaxWidth()
            .background(Palette.Card, Round22)
            .padding(horizontal = 18.dp, vertical = if (compact) 10.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 14.dp),
    ) {
        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = Palette.Blue, modifier = Modifier.size(if (compact) 28.dp else 32.dp))
        if (compact) {
            // Busy home: when and what on one line, so the tiles below keep their size.
            WhenAndWhatOneLine(whenText, e.title)
        } else WhenAndWhat(whenText, e.title, titleLines = 2)
    }
}

/** An event's name always beside its time, cut off if it's long. */
@Composable
private fun WhenAndWhatOneLine(whenText: String, title: String, modifier: Modifier = Modifier) {
    Text(
        androidx.compose.ui.text.buildAnnotatedString {
            withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.Blue, fontWeight = FontWeight.Bold)) { append(whenText) }
            append("  ")
            append(title)
        },
        modifier, color = Palette.Text, fontSize = 21.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** An event's name beside its time when all of it fits on that line, otherwise on the line below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhenAndWhat(whenText: String, title: String, titleLines: Int, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(whenText, Modifier.alignByBaseline(), color = Palette.Blue, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text(
            title, Modifier.alignByBaseline(), color = Palette.Text, fontSize = 23.sp, lineHeight = 27.sp,
            maxLines = titleLines, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ComingUp(now: Long, zone: ZoneId, events: List<Event>, onEvent: (Event) -> Unit, oneLine: Boolean = false) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Palette.Card, Round22)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(26.dp))
            Text("Coming up", color = Palette.Muted, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        }
        events.forEach { e ->
            val whenText = TimeText.event(e.begin, e.allDay, now, zone)
            val line = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            if (oneLine) WhenAndWhatOneLine(whenText, e.title, line)
            else WhenAndWhat(whenText, e.title, titleLines = 1, line)
        }
    }
}

/** Height kept free for each row of tiles when deciding how many people fit on home. */
private val TILE_ROW_RESERVE = 90.dp

/** A tile name that shrinks a little (down to 19 sp) rather than cut off, e.g. "Messaging" beside a count. */
@Composable
private fun TileLabel(text: String, color: androidx.compose.ui.graphics.Color, maxSp: Int, maxLines: Int) {
    androidx.compose.foundation.text.BasicText(
        text,
        style = TextStyle(color = color, fontSize = maxSp.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 31.sp),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 19.sp, maxFontSize = maxSp.sp, stepSize = 1.sp),
    )
}

@Composable
private fun TileGrid(tiles: List<Tile>, unread: List<Unread>, settingsTag: String?, onTile: (Tile) -> Unit, modifier: Modifier) {
    // Rows of a fixed, generous height sitting at the bottom of the screen (easiest to reach);
    // the space above stays free on a quiet day.
    // With an odd number, the top row has the single tile (on the left), so the bottom
    // rows stay full and Phone and Messaging keep their spots.
    val context = LocalContext.current
    val rows = if (tiles.size % 2 == 1) listOf(tiles.take(1)) + tiles.drop(1).chunked(2) else tiles.chunked(2)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
    // Every row the same height: 128 dp when there's room, otherwise shared evenly (never under 72).
    val rowHeight = ((maxHeight - 12.dp * (rows.size - 1).coerceAtLeast(0)) / rows.size.coerceAtLeast(1)).coerceIn(72.dp, 128.dp)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().height(rowHeight), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t ->
                    // Voicemail (often posted by Android's phone service) counts on the Phone tile.
                    val apps = t.allPackages()
                    val badge = unread.count { it.pkg in apps || (it.voicemail && apps.any { p -> Defaults.isDialer(context, p) }) }
                    TileButton(t, badge, settingsTag.takeIf { t.kind == TileKind.SETTINGS }, onTile, Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    }
}

@Composable
private fun TileButton(t: Tile, badge: Int, tag: String?, onTile: (Tile) -> Unit, modifier: Modifier) {
    val colors = Palette.tile(t.color)
    Box(
        modifier
            .fillMaxHeight()
            .heightIn(min = 72.dp)
            .bigTap(Round22, colors.fill, pressed = colors.border, border = colors.border) { onTile(t) },
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 8.dp)) {
            // Shorter rows (a busy home) shrink the picture, never the name, so the label always fits.
            val roomy = maxHeight >= 108.dp
            val iconSize = (maxHeight - 6.dp - 31.dp).coerceIn(26.dp, 46.dp)
            val short = maxHeight < 56.dp
            if (tag != null) TaggedTile(t, tag, colors, tight = maxHeight < 68.dp)
            else if (short) {
                // Very busy home: small picture beside the name, one line.
                // The count takes the picture's place, so it never covers the name.
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    if (badge > 0) CountBadge(badge, 30.dp)
                    else Icon(t.icon.vector(), contentDescription = null, tint = colors.ink, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.size(6.dp))
                    TileLabel(t.label, colors.label, 24, 1)
                }
            } else Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(t.icon.vector(), contentDescription = null, tint = colors.ink, modifier = Modifier.size(iconSize))
                Spacer(Modifier.size(if (roomy) 6.dp else 2.dp))
                TileLabel(t.label, colors.label, 26, if (roomy) 2 else 1)
            }
            if (badge > 0 && !short) Box(Modifier.align(Alignment.TopEnd)) { CountBadge(badge, if (roomy) 38.dp else 30.dp) }
        }
    }
}

/** The Settings tile with a setting off: picture and name on one line, the yellow [tag] under it. */
@Composable
private fun TaggedTile(t: Tile, tag: String, colors: Palette.TileColors, tight: Boolean) {
    // Hi-fi's orange tile is the accent color itself, so the tag flips to dark there.
    val flip = colors.fill == Palette.Accent
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (tight) 1.dp else 5.dp, Alignment.CenterVertically),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(t.icon.vector(), contentDescription = null, tint = colors.ink, modifier = Modifier.size(if (tight) 24.dp else 30.dp))
            Text(
                t.label, color = colors.label, fontSize = if (tight) 22.sp else 26.sp, lineHeight = if (tight) 26.sp else 31.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        androidx.compose.foundation.text.BasicText(
            tag,
            Modifier
                .background(if (flip) Palette.OnAccent else Palette.Accent, RoundedCornerShape(12.dp))
                .padding(horizontal = 7.dp, vertical = if (tight) 2.dp else 4.dp),
            style = TextStyle(color = if (flip) Palette.Accent else Palette.OnAccent, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 17.sp, maxFontSize = 20.sp, stepSize = 1.sp),
        )
    }
}

@Composable
private fun CountBadge(count: Int, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(Palette.Accent, CircleShape), contentAlignment = Alignment.Center) {
        Text(count.toString(), color = Palette.OnAccent, fontSize = 21.sp, fontWeight = FontWeight.Bold)
    }
}
