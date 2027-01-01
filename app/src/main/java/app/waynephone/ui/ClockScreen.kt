package app.waynephone.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.AppLauncher
import app.waynephone.TileColor
import app.waynephone.TimeText
import app.waynephone.data.AlarmDays
import app.waynephone.data.AlarmHealth
import app.waynephone.data.AlarmMath
import app.waynephone.data.AlarmProblem
import app.waynephone.data.AlarmStore
import app.waynephone.data.RingService
import app.waynephone.data.WayneAlarm
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

/** Timer lengths the − and + buttons step through, in minutes. */
private val STEPS = listOf(1, 2, 3, 5, 10, 15, 20, 25, 30, 45, 60, 90, 120)

private enum class ClockTab { ALARMS, TIMER }

/** What the Alarms tab is showing instead of the list. */
private sealed interface AlarmStep {
    data class Edit(val alarm: WayneAlarm, val isNew: Boolean) : AlarmStep
    data class TypeName(val alarm: WayneAlarm, val isNew: Boolean) : AlarmStep
    data class Repeat(val alarm: WayneAlarm, val isNew: Boolean) : AlarmStep
    data class ConfirmOff(val alarm: WayneAlarm) : AlarmStep
    data class ConfirmDelete(val alarm: WayneAlarm) : AlarmStep
    data class Saved(val alarm: WayneAlarm) : AlarmStep
}

/**
 * Tapping the time on home: WayneUI's own alarms (up to six) and a timer, on two tabs. Opens on
 * Alarms. Wayne can change alarms, but nothing changes by accident: an alarm changes only on
 * "Save alarm", and turning one off or deleting it asks first.
 */
