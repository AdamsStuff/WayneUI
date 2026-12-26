package app.waynephone.ui

import androidx.compose.foundation.background
import androidx.compose.material.icons.outlined.Person
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.TileColor
import app.waynephone.data.Favorite
import app.waynephone.data.RecentCall
import app.waynephone.data.Calls
import app.waynephone.data.Contact
import app.waynephone.data.Unread
import android.telephony.PhoneNumberUtils
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import java.time.ZoneId
import java.util.Locale

/** Green for "call": the same green as the Phone tile. */
private val CallGreen = Color(0xFF3DDC84)
private val CallInk = Color(0xFF0E1116)

/** Avatar colors, picked by name so a person keeps theirs. */
private val avatarColors = listOf(TileColor.PINK, TileColor.BLUE, TileColor.ORANGE, TileColor.PURPLE, TileColor.TEAL, TileColor.GREEN)
private fun avatarColor(name: String) = Palette.tile(avatarColors[Math.floorMod(name.hashCode(), avatarColors.size)]).mark

enum class PhoneTab(val label: String, val icon: ImageVector) {
    FAVORITES("Favorites", Icons.Outlined.StarOutline),
    RECENT("Recent", Icons.Outlined.Schedule),
    KEYPAD("Keypad", Icons.Outlined.Dialpad),
    CONTACTS("Contacts", Icons.Outlined.Person),
}

/** Where Wayne is on the Phone page. Kept by MainActivity so Cancel on "Call …?" comes back to the same spot. */
class PhoneUiState {
    var tab by mutableStateOf(PhoneTab.FAVORITES)
    var recentPage by mutableIntStateOf(0)
    var letter by mutableStateOf<Char?>(null)
    var namesPage by mutableIntStateOf(0)
    var dialed by mutableStateOf("")

    fun reset(t: PhoneTab = PhoneTab.FAVORITES) { tab = t; recentPage = 0; letter = null; namesPage = 0; dialed = "" }
    fun open(t: PhoneTab) {
        tab = t; recentPage = 0; namesPage = 0
        if (t == PhoneTab.CONTACTS) letter = null
    }
}

/**
 * The Phone tile opened: four big tabs at the bottom (Favorites, Recent, Keypad, Contacts).
 * Nothing scrolls: long lists show as many rows as fit, with Previous/Next buttons. Every call asks first.
 * [onMissedSeen] gets those of [missed] whose rows are on screen on the Recent tab.
 */
@Composable
fun PhoneScreen(
    state: PhoneUiState,
    now: Long,
    favorites: List<Favorite>,
    recent: List<RecentCall>,
    missed: List<Unread>,
    onMissedSeen: (List<Unread>) -> Unit,
    contacts: List<Contact>,
    canReadContacts: Boolean,
    onAllowContacts: () -> Unit,
    onCall: (name: String, number: String) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(horizontal = 6.dp)) {
            Icon(Icons.Outlined.Call, contentDescription = null, tint = CallGreen, modifier = Modifier.size(40.dp))
            Text("Phone", color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (state.tab) {
                PhoneTab.FAVORITES -> FavoritesTab(favorites, onCall)
                PhoneTab.RECENT -> RecentTab(state, now, recent, missed, onMissedSeen, onCall)
                PhoneTab.KEYPAD -> KeypadTab(state, onCall)
                PhoneTab.CONTACTS -> ContactsTab(state, contacts, canReadContacts, onAllowContacts, onCall)
            }
        }
        Column(Modifier.tourSpot("phone-tabs"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PhoneTab.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { t -> TabButton(t, t == state.tab, Modifier.weight(1f)) { state.open(t) } }
                }
            }
        }
    }
}

@Composable
private fun TabButton(t: PhoneTab, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
    Row(
        modifier.height(68.dp).semantics { selected = on }
            .bigTap(RoundedCornerShape(20.dp), if (on) CallGreen else Palette.Card, pressed = if (on) Color(0xFF2BA864) else Palette.Pressed, border = if (on) CallGreen else Palette.CardBorder, onTap = onTap),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(t.icon, contentDescription = null, tint = if (on) CallInk else CallGreen, modifier = Modifier.size(30.dp))
        Text(t.label, color = if (on) CallInk else Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = Palette.Soft, fontSize = 24.sp, lineHeight = 32.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp))
}

