package app.waynephone.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.waynephone.AppGrid
import app.waynephone.AppInfo
import app.waynephone.AppLauncher
import app.waynephone.BuildConfig
import app.waynephone.Defaults
import app.waynephone.Tile
import app.waynephone.TileColor
import app.waynephone.TileIcon
import app.waynephone.TileKind
import app.waynephone.Prefs
import app.waynephone.data.ActivityLog
import app.waynephone.data.Watch
import app.waynephone.data.Calls
import app.waynephone.data.Favorite
import app.waynephone.data.CalendarRepo
import app.waynephone.data.PhoneHelp
import app.waynephone.data.HereLocation
import app.waynephone.data.HomePhoto
import app.waynephone.data.Place
import app.waynephone.data.Updater
import app.waynephone.data.Vpn
import app.waynephone.data.WeatherRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.waynephone.data.UnreadStore
import java.util.UUID

/**
 * Settings (Home Screen Configuration): a short menu whose rows open pages for what each tile opens, folders, which apps count as "new", weather
 * and the calendar. Sized for normal eyes; opened by tapping the date 5 times.
 */
@Composable
fun SetupScreen(
    tiles: List<Tile>,
    onTiles: (List<Tile>) -> Unit,
    favorites: List<Favorite>,
    onFavorites: (List<Favorite>) -> Unit,
    unreadApps: Set<String>,
    onUnreadApps: (Set<String>) -> Unit,
    place: Place?,
    onPlace: (Place?) -> Unit,
    weatherApp: String?,
    weatherHere: Boolean,
    onWeatherHere: (Boolean) -> Unit,
    onWeatherApp: (String?) -> Unit,
    showCalendar: Boolean,
    onShowCalendar: (Boolean) -> Unit,
    watch: Set<Watch>,
    onWatch: (Set<Watch>) -> Unit,
    onPreviewHelp: () -> Unit,
    onCalendarGranted: () -> Unit,
    onDone: () -> Unit,
) {
    var editing by remember { mutableStateOf<Tile?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<SetupPage?>(null) }
    var pickingWeatherApp by remember { mutableStateOf(false) }

    if (pickingWeatherApp) {
        AppPicker(
            multi = false,
            ownPages = false,
            selected = listOfNotNull(weatherApp),
            onDone = { onWeatherApp(it.firstOrNull()); pickingWeatherApp = false },
            onCancel = { pickingWeatherApp = false },
        )
        return
    }

    var pickingVpnApp by remember { mutableStateOf(false) }
    if (pickingVpnApp) {
        val context = LocalContext.current
        AppPicker(
            multi = false,
            ownPages = false,
            selected = listOfNotNull(Vpn.app(context)),
            onDone = { Prefs.setVpnApp(context, it.firstOrNull().orEmpty()); pickingVpnApp = false },
            onCancel = { pickingVpnApp = false },
        )
        return
    }

    editing?.let { t ->
        TileEditor(
            tile = t,
            isNew = editingIsNew,
            onSave = { saved ->
                // New tiles go first (top), so Phone and Messaging stay on the bottom row.
                onTiles(if (tiles.any { it.id == saved.id }) tiles.map { if (it.id == saved.id) saved else it } else listOf(saved) + tiles)
                editing = null
            },
            onDelete = { onTiles(tiles.filter { it.id != t.id }); editing = null },
            onCancel = { editing = null },
        )
        return
    }

    // Back goes from a page to the menu, then home.
    BackHandler { if (page != null) page = null else onDone() }
    val context = LocalContext.current
    // Re-checked when coming back from a system settings screen.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checks++ }
    val calendarAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        checks++
        if (ok) onCalendarGranted()
    }
    val homeAsk = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { checks++ }
    val callsAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checks++ }
    val screenAsk = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (app.waynephone.data.UnknownCallers.canScreen(context)) app.waynephone.Prefs.setVoicemailUnknown(context, true)
        checks++
    }
    val pickFavorite = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val f = r.data?.data?.let { Calls.picked(context, it) }
        if (f != null && favorites.size < Calls.MAX_FAVORITES) onFavorites(favorites + f)
    }

    val scope = rememberCoroutineScope()
    var photoFailed by rememberSaveable { mutableStateOf(false) }
    // Android's own photo picker: needs no permission.
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { photoFailed = !HomePhoto.set(context, uri) }
    }

    var updateNote by remember { mutableStateOf<String?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }
    var backupNote by rememberSaveable { mutableStateOf<String?>(null) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) backupNote = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(app.waynephone.Backup.save(context).toByteArray()) }
        }.fold({ "Saved" }, { "That didn't save. Try another place." })
    }
    val loadFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ok = runCatching {
                val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                app.waynephone.Backup.load(context, text)
            }.getOrDefault(false)
            backupNote = if (ok) "Loaded" else "That isn't a WayneUI setup file, so nothing was changed."
            // Home read the old setup when it started.
            if (ok) { WeatherRepo.clearCache(context); (context as? android.app.Activity)?.recreate() }
        }
    }

    var logOn by remember { mutableStateOf(ActivityLog.isOn(context)) }
    var appGrid by remember { mutableStateOf(Prefs.appGrid(context)) }
    var sharingLog by remember { mutableStateOf(false) }
    var logFailed by remember { mutableStateOf(false) }

    val roles = context.getSystemService(RoleManager::class.java)
    val isHome = remember(checks) { roles?.isRoleHeld(RoleManager.ROLE_HOME) == true }
    val hasNotif = remember(checks) { UnreadStore.hasAccess(context) }
    val hasCalendar = remember(checks) { CalendarRepo.hasPermission(context) }
    val hasDnd = remember(checks) { PhoneHelp.canControlDnd(context) }
    val hasRestart = remember(checks) { PhoneHelp.canRestart(context) }
    val hasCalls = remember(checks) { Calls.canReadLog(context) && Calls.canCall(context) }

    LazyColumn(
        // An extra tap on the date must not press a row here.
        Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().ignoreEarlyTouch(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val p = page
        if (p == null) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Settings", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("For family. Opened by tapping the date 5 times.", color = Palette.Muted, fontSize = 15.sp)
                }
                Button(onClick = onDone, colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent)) {
                    Text("Done", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            // The Quick Settings helper is optional, so it doesn't turn this red.
            val missing = listOf(isHome, hasNotif, hasCalendar, hasCalls, hasDnd).count { !it }
            val ok = missing == 0
            Row(
                Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .border(2.dp, if (ok) Palette.tile(TileColor.GREEN).mark else Palette.Danger, RoundedCornerShape(14.dp))
                    .clickable { page = SetupPage.PERMISSIONS }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).background(if (ok) Palette.tile(TileColor.GREEN).mark else Palette.Danger, CircleShape))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(if (ok) "Permissions: all set" else "Permissions: $missing need attention", color = Palette.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(if (ok) "Turns red with what needs fixing" else "Tap to see what to turn on", color = Palette.Muted, fontSize = 15.sp)
                }
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(28.dp))
            }
        }
        item {
            val names = tiles.joinToString(", ") { it.label }
            MenuRow("Home tiles", "${tiles.size} tiles: $names") { page = SetupPage.TILES }
        }
        item {
            val vm = if (app.waynephone.Prefs.voicemailUnknown(context) && app.waynephone.data.UnknownCallers.canScreen(context)) " · Unknown callers to voicemail" else ""
            MenuRow("Phone page", "${favorites.size} people to call$vm") { page = SetupPage.PHONE }
        }
        item {
            val apps = unreadApps.map { AppLauncher.label(context, it) }.distinct().sorted().joinToString(", ").ifEmpty { "No apps" }
            MenuRow("Message Notifications", apps) { page = SetupPage.MESSAGES }
        }
        item {
            val on = Watch.entries.filter { it in watch }
            MenuRow("Settings Warnings", if (on.isEmpty()) "Off" else "${on.size} of ${Watch.entries.size} on") { page = SetupPage.WARNINGS }
        }
        item {
            val vpn = remember(checks) { Vpn.app(context) }
            MenuRow("VPN", if (vpn == null) "Not on Quick Settings" else AppLauncher.label(context, vpn)) { page = SetupPage.VPN }
        }
        item {
            val town = place?.name
            val where = when {
                weatherHere && town != null -> "Follows the phone · backup town: $town"
                weatherHere -> "Follows the phone"
                town != null -> town
                else -> "Off"
            }
            MenuRow("Weather", where) { page = SetupPage.WEATHER }
        }
        item { MenuRow("All Apps size", "${appGrid.label}: ${appGrid.perPage} apps on a page") { page = SetupPage.APP_GRID } }
        item { MenuRow("Theme", Palette.theme.label) { page = SetupPage.THEME } }
        item { MenuRow("Background photo", if (HomePhoto.image != null) "On" else "Off") { page = SetupPage.PHOTO } }

        item { MenuRow("Save or load setup", "For a reset or a new phone") { page = SetupPage.BACKUP } }

        item {
            val summary = remember(checks) {
                when {
                    !Updater.allowed(context) -> "Off"
                    Updater.problem(context) != null -> "The last one didn't install"
                    else -> "On: installs what family sends"
                }
            }
            MenuRow("Updates", summary) { page = SetupPage.UPDATES }
        }
        item { MenuRow("Share log", if (logOn) "What WayneUI did in the last two weeks" else "Off") { page = SetupPage.LOG } }

        item { Section("If WayneUI stops working") }
        item {
            // Android only lets the person holding the phone pick the Home app, so this opens
            // that choice. Without this screen: Settings, Apps, Choose default apps, Home app.
            Row(
                Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Switch to Samsung's home screen", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Opens Android's Home app choice: pick One UI Home. To come back, pick WayneUI there.",
                        color = Palette.Muted, fontSize = 14.sp,
                    )
                }
                Button(onClick = { AppLauncher.start(context, Intent(Settings.ACTION_HOME_SETTINGS)) }, colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent)) {
                    Text("Open", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            Text("Version ${BuildConfig.VERSION_NAME}", color = Palette.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
        } else {
        item { PageTitle(p.title) { page = null } }
        when (p) {
            SetupPage.PERMISSIONS -> {
        item {
            StatusRow(
                "Home app", if (isHome) "This is the Home app" else "Not the Home app yet", isHome, "Make Home",
            ) {
                roles?.createRequestRoleIntent(RoleManager.ROLE_HOME)?.let { homeAsk.launch(it) }
            }
        }
        item {
            StatusRow(
                "New message alerts",
                if (hasNotif) "Can see new messages and missed calls"
                else "Needs notification access. If Android says it's restricted: App info, the ⋮ menu, Allow restricted settings.",
                hasNotif, "Turn on",
            ) {
                if (!AppLauncher.start(context, UnreadStore.accessSettings(context))) {
                    AppLauncher.start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            }
        }
        item {
            StatusRow("Calendar", if (hasCalendar) "Can read the calendar" else "Needs permission to show events", hasCalendar, "Allow") {
                calendarAsk.launch(Manifest.permission.READ_CALENDAR)
            }
        }

        item {
            StatusRow(
                "Phone page",
                if (hasCalls) "Shows recent calls and rings straight after \"Call …?\""
                else "Needs call log and phone permission for recent calls and one-tap calling",
                hasCalls, "Allow",
            ) { callsAsk.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE)) }
        }
        item {
            StatusRow(
                "Do not disturb control",
                if (hasDnd) "Quick Settings can turn Do Not Disturb off and set the ringer to Silent"
                else "Lets Quick Settings turn Do Not Disturb off and set the ringer to Silent",
                hasDnd, "Allow",
            ) { AppLauncher.start(context, PhoneHelp.dndAccessSettings()) }
        }
        item {
            StatusRow(
                "Quick Settings helper",
                if (hasRestart) "On: one tap turns Wi-Fi on or off, mobile data on and airplane mode off"
                else "Optional. Accessibility, Installed apps, WayneUI restart button. One tap then turns Wi-Fi on or off, mobile data on and airplane mode off. If it's blocked: App info, the ⋮ menu, Allow restricted settings first.",
                hasRestart, "Turn on",
            ) { AppLauncher.start(context, PhoneHelp.accessibilitySettings()) }
        }
            }
            SetupPage.TILES -> {
        item { Text("Top to bottom, two per row.", color = Palette.Muted, fontSize = 15.sp) }
        items(tiles, key = { it.id }) { t ->
            val i = tiles.indexOf(t)
            // Buttons go under the name: beside it, the name broke mid-word at Wayne's big font.
            Column(Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 4.dp, top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(t.icon.vector(), contentDescription = null, tint = Palette.tile(t.color).mark, modifier = Modifier.size(26.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(t.label, color = Palette.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(describe(context, t), color = Palette.Muted, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onTiles(tiles.move(i, i - 1)) }, enabled = i > 0) {
                        Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up", tint = if (i > 0) Palette.Soft else Palette.CardBorder)
                    }
                    IconButton(onClick = { onTiles(tiles.move(i, i + 1)) }, enabled = i < tiles.lastIndex) {
                        Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down", tint = if (i < tiles.lastIndex) Palette.Soft else Palette.CardBorder)
                    }
                    TextButton(onClick = { editing = t; editingIsNew = false }) { Text("Edit", color = Palette.Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = {
                    editing = Tile(newId(), "New tile", TileKind.APP, emptyList(), TileIcon.STAR, TileColor.TEAL); editingIsNew = true
                }, modifier = Modifier.weight(1f)) { Text("Add tile", color = Palette.Text) }
                OutlinedButton(onClick = {
                    editing = Tile(newId(), "New folder", TileKind.FOLDER, emptyList(), TileIcon.APPS, TileColor.PINK); editingIsNew = true
                }, modifier = Modifier.weight(1f)) { Text("Add folder", color = Palette.Text) }
            }
        }
            }
            SetupPage.PHONE -> {
        item { Section("People to call (up to ${Calls.MAX_FAVORITES}, 4 fit best)") }
        items(favorites.size) { i ->
            val f = favorites[i]
            Row(
                Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, color = Palette.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(f.number, color = Palette.Muted, fontSize = 14.sp)
                }
                IconButton(onClick = { onFavorites(favorites.move(i, i - 1)) }, enabled = i > 0) {
                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up", tint = if (i > 0) Palette.Soft else Palette.CardBorder)
                }
                IconButton(onClick = { onFavorites(favorites.move(i, i + 1)) }, enabled = i < favorites.lastIndex) {
                    Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down", tint = if (i < favorites.lastIndex) Palette.Soft else Palette.CardBorder)
                }
                IconButton(onClick = { onFavorites(favorites.filterIndexed { j, _ -> j != i }) }) {
                    Icon(Icons.Outlined.Close, contentDescription = "Remove", tint = Palette.Muted)
                }
            }
        }
        item {
            OutlinedButton(
                onClick = { runCatching { pickFavorite.launch(Calls.pickIntent()) } },
                enabled = favorites.size < Calls.MAX_FAVORITES,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (favorites.size < Calls.MAX_FAVORITES) "Add a person from Contacts" else "Full (${Calls.MAX_FAVORITES} people)", color = Palette.Text) }
        }
        item {
            // Only on while WayneUI is still the phone's caller ID and spam app (family can change that in Android settings).
            val voicemailUnknown = remember(checks) {
                app.waynephone.Prefs.voicemailUnknown(context) && app.waynephone.data.UnknownCallers.canScreen(context)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Send unknown callers to voicemail", color = Palette.Text, fontSize = 17.sp)
                    Text(
                        if (voicemailUnknown) "Calls from numbers not in Contacts don't ring; they go to voicemail. Withheld numbers still ring."
                        else "Off: every call rings. Turning it on makes WayneUI the phone's caller ID and spam app.",
                        color = Palette.Muted, fontSize = 14.sp,
                    )
                }
                Switch(checked = voicemailUnknown, onCheckedChange = { on ->
                    val ask = if (on && !app.waynephone.data.UnknownCallers.canScreen(context)) app.waynephone.data.UnknownCallers.askToScreen(context) else null
                    if (ask != null) runCatching { screenAsk.launch(ask) }
                    else app.waynephone.Prefs.setVoicemailUnknown(context, on)
                    checks++
                })
            }
            if (voicemailUnknown) {
                val ringCalled = remember(checks) { app.waynephone.Prefs.ringCalledLately(context) }
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Let numbers he called ring", color = Palette.Text, fontSize = 17.sp)
                        Text(
                            if (ringCalled) "A number he called in the last 30 days (a pharmacy or doctor's office calling back) still rings."
                            else "Off: every number not in Contacts goes to voicemail, even ones he called.",
                            color = Palette.Muted, fontSize = 14.sp,
                        )
                    }
                    Switch(checked = ringCalled, onCheckedChange = { on ->
                        app.waynephone.Prefs.setRingCalledLately(context, on)
                        checks++
                    })
                }
            }
        }
            }
            SetupPage.MESSAGES -> {
        item { Section("Show on home from these apps") }
        item {
            val candidates = remember(tiles, unreadApps) {
                (Defaults.unreadApps(context) + tiles.flatMap { it.allPackages() } + unreadApps)
                    .filter { AppLauncher.isInstalled(context, it) }
                    .distinctBy { AppLauncher.label(context, it) }
                    .sortedBy { AppLauncher.label(context, it).lowercase() }
            }
            Column(Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(horizontal = 6.dp, vertical = 4.dp)) {
                candidates.forEach { pkg ->
                    val on = pkg in unreadApps
                    Row(
                        Modifier.fillMaxWidth().clickable { onUnreadApps(if (on) unreadApps - pkg else unreadApps + pkg) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = { onUnreadApps(if (on) unreadApps - pkg else unreadApps + pkg) })
                        AppIcon(pkg, 28.dp)
                        Text(
                            AppLauncher.label(context, pkg),
                            color = Palette.Text, fontSize = 17.sp, modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                }
            }
        }
        item {
            Text(
                "Messages stay on home until opened, or until the app clears its notification.",
                color = Palette.Muted, fontSize = 13.sp,
            )
        }
            }
            SetupPage.WARNINGS -> {
        item { Text("A warning shows on home when one of these isn't as it should be: a yellow tag on the Settings tile, or a line under the clock for permissions.", color = Palette.Muted, fontSize = 15.sp) }
        Watch.entries.forEach { w ->
            item {
                Row(
                    Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(w.label, color = Palette.Text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Switch(checked = w in watch, onCheckedChange = { on -> onWatch(if (on) watch + w else watch - w) })
                }
            }
        }
            }
            SetupPage.VPN -> {
        item { Text("A VPN row at the bottom of Quick Settings shows whether the VPN is on. A tap turns Tailscale on or off. Android doesn't allow that for other VPN apps, so a tap opens the app instead.", color = Palette.Muted, fontSize = 15.sp) }
        item {
            var vpn by remember { mutableStateOf(Vpn.app(context)) }
            Row(
                Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(vpn?.let { AppLauncher.label(context, it) } ?: "No VPN row", color = Palette.Text, fontSize = 17.sp, modifier = Modifier.weight(1f))
                if (vpn != null) TextButton(onClick = { Prefs.setVpnApp(context, ""); vpn = null; checks++ }) { Text("Remove", color = Palette.Muted) }
                TextButton(onClick = { pickingVpnApp = true }) { Text(if (vpn == null) "Choose app" else "Change", color = Palette.Accent) }
            }
        }
            }
            SetupPage.WEATHER -> {
        item {
            val context = LocalContext.current
            val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> onWeatherHere(ok) }
            Row(
                Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Use the phone's location", color = Palette.Text, fontSize = 17.sp)
                    Text(
                        if (weatherHere) "Weather follows the phone. The town below is the backup." else "Off: weather for the town below.",
                        color = Palette.Muted, fontSize = 14.sp,
                    )
                }
                Switch(checked = weatherHere, onCheckedChange = { on ->
                    if (on && !HereLocation.hasPermission(context)) askLocation.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                    else onWeatherHere(on)
                })
            }
        }
        item { WeatherPicker(place, onPlace) }
        item {
            val context = LocalContext.current
            Row(
                Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (weatherApp == null) "Tapping the weather does nothing" else "Tapping the weather opens " + AppLauncher.label(context, weatherApp),
                    color = Palette.Text, fontSize = 17.sp, modifier = Modifier.weight(1f),
                )
                if (weatherApp != null) TextButton(onClick = { onWeatherApp(null) }) { Text("Clear", color = Palette.Muted) }
                TextButton(onClick = { pickingWeatherApp = true }) { Text(if (weatherApp == null) "Choose app" else "Change", color = Palette.Accent) }
            }
        }
            }
            SetupPage.APP_GRID -> {
        item {
            Text(
                "How many apps All Apps shows on each page: across, then down. More apps means fewer pages, but smaller buttons. " +
                    "The 3-across sizes also have smaller names.",
                color = Palette.Muted, fontSize = 15.sp,
            )
        }
        item {
            Choices(AppGrid.entries.map { it to "${it.label} (${it.perPage} apps)" }, appGrid) { appGrid = it; Prefs.setAppGrid(context, it) }
        }
            }
            SetupPage.THEME -> {
        item {
            Choices(Theme.entries.map { it to it.label }, Palette.theme) { Palette.theme = it; Prefs.setTheme(context, it) }
        }
            }
            SetupPage.PHOTO -> {
        item {
            Text(
                "Shows behind home, darkened so the time and date stay easy to read. Tall photos fit best: only the middle of a wide one shows, " +
                    "so crop it in Gallery first if needed.",
                color = Palette.Muted, fontSize = 15.sp,
            )
        }
        HomePhoto.image?.let { photo ->
            item {
                Box(
                    Modifier
                        .height(320.dp)
                        .aspectRatio(photo.width.toFloat() / photo.height)
                        .clip(RoundedCornerShape(14.dp))
                        .photoGround(photo),
                )
            }
        }
        item {
            Button(
                onClick = {
                    photoFailed = false
                    runCatching { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
            ) { Text(if (HomePhoto.image == null) "Choose a photo" else "Change photo", fontWeight = FontWeight.Bold) }
        }
        if (HomePhoto.image != null) item {
            OutlinedButton(onClick = { photoFailed = false; HomePhoto.remove(context) }) { Text("Remove photo", color = Palette.Text, fontWeight = FontWeight.Bold) }
        }
        if (photoFailed) item { Text("That photo couldn't be opened. Try another one.", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
            SetupPage.UPDATES -> {
        item {
            Text(
                "Family can send a new version of WayneUI from GitHub. This phone looks about once an hour and installs it by itself " +
                    "while the screen is off, never during a call or close to an alarm.",
                color = Palette.Muted, fontSize = 15.sp,
            )
        }
        item {
            val on = remember(checks) { Updater.allowed(context) }
            StatusRow(
                "Install updates",
                if (on) "On. Samsung's Auto Blocker has to stay off too (Settings, Security and privacy)."
                else "Off. Turn on \"Allow from this source\" for WayneUI, and leave Samsung's Auto Blocker off (Settings, Security and privacy).",
                on, "Allow",
            ) { AppLauncher.start(context, Updater.allowSettings(context)) }
        }
        item {
            val on = remember(checks) { Updater.allowed(context) }
            Button(
                enabled = on && !checkingUpdate,
                onClick = {
                    checkingUpdate = true
                    updateNote = "Checking…"
                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) { Updater.run(context.applicationContext, byHand = true) }
                        updateNote = when (outcome) {
                            Updater.Outcome.INSTALLING -> "Installing. WayneUI closes for a moment and comes back as the new version."
                            Updater.Outcome.UP_TO_DATE -> "Up to date"
                            Updater.Outcome.NOTHING_SENT -> "Nothing has been sent yet"
                            Updater.Outcome.OFFLINE -> "Couldn't get the update. Check the internet and try again."
                            else -> Updater.problem(context) ?: "That didn't work. Try again in a few minutes."
                        }
                        checkingUpdate = false
                        checks++
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
            ) { Text("Check now", fontWeight = FontWeight.Bold) }
        }
        updateNote?.let { item { Text(it, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold) } }
        item {
            val problem = remember(checks) { Updater.problem(context) }
            Text(listOfNotNull("This is version ${BuildConfig.VERSION_NAME}.", problem).joinToString(" "), color = Palette.Muted, fontSize = 15.sp)
        }
            }
            SetupPage.LOG -> {
        item {
            Text(
                "Helps find out why an alarm, message or call was missed. It notes when alarms rang and were stopped, when messages and calls " +
                    "came up on home and left, crashes, restarts, updates, and changes to permissions, sound, Do Not Disturb, Wi-Fi, mobile data and airplane mode.",
                color = Palette.Muted, fontSize = 15.sp,
            )
        }
        item {
            Text(
                "It leaves out names, phone numbers, message text and alarm names. It stays on this phone, each day is deleted after two weeks, and nothing is sent unless you share it.",
                color = Palette.Muted, fontSize = 15.sp,
            )
        }
        item {
            Button(
                enabled = logOn && !sharingLog,
                onClick = {
                    sharingLog = true
                    logFailed = false
                    scope.launch {
                        val share = withContext(Dispatchers.IO) { runCatching { ActivityLog.share(context.applicationContext) }.getOrNull() }
                        logFailed = share == null || !AppLauncher.start(context, share)
                        sharingLog = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
            ) { Text("Share the log", fontWeight = FontWeight.Bold) }
        }
        if (logFailed) item { Text("That didn't work. Try again.", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold) }
        item {
            Row(
                Modifier.padding(top = 14.dp).fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Keep a log", color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Turning it off deletes what's there.", color = Palette.Muted, fontSize = 14.sp)
                }
                Switch(
                    checked = logOn,
                    onCheckedChange = { on ->
                        logOn = on
                        scope.launch(Dispatchers.IO) { runCatching { ActivityLog.setOn(context.applicationContext, on) } }
                    },
                )
            }
        }
            }
            SetupPage.BACKUP -> {
        item {
            Text(
                "Saves the tiles, people to call, alarms and everything else in Settings to a file. Save it to Google Drive or send it to yourself: " +
                    "a file left on this phone is lost in a reset. It has the names and numbers of the people to call and the background photo, so keep it private.",
                color = Palette.Muted, fontSize = 15.sp,
            )
        }
        item { Button(onClick = { backupNote = null; saveFile.launch("WayneUI setup ${java.time.LocalDate.now()}.json") }, colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent)) { Text("Save to a file", fontWeight = FontWeight.Bold) } }
        item { Text("Loading replaces the setup on this phone. Permissions still need turning on by hand, and apps need installing.", color = Palette.Muted, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp)) }
        item { OutlinedButton(onClick = { backupNote = null; loadFile.launch(arrayOf("*/*")) }) { Text("Load from a file", color = Palette.Text, fontWeight = FontWeight.Bold) } }
        backupNote?.let { item { Text(it, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold) } }
            }
        }
        }
    }
}