@Composable
fun ClockScreen(now: Long, onHome: () -> Unit = {}) {
    val context = LocalContext.current
    val changes by AlarmStore.changes.collectAsState()
    val alarms = remember(changes) { AlarmStore.alarms(context).sortedBy { it.minuteOfDay } }
    var tab by remember { mutableStateOf(ClockTab.ALARMS) }
    var step by remember { mutableStateOf<AlarmStep?>(null) }
    // Kept here so he comes back to the same alarms after changing one.
    var page by remember { mutableIntStateOf(0) }
    remember(step, page) { TapGuard.hold() }
    // Missed alarms stay, here and on home, until Wayne taps OK on them.
    val missed = remember(changes) { AlarmStore.missed(context) }
    // The page shifts when the card comes or goes; also, a double tap on OK mustn't clear ones he hasn't seen.
    remember(missed) { TapGuard.hold() }
    LaunchedEffect(missed) { if (missed.isNotEmpty()) tab = ClockTab.ALARMS }

    var problems by remember { mutableStateOf(emptyList<AlarmProblem>()) }
    var grants by remember { mutableIntStateOf(0) }
    LaunchedEffect(changes, grants) {
        while (true) { problems = AlarmHealth.problems(context); delay(2_000) }
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { grants++ }
    val fix: (AlarmProblem) -> Unit = { p ->
        if (p == AlarmProblem.NOTIFICATIONS && AlarmHealth.needsNotificationPermission(context)) {
            askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else if (!AppLauncher.start(context, AlarmHealth.fix(context, p))) {
            AppLauncher.start(context, Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }

    val orange = Palette.tile(TileColor.ORANGE)
    val teal = Palette.tile(TileColor.TEAL)

    Column(
        Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (val s = step) {
            is AlarmStep.Edit -> AlarmEditor(
                s.alarm, s.isNew, orange,
                onName = { step = AlarmStep.TypeName(it, s.isNew) },
                onRepeat = { step = AlarmStep.Repeat(it, s.isNew) },
                onSave = { AlarmStore.save(context, it); step = AlarmStep.Saved(it) },
                onDelete = { step = AlarmStep.ConfirmDelete(s.alarm) },
            )
            is AlarmStep.TypeName -> NamePage(s.alarm, orange) { name -> step = AlarmStep.Edit(s.alarm.copy(name = name), s.isNew) }
            is AlarmStep.Repeat -> RepeatPage(s.alarm, orange) { step = AlarmStep.Edit(it, s.isNew) }
            is AlarmStep.ConfirmOff -> Confirm(
                "Turn off ${nameOrThis(s.alarm)}?", "It won't ring until it's turned on again.",
                yes = "Turn off", no = "Keep it on", orange,
                onYes = { AlarmStore.save(context, s.alarm.copy(on = false)); step = null },
                onNo = { step = null },
            )
            is AlarmStep.ConfirmDelete -> Confirm(
                "Delete ${nameOrThis(s.alarm)}?", "${AlarmMath.summary(s.alarm)}. It won't ring again.",
                yes = "Delete", no = "Keep it", orange,
                onYes = { AlarmStore.delete(context, s.alarm.slot); step = null },
                onNo = { step = AlarmStep.Edit(s.alarm, isNew = false) },
            )
            is AlarmStep.Saved -> {
                LaunchedEffect(s) { delay(2_500); step = null }
                Done(Icons.Outlined.Alarm, orange.mark, "Alarm saved", (if (s.alarm.named) "${s.alarm.name}\n" else "") + AlarmMath.summary(s.alarm))
            }
            null -> {
                ClockHeader(now)
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (tab) {
                        ClockTab.ALARMS -> AlarmsTab(
                            now, alarms, missed, problems, page, orange, fix,
                            onPage = { page = it },
                            onSeen = { AlarmStore.clearMissed(context, it) },
                            onOpen = { step = AlarmStep.Edit(it, isNew = false) },
                            onToggle = { a -> if (a.on) step = AlarmStep.ConfirmOff(a) else AlarmStore.save(context, a.copy(on = true)) },
                            onAdd = { slot -> step = AlarmStep.Edit(WayneAlarm(slot, 8, 0, AlarmMath.NO_NAME, AlarmDays.EVERY_DAY, true), isNew = true) },
                        )
                        ClockTab.TIMER -> TimerTab(teal, onHome)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TabButton("Alarms", Icons.Outlined.Alarm, orange, tab == ClockTab.ALARMS, Modifier.weight(1f)) { tab = ClockTab.ALARMS }
                    TabButton("Timer", Icons.Outlined.Timer, teal, tab == ClockTab.TIMER, Modifier.weight(1f)) { tab = ClockTab.TIMER }
                }
            }
        }
    }
}

@Composable
private fun ClockHeader(now: Long) {
    val zone = ZoneId.systemDefault()
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(horizontal = 6.dp)) {
        Text(TimeText.clock(now, zone), color = Palette.Text, fontSize = 54.sp, fontWeight = FontWeight.Bold, lineHeight = 56.sp)
        Text(TimeText.amPm(now, zone), color = Palette.Soft, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
    }
}

@Composable
private fun ColumnScope.AlarmsTab(
    now: Long,
    alarms: List<WayneAlarm>,
    missed: List<String>,
    problems: List<AlarmProblem>,
    page: Int,
    orange: Palette.TileColors,
    fix: (AlarmProblem) -> Unit,
    onPage: (Int) -> Unit,
    onSeen: (List<String>) -> Unit,
    onOpen: (WayneAlarm) -> Unit,
    onToggle: (WayneAlarm) -> Unit,
    onAdd: (Int) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val p = problems.firstOrNull()
    if (missed.isNotEmpty()) {
        // In place of the problem card or "Next" line, so the alarms still fit below.
        MissedCard(missed, Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), onSeen)
    } else if (p != null) {
        // One problem at a time, with its fix; the next shows once it's sorted.
        Column(
            Modifier.fillMaxWidth().background(Palette.AccentBg, RoundedCornerShape(20.dp))
                .border(2.dp, Palette.Accent, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(28.dp))
                Column(Modifier.weight(1f)) {
                    Text("Alarms may not ring", color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(p.text, color = Palette.Soft, fontSize = 20.sp, lineHeight = 24.sp)
                }
            }
            BigButton("Fix this", Palette.Accent, Palette.Accent, Palette.OnAccent) { fix(p) }
        }
    } else {
        val next = alarms.filter { it.on }.minByOrNull { AlarmMath.next(it, ZonedDateTime.now(zone)) }
        val line = when {
            alarms.isEmpty() -> "No alarms set"
            next == null -> "All alarms are off"
            else -> {
                val at = AlarmMath.next(next, ZonedDateTime.now(zone))
                val day = TimeText.day(at.toLocalDate(), ZonedDateTime.now(zone).toLocalDate()).let { if (it == "Today" || it == "Tomorrow") it.lowercase() else it }
                "Next: ${if (next.named) "${next.name}, " else ""}$day ${TimeText.time(at.toLocalTime())}"
            }
        }
        Text(line, color = Palette.Soft, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 27.sp, modifier = Modifier.padding(horizontal = 6.dp))
    }
    // All on one page, or three at a time while a card above takes the room.
    val pages = AlarmMath.pages(alarms.size, card = missed.isNotEmpty() || p != null)
    val current = page.coerceIn(0, pages - 1)
    val shown = if (pages == 1) alarms else alarms.drop(current * AlarmMath.ROOMY).take(AlarmMath.ROOMY)
    if (shown.isNotEmpty()) {
        Column(Modifier.fillMaxWidth().background(Palette.AlarmList, RoundedCornerShape(20.dp))) {
            shown.forEachIndexed { i, a ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(2.dp).background(Palette.AlarmPanelLine))
                AlarmRow(a, orange, short = alarms.size > AlarmMath.ROOMY, onOpen = { onOpen(a) }, onToggle = { onToggle(a) })
            }
        }
    }
    val free = AlarmMath.freeSlot(alarms)
    if (pages > 1 || free != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (current > 0) BigButton("‹  Back", Palette.Card, Palette.CardBorder, Palette.Text, Modifier.weight(1f)) { onPage(current - 1) }
            if (current < pages - 1) BigButton("More  ›", Palette.Card, Palette.CardBorder, Palette.Text, Modifier.weight(1f)) { onPage(current + 1) }
            if (free != null) BigButton("Add alarm", Palette.Card, Palette.CardBorder, orange.mark, Modifier.weight(1f), icon = Icons.Filled.Add) { onAdd(free) }
        }
    }
}

/** What was missed, by name and time. OK clears the ones listed; if there were more, they show next. */
@Composable
private fun MissedCard(missed: List<String>, today: LocalDate, onSeen: (List<String>) -> Unit) {
    val shown = AlarmMath.missedShown(missed)
    Column(
        Modifier.fillMaxWidth().background(Palette.AccentBg, RoundedCornerShape(20.dp))
            .border(2.dp, Palette.Accent, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column {
            Text(if (missed.size > 1) "Missed alarms" else "Missed alarm", color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            shown.forEach { Text(AlarmMath.missedText(it, today), color = Palette.Text, fontSize = 20.sp, lineHeight = 24.sp) }
            if (missed.size > shown.size) Text("and ${missed.size - shown.size} more", color = Palette.Soft, fontSize = 20.sp, lineHeight = 24.sp)
        }
        BigButton("OK", Palette.Accent, Palette.Accent, Palette.OnAccent) { onSeen(shown) }
    }
}

@Composable
private fun AlarmRow(a: WayneAlarm, orange: Palette.TileColors, short: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val ink = if (a.on) Palette.Text else Palette.Muted
    Row(Modifier.fillMaxWidth().heightIn(min = if (short) 72.dp else 96.dp).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        // Tapping the time and name opens Set alarm.
        Column(
            Modifier.weight(1f).bigTap(RoundedCornerShape(18.dp), Color.Transparent) { onOpen() }.padding(horizontal = 16.dp, vertical = if (short) 4.dp else 10.dp),
        ) {
            if (a.repeats) {
                Text(AlarmMath.everyText(a), color = ink, fontSize = if (short) 26.sp else 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp, maxLines = 1)
            } else Row(verticalAlignment = Alignment.Bottom) {
                Text("%d:%02d".format((a.hour + 11) % 12 + 1, a.minute), color = ink, fontSize = if (short) 30.sp else 34.sp, fontWeight = FontWeight.Bold, lineHeight = if (short) 34.sp else 36.sp)
                Text(if (a.hour < 12) "AM" else "PM", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, bottom = 3.dp))
                // Shorter rows, for more than three alarms: the days go beside the time.
                if (short) Text(a.days.label, color = Palette.Muted, fontSize = 20.sp, maxLines = 1, modifier = Modifier.padding(start = 10.dp, bottom = 3.dp))
            }
            // A repeating alarm's hours, in place of "Alarm" when it has no name and in place of the days when it has.
            val hours = if (a.repeats) AlarmMath.hours(a).replaceFirstChar { it.uppercase() } else null
            Text(if (a.named || hours == null) a.name else hours, color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = if (short) 26.sp else TextUnit.Unspecified)
            if (!short) Text(if (a.named && hours != null) hours + (if (a.days == AlarmDays.EVERY_DAY) "" else ", ${a.days.label.lowercase()}") else a.days.label, color = Palette.Muted, fontSize = 20.sp, maxLines = 2)
        }
        val shape = RoundedCornerShape(16.dp)
        Text(
            if (a.on) "On" else "Off", fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            color = if (a.on) Palette.Bg else Palette.Muted,
            modifier = Modifier
                .width(88.dp)
                .heightIn(min = 60.dp)
                .bigTap(shape, if (a.on) orange.mark else Palette.Bg, pressed = orange.border, border = if (a.on) null else Palette.CardBorder) { onToggle() }
                .padding(vertical = 16.dp),
        )
    }
}

@Composable
private fun ColumnScope.AlarmEditor(
    start: WayneAlarm,
    isNew: Boolean,
    orange: Palette.TileColors,
    onName: (WayneAlarm) -> Unit,
    onRepeat: (WayneAlarm) -> Unit,
    onSave: (WayneAlarm) -> Unit,
    onDelete: () -> Unit,
) {
    var a by remember(start) { mutableStateOf(start) }
    Title(if (isNew) "New alarm" else "Set alarm", Icons.Outlined.Alarm, orange.mark)
    Column(
        Modifier.fillMaxWidth().background(Palette.AlarmPanel, RoundedCornerShape(22.dp))
            .border(2.dp, Palette.AlarmPanelLine, RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val h12 = (a.hour + 11) % 12 + 1
        Stepper(h12.toString(), "hour", orange,
            onLess = { a = a.copy(hour = if (a.hour % 12 == 0) a.hour + 11 else a.hour - 1) },
            onMore = { a = a.copy(hour = if (a.hour % 12 == 11) a.hour - 11 else a.hour + 1) })
        Stepper("%02d".format(a.minute), "minutes", orange,
            onLess = { a = a.copy(minute = if (a.minute % 5 != 0) a.minute / 5 * 5 else (a.minute + 55) % 60) },
            onMore = { a = a.copy(minute = (a.minute / 5 * 5 + 5) % 60) })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Choice("AM", a.hour < 12, orange, Modifier.weight(1f)) { if (a.hour >= 12) a = a.copy(hour = a.hour - 12) }
            Choice("PM", a.hour >= 12, orange, Modifier.weight(1f)) { if (a.hour < 12) a = a.copy(hour = a.hour + 12) }
        }
    }
    // Side by side, so the page still fits: each opens a page of its own.
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PageButton(if (a.named) a.name else "Add a name", orange, Modifier.weight(1f)) { onName(a) }
        PageButton(if (a.repeats) AlarmMath.everyText(a) else "Once a day", orange, Modifier.weight(1f)) { onRepeat(a) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AlarmDays.entries.forEach { d -> Choice(d.label, a.days == d, orange, Modifier.weight(1f), small = true) { a = a.copy(days = d) } }
    }
    Spacer(Modifier.weight(1f))
    BigButton("Save alarm", orange.mark, orange.border, Palette.Bg) { onSave(a.copy(on = true)) }
    if (!isNew) BigButton("Delete alarm", Palette.Bg, Palette.CardBorder, Palette.Danger) { onDelete() }
}

/** A choice on the alarm page that's made on another page. */
@Composable
private fun PageButton(text: String, orange: Palette.TileColors, modifier: Modifier, onTap: () -> Unit) {
    Box(
        modifier.height(72.dp).bigTap(RoundedCornerShape(18.dp), Palette.Card, border = Palette.CardBorder) { onTap() }.padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = orange.mark, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Once a day, or every few hours from the alarm's time until a last ring. */
@Composable
private fun ColumnScope.RepeatPage(alarm: WayneAlarm, orange: Palette.TileColors, onDone: (WayneAlarm) -> Unit) {
    var a by remember { mutableStateOf(alarm) }
    // From the first ring to the last, in hours; at first a waking day. Kept while the hours apart change.
    var span by remember { mutableIntStateOf(if (alarm.repeats) alarm.every * (alarm.rings - 1) else 12) }
    fun every(hours: Int) { a = AlarmMath.repeating(a, hours, span) }
    fun rings(n: Int) { a = a.copy(rings = n); span = a.every * (n - 1) }
    Title("How often", Icons.Outlined.Alarm, orange.mark)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Choice("Once a day", !a.repeats, orange, Modifier.weight(1f), small = true) { every(0) }
        Choice("Every few hours", a.repeats, orange, Modifier.weight(1f), small = true) { if (!a.repeats) every(4) }
    }
    if (a.repeats) {
        Column(
            Modifier.fillMaxWidth().background(Palette.AlarmPanel, RoundedCornerShape(22.dp))
                .border(2.dp, Palette.AlarmPanelLine, RoundedCornerShape(22.dp)).padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val times = AlarmMath.ringsOn(a, LocalDate.EPOCH).map { TimeText.time(it.toLocalTime()) }
            Stepper(a.every.toString(), if (a.every == 1) "hour apart" else "hours apart", orange,
                onLess = { if (a.every > 1) every(a.every - 1) },
                onMore = { if (a.every < AlarmMath.EVERY_MAX) every(a.every + 1) })
            Stepper(times.last(), "last ring", orange, valueSp = 30,
                onLess = { if (a.rings > 2) rings(a.rings - 1) },
                onMore = { if (a.rings < AlarmMath.maxRings(a.every)) rings(a.rings + 1) })
            Text(
                if (times.size > 8) "Rings ${times.size} times, from ${times.first()} to ${times.last()}" else "Rings at ${times.dropLast(1).joinToString(", ")} and ${times.last()}",
                color = Palette.Text, fontSize = 22.sp, lineHeight = 28.sp,
            )
        }
    } else {
        Text("Rings at ${RingService.timeOf(a)}", color = Palette.Soft, fontSize = 24.sp, modifier = Modifier.padding(horizontal = 6.dp))
    }
    Spacer(Modifier.weight(1f))
    BigButton("Done", orange.mark, orange.border, Palette.Bg) { onDone(a) }
}

/**
 * Tapping the alarm bar on home: all alarms off or back on, saying which. Off is the careful one, so there
 * the big bright button keeps them on, and a small one at the top goes to the alarms page instead.
 */
@Composable
fun AlarmSwitchScreen(turnOn: Boolean, onEdit: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val orange = Palette.tile(TileColor.ORANGE)
    val list = remember(turnOn) {
        (if (turnOn) AlarmStore.toTurnOn(context) else AlarmStore.alarms(context).filter { it.on }).sortedBy { it.minuteOfDay }
            .joinToString("\n") { a ->
                val time = if (a.repeats) AlarmMath.everyText(a) else RingService.timeOf(a)
                if (a.named) "${a.name}, ${if (a.repeats) time.lowercase() else time}" else time
            }
    }
    Column(
        Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!turnOn) SmallButton("Edit Alarms", orange, Modifier.align(Alignment.End), onEdit)
        if (turnOn) Confirm(
            "Turn alarms on?", list, yes = "Turn on", no = "Keep them off", orange,
            onYes = { AlarmStore.allOn(context); onDone() }, onNo = onDone, brightYes = true,
        ) else Confirm(
            "Turn alarms off?", "These won't ring until you turn them on again:\n\n$list", yes = "Turn off", no = "Keep them on", orange,
            onYes = { AlarmStore.allOff(context); onDone() }, onNo = onDone,
        )
    }
}

/** Small on purpose (Adam), so it stays out of the way of the page's own question. */
@Composable
private fun SmallButton(text: String, orange: Palette.TileColors, modifier: Modifier, onTap: () -> Unit) {
    Box(
        modifier.height(56.dp).bigTap(RoundedCornerShape(16.dp), Palette.Card, border = Palette.CardBorder) { onTap() }.padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = orange.mark, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun NamePage(alarm: WayneAlarm, orange: Palette.TileColors, onDone: (String) -> Unit) {
    // The old name starts out selected, so typing replaces it.
    var typed by remember { mutableStateOf((if (alarm.named) alarm.name else "").let { TextFieldValue(it, TextRange(0, it.length)) }) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val done = { onDone(AlarmMath.savedName(typed.text)) }
    // All at the top, clear of the keyboard.
    Title("Alarm name", Icons.Outlined.Alarm, orange.mark)
    OutlinedTextField(
        value = typed,
        onValueChange = { v ->
            val name = AlarmMath.typedName(v.text)
            typed = if (name == v.text) v else TextFieldValue(name, TextRange(minOf(v.selection.end, name.length)))
        },
        placeholder = { Text("Type a name", color = Palette.Muted, fontSize = 26.sp) },
        singleLine = true,
        textStyle = TextStyle(color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold),
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = orange.mark, unfocusedBorderColor = Palette.CardBorder, cursorColor = orange.mark,
            focusedContainerColor = Palette.Card, unfocusedContainerColor = Palette.Card,
        ),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { done() }),
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp).focusRequester(focus),
    )
    BigButton("Done", orange.mark, orange.border, Palette.Bg) { done() }
}

private fun nameOrThis(a: WayneAlarm) = if (a.named) a.name else "this alarm"

@Composable
private fun ColumnScope.Confirm(
    question: String, detail: String, yes: String, no: String, orange: Palette.TileColors,
    onYes: () -> Unit, onNo: () -> Unit, brightYes: Boolean = false,
) {
    Spacer(Modifier.weight(1f))
    Text(question, color = Palette.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 40.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Text(detail, color = Palette.Soft, fontSize = 24.sp, lineHeight = 30.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.weight(1f))
    // The safe answer is the big bright one.
    if (brightYes) {
        BigButton(yes, orange.mark, orange.border, Palette.Bg) { onYes() }
        BigButton(no, Palette.Bg, Palette.CardBorder, Palette.Text) { onNo() }
    } else {
        BigButton(no, orange.mark, orange.border, Palette.Bg) { onNo() }
        BigButton(yes, Palette.Bg, Palette.CardBorder, Palette.Danger) { onYes() }
    }
}

@Composable
private fun ColumnScope.Done(icon: ImageVector, tint: Color, title: String, detail: String) {
    Spacer(Modifier.weight(1f))
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(96.dp).align(Alignment.CenterHorizontally))
    Text(title, color = Palette.Text, fontSize = 44.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Text(detail, color = Palette.Soft, fontSize = 28.sp, lineHeight = 34.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.weight(1f))
}

@Composable
private fun ColumnScope.TimerTab(teal: Palette.TileColors, onHome: () -> Unit) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val changes by AlarmStore.changes.collectAsState()
    val end = remember(changes) { AlarmStore.timerEnd(context) }
    val paused = remember(changes) { AlarmStore.timerPaused(context) }
    var step by remember { mutableIntStateOf(STEPS.indexOf(10)) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { nowMs = System.currentTimeMillis(); delay(1_000L - nowMs % 1_000L) } }
    // Just started: a big confirmation, then back to home.
    var started by remember { mutableStateOf<Long?>(null) }

    started?.let { at ->
        LaunchedEffect(at) { delay(2_500); started = null; onHome() }
        Done(Icons.Outlined.Timer, teal.mark, "Timer started", "Goes off at ${TimeText.time(at, zone)}")
        return
    }

    Panel("Timer", Icons.Outlined.Timer, teal.mark, Palette.TimerPanel, Palette.TimerPanelLine) {
        if (end > nowMs || paused > 0) {
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(countdown(if (paused > 0) paused else end - nowMs), color = Palette.Text, fontSize = 56.sp, fontWeight = FontWeight.Bold, lineHeight = 60.sp)
                Text(if (paused > 0) "Paused" else "Goes off at ${TimeText.time(end, zone)}", color = Palette.Soft, fontSize = 22.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (paused > 0) {
                    BigButton("Resume", teal.mark, teal.border, Palette.Bg, Modifier.weight(1f), icon = Icons.Filled.PlayArrow) {
                        AlarmStore.setTimer(context, System.currentTimeMillis() + paused)
                    }
                } else {
                    BigButton("Pause", teal.mark, teal.border, Palette.Bg, Modifier.weight(1f), icon = Icons.Filled.Pause) {
                        AlarmStore.setTimer(context, 0L, paused = maxOf(1_000L, end - System.currentTimeMillis()))
                    }
                }
                BigButton("Stop", Palette.Card, Palette.CardBorder, Palette.Text, Modifier.weight(1f), icon = Icons.Filled.Stop) {
                    AlarmStore.setTimer(context, 0L)
                }
            }
        } else {
            Text("No timer running", color = Palette.Muted, fontSize = 20.sp, modifier = Modifier.padding(start = 2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StepButton("−", enabled = step > 0) { step-- }
                Text(label(STEPS[step]), color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                StepButton("+", enabled = step < STEPS.lastIndex) { step++ }
            }
            BigButton("Start ${label(STEPS[step])} timer", teal.mark, teal.border, Palette.Bg) {
                val at = System.currentTimeMillis() + STEPS[step] * 60_000L
                AlarmStore.setTimer(context, at)
                started = at
            }
        }
    }
}

@Composable
private fun Title(text: String, icon: ImageVector, ink: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(36.dp))
        Text(text, color = ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Stepper(value: String, unit: String, c: Palette.TileColors, valueSp: Int = 48, onLess: () -> Unit, onMore: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BigSign("−", c, onLess)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = Palette.Text, fontSize = valueSp.sp, fontWeight = FontWeight.Bold, lineHeight = 50.sp, maxLines = 1, softWrap = false)
            Text(unit, color = Palette.Muted, fontSize = 20.sp)
        }
        BigSign("+", c, onMore)
    }
}

@Composable
private fun BigSign(sign: String, c: Palette.TileColors, onTap: () -> Unit) {
    Text(
        sign, color = Palette.Bg, fontSize = 40.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.size(80.dp).bigTap(RoundedCornerShape(20.dp), c.mark, pressed = c.border) { onTap() }.padding(top = 10.dp),
    )
}

@Composable
private fun Choice(text: String, on: Boolean, c: Palette.TileColors, modifier: Modifier, small: Boolean = false, onTap: () -> Unit) {
    Text(
        text, color = if (on) Palette.Bg else Palette.Text, fontSize = if (small) 20.sp else 23.sp, fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center, maxLines = 1,
        modifier = modifier
            .heightIn(min = 72.dp)
            .bigTap(RoundedCornerShape(18.dp), if (on) c.mark else Palette.Card, pressed = c.border, border = if (on) c.mark else Palette.CardBorder) { onTap() }
            .padding(vertical = 22.dp, horizontal = 4.dp),
    )
}

@Composable
private fun TabButton(text: String, icon: ImageVector, c: Palette.TileColors, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Row(
        modifier
            .heightIn(min = 72.dp)
            .bigTap(RoundedCornerShape(20.dp), if (on) c.mark else Palette.Card, pressed = c.border, border = if (on) c.mark else Palette.CardBorder) { onTap() }
            .padding(vertical = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (on) Palette.Bg else c.mark, modifier = Modifier.padding(end = 8.dp).size(28.dp))
        Text(text, color = if (on) Palette.Bg else Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StepButton(sign: String, enabled: Boolean, onTap: () -> Unit) {
    Text(
        sign, color = if (enabled) Palette.Text else Palette.Muted, fontSize = 36.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier
            .size(76.dp)
            .bigTap(RoundedCornerShape(18.dp), Palette.Card, border = Palette.CardBorder) { if (enabled) onTap() }
            .padding(top = 10.dp),
    )
}

/** A titled, outlined section. */
@Composable
private fun Panel(title: String, icon: ImageVector, ink: Color, fill: Color, line: Color, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(fill, RoundedCornerShape(24.dp))
            .border(2.dp, line, RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(30.dp))
            Text(title, color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
private fun BigButton(
    text: String, fill: Color, line: Color, ink: Color, modifier: Modifier = Modifier.fillMaxWidth(),
    icon: ImageVector? = null, onTap: () -> Unit,
) {
    Row(
        modifier
            .heightIn(min = 76.dp)
            .bigTap(RoundedCornerShape(18.dp), fill, pressed = line, border = line) { onTap() }
            .padding(horizontal = 12.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.padding(end = 8.dp).size(28.dp))
        Text(text, color = ink, fontSize = 23.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** "8:12", or "1:05:30" for an hour or more. */
private fun countdown(ms: Long): String {
    val total = (maxOf(0L, ms) + 999) / 1000
    val h = total / 3600; val m = total % 3600 / 60; val sec = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
}

private fun label(minutes: Int) = if (minutes % 60 == 0) "${minutes / 60} hour" + (if (minutes > 60) "s" else "") else "$minutes min"