@Composable
private fun FavoritesTab(favorites: List<Favorite>, onCall: (String, String) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (favorites.isEmpty()) {
            Note("No favorites yet. Family can add them in Settings (hold the date for 7 seconds). Contacts has everyone.")
            return@Column
        }
        Heading("Tap a name to call")
        favorites.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 150.dp).height(150.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { f -> FavoriteCell(f, Modifier.weight(1f).then(if (f == favorites.first()) Modifier.tourSpot("favorite") else Modifier)) { onCall(f.name, f.number) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Rows that fit in [height] after a heading and a pager row, at least 1. */
private fun rowsThatFit(height: Dp, row: Dp, gap: Dp, reserved: Dp) =
    maxOf(1, ((height - reserved + gap) / (row + gap)).toInt())

@Composable
private fun RecentTab(
    state: PhoneUiState,
    now: Long,
    recent: List<RecentCall>,
    missed: List<Unread>,
    onMissedSeen: (List<Unread>) -> Unit,
    onCall: (String, String) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    if (recent.isEmpty()) { Note("No recent calls."); return }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val per = rowsThatFit(maxHeight, 84.dp, 10.dp, reserved = 44.dp + 82.dp)
        val pages = (recent.size + per - 1) / per
        val page = state.recentPage.coerceIn(0, pages - 1)
        val rows = recent.drop(page * per).take(per)
        val seen = Calls.shownIn(rows, missed)
        LaunchedEffect(seen) { if (seen.isNotEmpty()) onMissedSeen(seen) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading("Recent calls")
            rows.forEach { r -> RecentRow(r, Calls.describe(r.type, r.time, now, zone)) { onCall(r.name, r.number) } }
            Pager(page, pages, "Newer calls", "Older calls") { state.recentPage = it }
        }
    }
}

/** Previous / Next buttons, only when there is more than one page. */
@Composable
private fun Pager(page: Int, pages: Int, prev: String, next: String, onPage: (Int) -> Unit) {
    if (pages <= 1) return
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (page > 0) PagerButton(prev, Modifier.weight(1f)) { onPage(page - 1) }
        if (page < pages - 1) PagerButton(next, Modifier.weight(1f)) { onPage(page + 1) }
    }
}

@Composable
private fun PagerButton(text: String, modifier: Modifier, onTap: () -> Unit) {
    Box(
        modifier.height(72.dp).bigTap(RoundedCornerShape(22.dp), Palette.SeeAll, border = Palette.CardBorder, onTap = onTap),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

private val keys = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "*" to "", "0" to "+", "#" to "")

@Composable
private fun KeypadTab(state: PhoneUiState, onCall: (String, String) -> Unit) {
    val shown = remember(state.dialed) {
        if (state.dialed.isEmpty()) "" else PhoneNumberUtils.formatNumber(state.dialed, Locale.getDefault().country) ?: state.dialed
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().height(80.dp).background(Palette.Card, RoundedCornerShape(22.dp))
                .border(2.dp, Palette.CardBorder, RoundedCornerShape(22.dp)).padding(start = 20.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                shown.ifEmpty { "Type a number" }, color = if (shown.isEmpty()) Palette.Muted else Palette.Text,
                fontSize = if (shown.isEmpty()) 26.sp else 34.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.StartEllipsis, modifier = Modifier.weight(1f),
            )
            if (state.dialed.isNotEmpty()) {
                Box(
                    Modifier.size(width = 64.dp, height = 60.dp).semantics { contentDescription = "Delete" }
                        .bigTap(RoundedCornerShape(16.dp), Palette.SeeAll, onTap = { state.dialed = state.dialed.dropLast(1) }),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = null, tint = Palette.Text, modifier = Modifier.size(32.dp)) }
            }
        }
        keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f).heightIn(max = 84.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (k, sub) ->
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .bigTap(RoundedCornerShape(20.dp), Palette.Card, border = Palette.CardBorder, onTap = { if (state.dialed.length < 20) state.dialed += k }),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(k, color = Palette.Text, fontSize = 36.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold)
                        if (sub.isNotEmpty()) Text(sub, color = Palette.Muted, fontSize = 14.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (state.dialed.isNotEmpty()) CallButton("Call", Modifier.fillMaxWidth().height(80.dp), fontSize = 30) { onCall(shown, state.dialed) }
        else Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun ContactsTab(
    state: PhoneUiState,
    contacts: List<Contact>,
    canRead: Boolean,
    onAllow: () -> Unit,
    onCall: (String, String) -> Unit,
) {
    if (!canRead) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Note("To list your contacts here, WayneUI needs your permission.")
            PagerButton("Allow contacts", Modifier.fillMaxWidth(), onAllow)
        }
        return
    }
    if (contacts.isEmpty()) { Note("No contacts with phone numbers yet."); return }
    val byLetter = remember(contacts) { contacts.groupBy { Calls.letterOf(it.name) } }
    val letter = state.letter
    remember(letter) { TapGuard.hold() }
    if (letter == null) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Heading("Tap the first letter of a name")
            val letters = ('A'..'Z').toList() + if ('#' in byLetter) listOf('#') else emptyList()
            letters.chunked(5).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f).heightIn(max = 72.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { c ->
                        val has = c in byLetter
                        Box(
                            Modifier.weight(1f).fillMaxHeight().then(
                                if (has) Modifier.bigTap(RoundedCornerShape(18.dp), Palette.Card, border = Palette.CardBorder, onTap = { state.letter = c; state.namesPage = 0 })
                                else Modifier.border(2.dp, Palette.Card, RoundedCornerShape(18.dp)),
                            ),
                            contentAlignment = Alignment.Center,
                        ) { Text(c.toString(), color = if (has) Palette.Text else Palette.Muted.copy(alpha = 0.45f), fontSize = 30.sp, fontWeight = FontWeight.Bold) }
                    }
                    repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        return
    }
    val names = byLetter[letter].orEmpty()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val per = rowsThatFit(maxHeight, 76.dp, 10.dp, reserved = 82.dp + 82.dp)
        val pages = maxOf(1, (names.size + per - 1) / per)
        val page = state.namesPage.coerceIn(0, pages - 1)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp).background(CallGreen, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                    Text(letter.toString(), color = CallInk, fontSize = 38.sp, fontWeight = FontWeight.Bold)
                }
                PagerButton("Pick another letter", Modifier.weight(1f)) { state.letter = null }
            }
            names.drop(page * per).take(per).forEach { c -> ContactRow(c) { onCall(c.name, c.number) } }
            Pager(page, pages, "Previous names", "More names") { state.namesPage = it }
        }
    }
}