/** The pages the Settings menu opens. */
private enum class SetupPage(val title: String) {
    PERMISSIONS("Permissions"),
    TILES("Home tiles"),
    PHONE("Phone page"),
    MESSAGES("Message Notifications"),
    WARNINGS("Settings Warnings"),
    VPN("VPN"),
    WEATHER("Weather"),
    APP_GRID("All Apps size"),
    THEME("Theme"),
    PHOTO("Background photo"),
    BACKUP("Save or load setup"),
    UPDATES("Updates"),
    LOG("Share log"),
}

@Composable
private fun MenuRow(title: String, summary: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = Palette.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(summary, color = Palette.Muted, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = Palette.Muted, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun PageTitle(title: String, onBack: () -> Unit) {
    Column {
        TextButton(onClick = onBack, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = null, tint = Palette.Accent)
            Text("Settings", color = Palette.Accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Text(title, color = Palette.Text, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    }
}

/** Pick-one buttons, two per row so the words fit at the biggest font. */
@Composable
private fun <T> Choices(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Column {
        options.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (value, label) ->
                    val on = value == selected
                    OutlinedButton(
                        onClick = { onPick(value) }, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = if (on) Palette.Accent else Palette.Bg),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    ) { Text(label, color = if (on) Palette.OnAccent else Palette.Text, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun newId() = UUID.randomUUID().toString().take(8)

internal fun newInnerFolder() = Tile(newId(), "New folder", TileKind.FOLDER, emptyList(), TileIcon.FOLDER, TileColor.TEAL)

private fun <T> List<T>.move(from: Int, to: Int): List<T> {
    if (to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

private fun describe(context: android.content.Context, t: Tile): String = when {
    t.kind == TileKind.SETTINGS -> "Opens Quick Settings"
    t.kind == TileKind.PHONE -> "Opens the Phone page (people, recent calls, keypad)"
    t.packages.isEmpty() -> "Not set up yet"
    t.kind == TileKind.APP -> "Opens " + AppLauncher.label(context, t.packages.first())
    else -> "Folder: " + t.packages.joinToString(", ") { e -> t.folders.firstOrNull { it.entry == e }?.label ?: AppLauncher.label(context, e) }
}

@Composable
private fun Section(title: String) {
    Text(title, color = Palette.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
}

@Composable
private fun StatusRow(title: String, detail: String, ok: Boolean, action: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).background(if (ok) Palette.tile(TileColor.GREEN).mark else Palette.Danger, CircleShape))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = Palette.Muted, fontSize = 14.sp)
            // Under the text, not beside it, so the text keeps the full width.
            if (!ok) {
                Button(
                    onClick = onAction, modifier = Modifier.padding(top = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
                ) { Text(action, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/**
 * Edits one tile: name, icon, color, and the app (or a folder's apps) it opens. [inner] is for a folder
 * inside another one; a folder's editor opens this again for those. [looksOnly] leaves out what it opens.
 * Going back with changes asks whether to save them; Cancel doesn't.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TileEditor(tile: Tile, isNew: Boolean, onSave: (Tile) -> Unit, onDelete: (() -> Unit)?, onCancel: () -> Unit, inner: Boolean = false, looksOnly: Boolean = false) {
    var t by remember { mutableStateOf(tile) }
    var picking by remember { mutableStateOf(false) }
    // The folder inside this one that's being made or changed. Nothing is kept until this one is saved too.
    var folder by remember { mutableStateOf<Tile?>(null) }
    val context = LocalContext.current

    folder?.let { f ->
        TileEditor(
            tile = f,
            isNew = t.folders.none { it.id == f.id },
            inner = true,
            onSave = { t = t.withFolder(it); folder = null },
            onDelete = { t = t.without(f.entry); folder = null },
            onCancel = { folder = null },
        )
        return
    }
    if (picking) {
        AppPicker(
            multi = t.kind == TileKind.FOLDER,
            selected = t.packages,
            onDone = { picked -> t = t.copy(packages = picked); picking = false },
            onCancel = { picking = false },
            // Not saved yet anyway: going back from here asks, once.
            backKeeps = true,
        )
        return
    }
    val canSave = looksOnly || t.packages.isNotEmpty()
    val save = { onSave(t.tidy().copy(label = t.label.trim().ifBlank { if (inner) "Folder" else "Tile" })) }
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        AskToSave(
            if (canSave) "You changed \"${t.label.trim()}\" but haven't saved it." else "\"${t.label.trim()}\" can't be saved yet: choose an app for it first.",
            onSave = save.takeIf { canSave }, onDiscard = onCancel, onStay = { asking = false },
        )
        return
    }
    BackHandler { if (t != tile) asking = true else onCancel() }

    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(18.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text((if (isNew) "New " else "Edit ") + (if (inner) "folder" else "tile"), color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = t.label, onValueChange = { t = t.copy(label = it.take(14)) },
            label = { Text(if (inner) "Name of the folder" else "Name on the tile") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )

        if (!inner) {
        Text("What it does", color = Palette.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = t.kind == TileKind.APP,
                onClick = { t = t.copy(kind = TileKind.APP, packages = t.packages.filterNot { it.startsWith(app.waynephone.FOLDER_ENTRY) }.take(1)) },
                label = { Text("Opens one app") },
            )
            FilterChip(selected = t.kind == TileKind.FOLDER, onClick = { t = t.copy(kind = TileKind.FOLDER) }, label = { Text("Folder of apps") })
        }
        FilterChip(
            selected = t.kind == TileKind.PHONE,
            onClick = { t = t.copy(kind = TileKind.PHONE, packages = listOf(Defaults.dialer(context))) },
            label = { Text("Opens the Phone page") },
        )
        FilterChip(
            selected = t.kind == TileKind.SETTINGS,
            onClick = { t = t.copy(kind = TileKind.SETTINGS, packages = emptyList()) },
            label = { Text("Opens Quick Settings") },
        )
        }
        if (!looksOnly && t.kind != TileKind.SETTINGS && t.kind != TileKind.PHONE) {
        Column(Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (t.packages.isEmpty()) Text("No app chosen yet", color = Palette.Muted, fontSize = 16.sp)
            t.packages.forEach { pkg ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val inside = t.folders.firstOrNull { it.entry == pkg }
                    androidx.compose.runtime.CompositionLocalProvider(LocalFolders provides t.folders.associateBy { it.entry }) {
                        AppIcon(pkg, 32.dp)
                        Text(entryLabel(pkg), color = Palette.Text, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                    }
                    if (inside != null) TextButton(onClick = { folder = inside }) { Text("Edit", color = Palette.Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    if (t.kind == TileKind.FOLDER) {
                        IconButton(onClick = { t = t.without(pkg) }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Remove", tint = Palette.Muted)
                        }
                    }
                }
            }
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    when {
                        t.kind == TileKind.FOLDER -> "Choose apps"
                        t.packages.isEmpty() -> "Choose app"
                        else -> "Change app"
                    },
                    color = Palette.Text,
                )
            }
            if (t.kind == TileKind.FOLDER) OutlinedButton(onClick = { folder = newInnerFolder() }, modifier = Modifier.fillMaxWidth()) {
                Text("Add a folder inside", color = Palette.Text)
            }
        }
        }

        Text("Picture", color = Palette.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TileIcon.entries.forEach { ic ->
                Box(
                    Modifier
                        .size(52.dp)
                        .background(Palette.Card, RoundedCornerShape(12.dp))
                        .border(2.dp, if (ic == t.icon) Palette.Accent else Palette.CardBorder, RoundedCornerShape(12.dp))
                        .clickable { t = t.copy(icon = ic) },
                    contentAlignment = Alignment.Center,
                ) { Icon(ic.vector(), contentDescription = ic.name.lowercase(), tint = Palette.tile(t.color).mark) }
            }
        }

        Text("Color", color = Palette.Muted, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TileColor.entries.forEach { c ->
                val colors = Palette.tile(c)
                Box(
                    Modifier
                        .size(44.dp)
                        .background(colors.fill, CircleShape)
                        .border(if (c == t.color) 4.dp else 2.dp, if (c == t.color) Palette.Accent else colors.border, CircleShape)
                        .clickable { t = t.copy(color = c) },
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel", color = Palette.Text) }
            Button(
                onClick = save,
                enabled = canSave,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
            ) { Text("Save", fontWeight = FontWeight.Bold) }
        }
        if (!isNew && onDelete != null) {
            TextButton(onClick = onDelete) { Text(if (inner) "Remove this folder" else "Remove this tile", color = Palette.Danger) }
        }
    }
}

/** Going back without saving. [onSave] is null when it can't be saved as it is. Back again goes on editing. */
@Composable
private fun AskToSave(about: String, onSave: (() -> Unit)?, onDiscard: () -> Unit, onStay: () -> Unit) {
    // A double tap on Back mustn't press anything here.
    remember { TapGuard.hold() }
    BackHandler(onBack = onStay)
    Column(
        Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(if (onSave != null) "Save your changes?" else "Leave without saving?", color = Palette.Text, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
        Text(about, color = Palette.Soft, fontSize = 20.sp, lineHeight = 26.sp)
        @Composable
        fun Choice(text: String, main: Boolean, onTap: () -> Unit) = Box(
            Modifier.fillMaxWidth().height(72.dp)
                .bigTap(RoundedCornerShape(20.dp), if (main) Palette.Accent else Palette.Card, border = if (main) null else Palette.CardBorder, onTap = onTap),
            contentAlignment = Alignment.Center,
        ) { Text(text, color = if (main) Palette.OnAccent else Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        if (onSave != null) Choice("Save", true, onSave)
        Choice("Keep editing", onSave == null, onStay)
        Choice("Don't save", false, onDiscard)
    }
}

/**
 * Lists installed apps. Single mode returns on the first tap; multi mode keeps a checked list.
 * [ownPages] puts WayneUI's own All Apps and Alarms pages first. [fixed] apps stay ticked: a tap can't untick them.
 * Going back with a changed list asks whether to save it, or with [backKeeps] just keeps it, like Done.
 */
@Composable
internal fun AppPicker(multi: Boolean, selected: List<String>, onDone: (List<String>) -> Unit, onCancel: () -> Unit, ownPages: Boolean = true, fixed: List<String> = emptyList(), backKeeps: Boolean = false) {
    val context = LocalContext.current
    val apps: List<AppInfo> = remember {
        val own = if (ownPages) listOf(AppLauncher.ALL_APPS, AppLauncher.ALARMS) else emptyList()
        own.map { AppInfo(it, AppLauncher.label(context, it)) } + AppLauncher.installedApps(context)
    }
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(selected) }
    var asking by remember { mutableStateOf(false) }
    if (asking) {
        AskToSave("You changed the apps but haven't saved them.", onSave = { onDone(picked) }, onDiscard = onCancel, onStay = { asking = false })
        return
    }
    BackHandler {
        when {
            !multi || picked.toSet() == selected.toSet() -> onCancel()
            backKeeps -> onDone(picked)
            else -> asking = true
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.Ground).systemBarsPadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (multi) "Choose apps" else "Choose an app", color = Palette.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (multi) {
                Button(onClick = { onDone(picked) }, colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent)) {
                    Text("Done", fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = onCancel) { Text("Cancel", color = Palette.Soft) }
            }
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        val shown = apps.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.pkg }) { app ->
                val on = app.pkg in picked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = app.pkg !in fixed) {
                            if (multi) picked = if (on) picked - app.pkg else picked + app.pkg
                            else onDone(listOf(app.pkg))
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (multi) Checkbox(checked = on, enabled = app.pkg !in fixed, onCheckedChange = { picked = if (on) picked - app.pkg else picked + app.pkg })
                    AppIcon(app.pkg, 36.dp)
                    Text(app.label, color = Palette.Text, fontSize = 18.sp, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

/** Shows the chosen town and searches Open-Meteo for another. */
@Composable
private fun WeatherPicker(place: Place?, onPlace: (Place?) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>?>(null) }
    var searching by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(place?.name ?: "Off (no town chosen)", color = Palette.Text, fontSize = 17.sp, modifier = Modifier.weight(1f))
            if (place != null) TextButton(onClick = { onPlace(null) }) { Text("Turn off", color = Palette.Muted) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Town or city") }, modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    searching = true
                    scope.launch {
                        results = withContext(Dispatchers.IO) { WeatherRepo.search(query) }
                        searching = false
                    }
                },
                enabled = query.isNotBlank() && !searching,
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Accent, contentColor = Palette.OnAccent),
            ) { Text(if (searching) "…" else "Find") }
        }
        results?.let { list ->
            if (list.isEmpty()) Text("Nothing found. Check the spelling or your connection.", color = Palette.Muted, fontSize = 14.sp)
            list.forEach { r ->
                Text(
                    r.name, color = Palette.Accent, fontSize = 17.sp,
                    modifier = Modifier.fillMaxWidth().clickable { onPlace(r); results = null; query = "" }.padding(vertical = 8.dp),
                )
            }
        }
    }
}