@Composable
private fun ContactRow(c: Contact, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(76.dp).bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder, onTap = onTap)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Avatar(c.name, 50.dp)
        Text(c.name, color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(Icons.Outlined.Call, contentDescription = null, tint = CallGreen, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, color = Palette.Muted, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
}

@Composable
private fun Avatar(name: String, size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).background(avatarColor(name), CircleShape), contentAlignment = Alignment.Center) {
        val first = name.trim().firstOrNull()
        if (first?.isLetter() == true) {
            Text(first.uppercase(), color = CallInk, fontSize = (size.value * 0.46f).sp, fontWeight = FontWeight.Bold)
        } else {
            // Just a number: a person icon instead of "(" or a digit.
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Outlined.Person, contentDescription = null, tint = CallInk,
                modifier = Modifier.size(size * 0.55f),
            )
        }
    }
}

@Composable
private fun FavoriteCell(f: Favorite, modifier: Modifier, onTap: () -> Unit) {
    Column(
        modifier
            .fillMaxSize()
            .bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder, onTap = onTap)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Avatar(f.name, 56.dp)
        // Two lines, so "Mike Jennings" or "Dr. Patel's office" isn't cut short.
        Text(f.name, color = Palette.Text, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RecentRow(r: RecentCall, detail: String, onCall: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 84.dp)
            .background(Palette.Card, RoundedCornerShape(22.dp))
            .border(3.dp, if (r.missed) Palette.Accent else Palette.CardBorder, RoundedCornerShape(22.dp))
            .padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.name, color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = if (r.missed) Palette.Accent else Palette.Muted, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        CallButton("Call", Modifier.height(60.dp), fontSize = 22, onTap = onCall)
    }
}

@Composable
private fun CallButton(text: String, modifier: Modifier, fontSize: Int, onTap: () -> Unit) {
    Row(
        modifier
            .bigTap(RoundedCornerShape(18.dp), CallGreen, pressed = Color(0xFF2BA864), onTap = onTap)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(Icons.Outlined.Call, contentDescription = null, tint = CallInk, modifier = Modifier.size((fontSize + 4).dp))
        Text(text, color = CallInk, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
    }
}

/** "Call Linda?" before any call (Phone page and missed-call buttons). Someone on WhatsApp gets "Phone call" and "WhatsApp call". Back (navbar) goes home; Cancel goes back where it came from. */
@Composable
fun ConfirmCallScreen(name: String, onCall: () -> Unit, onCancel: () -> Unit, onWhatsApp: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
    ) {
        Avatar(name, 140.dp)
        Text("Call $name?", color = Palette.Text, fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Column(Modifier.fillMaxWidth().tourSpot("call-buttons"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (onWhatsApp == null) CallButton("Call", Modifier.fillMaxWidth().height(96.dp), fontSize = 32, onTap = onCall)
            else {
                CallButton("Phone call", Modifier.fillMaxWidth().height(96.dp), fontSize = 32, onTap = onCall)
                CallButton("WhatsApp call", Modifier.fillMaxWidth().height(96.dp), fontSize = 32, onTap = onWhatsApp)
            }
            Box(
                Modifier.fillMaxWidth().height(84.dp).bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder, onTap = onCancel),
                contentAlignment = Alignment.Center,
            ) { Text("Cancel", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
