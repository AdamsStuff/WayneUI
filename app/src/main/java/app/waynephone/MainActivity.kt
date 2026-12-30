package app.waynephone

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.waynephone.data.PhoneHelp
import app.waynephone.data.alerts
import app.waynephone.data.CalendarRepo
import app.waynephone.data.Event
import app.waynephone.data.Unread
import app.waynephone.data.UnreadStore
import app.waynephone.data.HereLocation
import app.waynephone.data.WeatherRepo
import app.waynephone.ui.AllAppsScreen
import app.waynephone.ui.AllNewScreen
import app.waynephone.ui.ClockScreen
import app.waynephone.ui.FolderScreen
import app.waynephone.ui.HelpScreen
import app.waynephone.ui.HomeScreen
import app.waynephone.ui.PhoneScreen
import app.waynephone.ui.PhoneTab
import app.waynephone.ui.ConfirmCallScreen
import app.waynephone.data.Calls
import app.waynephone.ui.Palette
import app.waynephone.ui.SetupScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    /** Bumped when Home is pressed while the launcher is already showing. */
    private val homePresses = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        Palette.theme = Prefs.theme(this)
        // Wayne's alarms: make sure Android has them (cheap, and covers anything that dropped them).
        app.waynephone.data.AlarmHealth.ensureChannel(this)
        app.waynephone.data.AlarmScheduler.scheduleAll(this)
        app.waynephone.data.UnreadStore.start(this)
        app.waynephone.data.Updater.schedule(this)
        setContent { Root(homePresses.intValue) }
    }

    override fun onResume() {
        super.onResume()
        // Coming back here (after Stop on an alarm, say): don't let a second tap open a tile.
        app.waynephone.ui.TapGuard.hold()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        homePresses.intValue++
    }
}

private sealed interface Screen {
    data object Home : Screen
    data class Folder(val tileId: String) : Screen
    /** A folder's small Edit button: add, move or remove its apps. */
    data class EditFolder(val tileId: String) : Screen
    data class AddApps(val tileId: String) : Screen
    /** A new folder inside this one. */
    data class AddFolder(val tileId: String) : Screen
    /** An inner folder's own name, picture and color. */
    data class NameFolder(val tileId: String) : Screen
    data class MoveApps(val tileId: String) : Screen
    data class RemoveApps(val tileId: String) : Screen
    data class ConfirmRemove(val tileId: String, val pkg: String) : Screen
    data object AllNew : Screen
    data object Phone : Screen
    /** [missed] is set for a missed call's Call button; Cancel returns to [back]. */
    data class ConfirmCall(val name: String, val number: String, val back: Screen = Phone, val missed: Unread? = null) : Screen
    data object AllApps : Screen
    /** Search, from All Apps. */
    data object FindApp : Screen
    data object Setup : Screen
    /** Quick Settings (troubleshooting). For now opened from Setup; how Wayne reaches it is still to decide. */
    data object Help : Screen
    /** Tapping the time: alarms and timer. */
    data object Clock : Screen
    /** Tapping the alarm bar on home: "Turn alarms off?" (or on). */
    data class AlarmSwitch(val turnOn: Boolean) : Screen
}

private const val MINUTE = 60_000L

/** Every Wayne-facing screen is laid out for a 400 dp wide phone, then scaled to the real width. */
internal const val DESIGN_WIDTH_DP = 400f

@Composable
private fun Root(homePresses: Int) {
    val context = LocalContext.current

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(MINUTE - value % MINUTE)
        }
    }

    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    remember(screen) { app.waynephone.ui.TapGuard.hold() }
    var tiles by remember { mutableStateOf(Prefs.tiles(context)) }
    var favorites by remember { mutableStateOf(Prefs.favorites(context)) }
    val phoneUi = remember { app.waynephone.ui.PhoneUiState() }
    var unreadApps by remember { mutableStateOf(Prefs.unreadApps(context)) }
    var showCalendar by remember { mutableStateOf(Prefs.showCalendar(context)) }

    val notified by UnreadStore.items.collectAsState()
    // Missed calls straight from the call log too, in case the phone app's notification is missed.
    var callLogChanges by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { callLogChanges++ }
        }
        runCatching { context.contentResolver.registerContentObserver(android.provider.CallLog.Calls.CONTENT_URI, true, observer) }
        Calls.watchService(context, on = true)
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
            Calls.watchService(context, on = false)
        }
    }
    var loggedMissed by remember { mutableStateOf(emptyList<app.waynephone.data.Unread>()) }
    // For the Phone page's Recent tab; read ahead, so its tile knows whether to open there.
    var recentCalls by remember { mutableStateOf(emptyList<app.waynephone.data.RecentCall>()) }
    // Missed calls from the phone app or its call log (not WhatsApp's), as Recent could list them.
    val missedCalls = remember(notified, loggedMissed) {
        (notified + loggedMissed).filter { it.missedCall && Defaults.isDialer(context, it.pkg) }
    }
    // Their rows were on screen on the Recent tab. Anyone else who rang stays on home.
    val sawMissed = { seen: List<Unread> ->
        seen.forEach { Prefs.setMissedSeenFrom(context, it, it.time) }
        loggedMissed = Calls.unseen(loggedMissed, Prefs.missedSeenFrom(context))
        UnreadStore.sawCalls(context, seen)
    }
    val allUnread = remember(notified, loggedMissed) { Calls.mergeMissed(notified, loggedMissed) }
    // The phone app is about to mark every missed call as read in the call log (it does on any call,
    // and when its list opens): hold on to the callers other than [u] that only came from there.
    // Null: nobody has been dealt with, hold them all.
    val holdOtherCallers = { u: Unread? ->
        u?.let { Prefs.setMissedSeenFrom(context, it) }
        loggedMissed = Calls.unseen(loggedMissed, Prefs.missedSeenFrom(context))
        Calls.unseen(allUnread.filter { it.key.startsWith("calllog|") }, Prefs.missedSeenFrom(context)).forEach { UnreadStore.keep(context, it) }
    }
    // New items stay on home until handled, however old (Adam, 2026-12-17).
    val unread = remember(allUnread, unreadApps) {
        // Voicemail from Android's phone service counts whenever the phone app does.
        val calls = unreadApps.any { Defaults.isDialer(context, it) }
        allUnread.filter { (it.pkg in unreadApps || (it.voicemail && calls)) }
    }

    LaunchedEffect(unread, notified) {
        val known = notified.map { it.key }.toSet()
        app.waynephone.data.ActivityLog.callLog(context, unread.filter { it.key.startsWith("calllog|") && it.key !in known })
    }

    // Calendar: on every return to home and every 5 minutes.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    // On opening the Phone page too, so a call just made shows at the top.
    LaunchedEffect(resumes, now, callLogChanges, screen == Screen.Phone) {
        val (missed, recent) = withContext(Dispatchers.IO) {
            Calls.newMissed(context, Prefs.missedSeen(context), Defaults.dialer(context), Prefs.missedSeenFrom(context)) to Calls.recent(context)
        }
        recentCalls = recent
        // Checked again: a row may have been seen during the read.
        loggedMissed = Calls.unseen(missed, Prefs.missedSeenFrom(context))
    }
    // Leaving for another app: next time, start from home (not a folder).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (screen != Screen.Setup && screen != Screen.Help) screen = Screen.Home }
    var events by remember { mutableStateOf<List<Event>>(emptyList()) }
    var calendarGrants by remember { mutableIntStateOf(0) }
    LaunchedEffect(resumes, now / (5 * MINUTE), showCalendar, calendarGrants) {
        events = if (showCalendar) withContext(Dispatchers.IO) { CalendarRepo.load(context) } else emptyList()
    }

    // The bar on home that says whether his alarms are on, and when the next one rings.
    val alarmChanges by app.waynephone.data.AlarmStore.changes.collectAsState()
    val alarmBar = remember(alarmChanges, now / MINUTE) {
        val all = app.waynephone.data.AlarmStore.alarms(context)
        val next = app.waynephone.data.AlarmMath.nextRing(all, java.time.ZonedDateTime.now()) { app.waynephone.data.AlarmStore.nextOff(context, it) }
        when {
            all.isEmpty() -> app.waynephone.ui.AlarmBar.None
            next == null -> app.waynephone.ui.AlarmBar.Off
            else -> app.waynephone.ui.AlarmBar.On(next)
        }
    }

    // Weather: from the saved reading straight away, then at most every 15 minutes.
    var place by remember { mutableStateOf(Prefs.place(context)) }
    var weatherHere by remember { mutableStateOf(Prefs.weatherHere(context)) }
    var weatherApp by remember { mutableStateOf(Prefs.weatherApp(context)) }
    var weather by remember { mutableStateOf(if (place != null || weatherHere) WeatherRepo.cached(context) else null) }
    var weatherAt by remember { mutableStateOf(0L) }
    LaunchedEffect(resumes, now / (15 * MINUTE), place, weatherHere) {
        if (System.currentTimeMillis() - weatherAt < 15 * MINUTE) return@LaunchedEffect
        // Where the phone is (falls back to the chosen town without a location fix).
        val p = (if (weatherHere) HereLocation.place(context) else null) ?: place
            ?: run { if (!weatherHere) weather = null; return@LaunchedEffect }
        withContext(Dispatchers.IO) { WeatherRepo.load(p) }?.let {
            weather = it
            weatherAt = System.currentTimeMillis()
            WeatherRepo.save(context, it)
        }
    }

    LaunchedEffect(homePresses) { screen = Screen.Home }

    // First open: ask for everything in one go. Calendar and location as dialogs, then notification
    // access (a settings page) if it's still off. The rest is in Home Screen Configuration.
    val askNotifAccess = {
        if (!UnreadStore.hasAccess(context)) {
            if (!AppLauncher.start(context, UnreadStore.accessSettings(context))) {
                AppLauncher.start(context, android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
    }
    val askRuntime = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted[android.Manifest.permission.READ_CALENDAR] == true) calendarGrants++
        if (granted[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true && !weatherHere) {
            Prefs.setWeatherHere(context, true)
            weatherHere = true
        }
        askNotifAccess()
    }
    LaunchedEffect(Unit) {
        if (!Prefs.askedPermissions(context)) {
            Prefs.setAskedPermissions(context)
            askRuntime.launch(
                arrayOf(
                    android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.READ_CALL_LOG, android.Manifest.permission.CALL_PHONE,
                    android.Manifest.permission.READ_CONTACTS,
                ) + (if (android.os.Build.VERSION.SDK_INT >= 33) arrayOf(android.Manifest.permission.POST_NOTIFICATIONS) else emptyArray()),
            )
        }
    }

    // Settings family expects (ringer on, Wi-Fi on...): re-checked every few seconds on home.
    var watch by remember { mutableStateOf(Prefs.watch(context)) }
    var alerts by remember { mutableStateOf(emptyList<app.waynephone.data.HomeAlert>()) }
    // A permission WayneUI relies on was taken away (notification access above all).
    var needs by remember { mutableStateOf(emptyList<app.waynephone.data.Need>()) }
    var needFixes by remember { mutableIntStateOf(0) }
    val fixNeed = app.waynephone.ui.rememberNeedFixer { needFixes++ }
    LaunchedEffect(screen == Screen.Home, resumes, watch, needFixes) {
        while (screen == Screen.Home) {
            needs = if (app.waynephone.data.Watch.PERMISSIONS in watch) app.waynephone.data.Needs.missing(context, showCalendar) else emptyList()
            val today = java.time.LocalDate.now()
            alerts = app.waynephone.data.homeAlerts(
                missed = app.waynephone.data.AlarmStore.missed(context).reversed().map { app.waynephone.data.AlarmMath.missedText(it, today) },
                needs = needs,
                alarmsMayNotRing = app.waynephone.data.AlarmHealth.problems(context).isNotEmpty(),
                phone = PhoneHelp.read(context).alerts(watch),
            )
            app.waynephone.data.ActivityLog.checkPhoneSometimes(context)
            delay(3_000)
        }
    }

    // Pressed Home while an alarm rings: home always shows the way back to its Stop button.
    val ringing by app.waynephone.data.RingService.ringing.collectAsState()

    val open: (Unread) -> Unit = { u ->
        val sent = u.open?.let { AppLauncher.send(it) } ?: false
        // Not opened (its app is being updated, say): it stays on home.
        if (sent || AppLauncher.launch(context, if (u.voicemail) Defaults.dialer(context) else u.pkg, message = true)) {
            // Only this caller: anyone else who rang stays on home.
            if (u.missedCall) holdOtherCallers(u)
            UnreadStore.opened(context, u)
        }
    }
    // From a tile or folder: what was waiting there is seen, once the app has opened.
    val openApp: (String) -> Unit = { pkg ->
        when {
            pkg.startsWith(FOLDER_ENTRY) -> screen = Screen.Folder(pkg.removePrefix(FOLDER_ENTRY))
            // WayneUI's own pages, which aren't real apps.
            pkg == AppLauncher.ALL_APPS -> screen = Screen.AllApps
            pkg == AppLauncher.ALARMS -> screen = Screen.Clock
            else -> if (AppLauncher.launch(context, pkg)) UnreadStore.openedApp(context, pkg)
        }
    }

    fun changeFolder(tileId: String, how: (Tile) -> Tile) {
        tiles = tiles.change(tileId, how)
        Prefs.saveTiles(context, tiles)
    }
    // Which page each folder is on, so Back from an inner folder returns to the same one. Fresh from home.
    val folderPages = remember { mutableMapOf<String, androidx.compose.runtime.MutableIntState>() }
    val innerFolders = remember(tiles) { tiles.innerFolders() }
    // Which page of Remove apps he's on, kept while it asks about one.
    val removePage = remember { mutableIntStateOf(0) }

    // A home screen has nowhere to go back to: Back only steps back to home.
    BackHandler(enabled = screen != Screen.Home && screen != Screen.Setup) { screen = Screen.Home }
    BackHandler(enabled = screen == Screen.Home) { }

    val base = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    // Wayne's phone has font size and zoom maxed; lay out at a fixed design width instead of
    // letting the system font scale overflow the tiles.
    val wayneDensity = Density(base.density * widthDp / DESIGN_WIDTH_DP, fontScale = 1f)
    val setupDensity = Density(base.density, fontScale = base.fontScale.coerceAtMost(1.15f))

    // A missed call's Call button (home and See all): "Call …?" first, then ring.
    val onCallBack: (Unread) -> Unit = { u -> screen = Screen.ConfirmCall(u.from, u.number.orEmpty(), back = screen, missed = u) }
    fun ring(s: Screen.ConfirmCall, whatsApp: Boolean = false) {
        // From the Phone page: calling someone who rang deals with their missed call too.
        val rang = s.missed ?: Calls.missedFrom(missedCalls, s.number)
        // No signal: the phone app says so, and the caller stays on home to try again.
        val goesOut = rang != null && Calls.canGoOut(context, rang, whatsApp)
        val started = if (s.missed != null) app.waynephone.ui.placeCallBack(context, s.missed, whatsApp)
        else Calls.call(context, s.number, whatsApp)
        // In time: WayneUI only hears of the phone app clearing its missed calls after this tap is handled.
        val done = rang.takeIf { goesOut && started }
        holdOtherCallers(done)
        done?.let { UnreadStore.opened(context, it) }
    }

    LaunchedEffect(Unit) { app.waynephone.data.HomePhoto.load(context) }
    val photo = app.waynephone.data.HomePhoto.image

    // Hi-fi's home is light gray, so the status and nav bar icons go dark there (a photo is always darkened).
    val view = androidx.compose.ui.platform.LocalView.current
    val lightBars = Palette.theme == app.waynephone.ui.Theme.HIFI && screen == Screen.Home && photo == null
    androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(background = Palette.Bg, surface = Palette.Bg, primary = Palette.Accent)) {
        CompositionLocalProvider(app.waynephone.ui.LocalCallBack provides onCallBack, app.waynephone.ui.LocalFolders provides innerFolders) {
        Box(Modifier.fillMaxSize().background(Palette.Ground)) {
            when (val s = screen) {
                Screen.Home -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    // Settings that are off go on the Settings tile. Without one, they get a line like the rest.
                    val hasSettingsTile = tiles.any { it.kind == TileKind.SETTINGS }
                    val lines = if (hasSettingsTile) alerts.filter { it.opens != app.waynephone.data.AlertOpens.SETTINGS } else alerts
                    HomeScreen(
                        now = now,
                        weather = weather,
                        tiles = tiles,
                        unread = unread,
                        events = if (showCalendar) events else null,
                        onTile = { t ->
                            when {
                                t.kind == TileKind.FOLDER -> { folderPages.clear(); screen = Screen.Folder(t.id) }
                                t.kind == TileKind.SETTINGS -> screen = Screen.Help
                                t.kind == TileKind.PHONE -> {
                                    val waiting = missedCalls.filter { Calls.waiting(it, Prefs.missedSeen(context), Prefs.missedSeenFrom(context)) }
                                    phoneUi.reset(if (Calls.shownIn(recentCalls, waiting).isEmpty()) PhoneTab.FAVORITES else PhoneTab.RECENT)
                                    screen = Screen.Phone
                                }
                                t.packages.isNotEmpty() -> openApp(t.packages.first())
                            }
                        },
                        onUnread = open,
                        onSeeAll = { screen = Screen.AllNew },
                        onEvent = { e -> AppLauncher.start(context, CalendarRepo.open(e)) },
                        onClockTap = { screen = Screen.Clock },
                        onWeatherTap = weatherApp?.let { pkg -> { AppLauncher.launch(context, pkg); Unit } },
                        onDateTaps = { screen = Screen.Setup },
                        photo = photo,
                        alerts = lines.map { it.text },
                        settingsTag = if (hasSettingsTile) app.waynephone.data.settingsTag(alerts) else null,
                        alarms = alarmBar,
                        // Asks first, either way. With none set up there's nothing to turn on: the alarms page, to add one.
                        onAlarms = { screen = if (alarmBar == app.waynephone.ui.AlarmBar.None) Screen.Clock else Screen.AlarmSwitch(turnOn = alarmBar == app.waynephone.ui.AlarmBar.Off) },
                        ringing = ringing?.title,
                        onRinging = { AppLauncher.start(context, Intent(context, RingActivity::class.java)) },
                        onAlertTap = {
                            // Whatever the line he sees is about.
                            when (lines.firstOrNull()?.opens) {
                                app.waynephone.data.AlertOpens.NEED -> needs.firstOrNull()?.let(fixNeed)
                                app.waynephone.data.AlertOpens.CLOCK -> { screen = Screen.Clock }
                                else -> { screen = Screen.Help }
                            }
                        },
                    )
                }
                is Screen.Folder -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    val tile = tiles.find(s.tileId)
                    val holder = tiles.holderOf(s.tileId)
                    // Inside another folder: Back steps out to that one.
                    BackHandler(enabled = holder != null) { screen = if (holder != null) Screen.Folder(holder.id) else Screen.Home }
                    if (tile == null) LaunchedEffect(Unit) { screen = Screen.Home }
                    else {
                        FolderScreen(
                            tile, unread, onApp = openApp,
                            onEdit = { screen = Screen.EditFolder(tile.id) },
                            page = folderPages.getOrPut(tile.id) { mutableIntStateOf(0) },
                        )
                    }
                }
                is Screen.EditFolder -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    val done = { screen = Screen.Folder(s.tileId) }
                    BackHandler(onBack = done)
                    app.waynephone.ui.EditFolderScreen(
                        label = tiles.find(s.tileId)?.label.orEmpty(),
                        onAdd = { screen = Screen.AddApps(s.tileId) },
                        onAddFolder = { screen = Screen.AddFolder(s.tileId) },
                        onName = if (tiles.holderOf(s.tileId) != null) ({ screen = Screen.NameFolder(s.tileId) }) else null,
                        onMove = { screen = Screen.MoveApps(s.tileId) },
                        onRemove = { removePage.intValue = 0; screen = Screen.RemoveApps(s.tileId) },
                        onDone = done,
                    )
                }
                is Screen.MoveApps -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    val done = { screen = Screen.Folder(s.tileId) }
                    BackHandler(onBack = done)
                    app.waynephone.ui.MoveAppsScreen(
                        apps = tiles.find(s.tileId)?.packages.orEmpty(),
                        onSwap = { a, b -> changeFolder(s.tileId) { it.copy(packages = it.packages.swapped(a, b)) } },
                        onDone = done,
                    )
                }
                is Screen.RemoveApps -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    val done = { screen = Screen.Folder(s.tileId) }
                    BackHandler(onBack = done)
                    app.waynephone.ui.RemoveAppsScreen(
                        apps = tiles.find(s.tileId)?.packages.orEmpty(),
                        // His way to every app: it stays in the last folder on home that has it.
                        keepAllApps = tiles.holderOf(s.tileId) == null && tiles.none { it.id != s.tileId && AppLauncher.ALL_APPS in it.packages },
                        page = removePage,
                        onPick = { screen = Screen.ConfirmRemove(s.tileId, it) },
                        onDone = done,
                    )
                }
                is Screen.ConfirmRemove -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    val back = { screen = Screen.RemoveApps(s.tileId) }
                    BackHandler(onBack = back)
                    app.waynephone.ui.ConfirmRemoveScreen(
                        pkg = s.pkg,
                        onRemove = { changeFolder(s.tileId) { it.without(s.pkg) }; back() },
                        onKeep = back,
                    )
                }
                is Screen.AddApps -> CompositionLocalProvider(LocalDensity provides setupDensity) {
                    val back = { screen = Screen.Folder(s.tileId) }
                    app.waynephone.ui.AppPicker(
                        multi = true,
                        selected = tiles.find(s.tileId)?.packages.orEmpty(),
                        // Wayne can get here, so this only adds: a stray tap can't take out WhatsApp. Remove apps asks first.
                        fixed = tiles.find(s.tileId)?.packages.orEmpty(),
                        onDone = { picked ->
                            // Apps already here keep their places (they may have been moved); new ones go last.
                            changeFolder(s.tileId) { it.copy(packages = (it.packages + picked).distinct()) }
                            back()
                        },
                        onCancel = back,
                    )
                }
                is Screen.AddFolder -> CompositionLocalProvider(LocalDensity provides setupDensity) {
                    val back = { screen = Screen.Folder(s.tileId) }
                    app.waynephone.ui.TileEditor(
                        tile = remember { app.waynephone.ui.newInnerFolder() },
                        isNew = true,
                        inner = true,
                        onSave = { f -> changeFolder(s.tileId) { it.withFolder(f) }; back() },
                        onDelete = null,
                        onCancel = back,
                    )
                }
                is Screen.NameFolder -> CompositionLocalProvider(LocalDensity provides setupDensity) {
                    val back = { screen = Screen.Folder(s.tileId) }
                    val folder = tiles.find(s.tileId)
                    if (folder == null) LaunchedEffect(Unit) { screen = Screen.Home }
                    // Wayne can get here: apps only leave through Remove apps, which asks first.
                    else app.waynephone.ui.TileEditor(
                        tile = folder,
                        isNew = false,
                        inner = true,
                        looksOnly = true,
                        onSave = { f -> changeFolder(s.tileId) { f }; back() },
                        onDelete = null,
                        onCancel = back,
                    )
                }
                Screen.Phone -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    var contactsGrants by remember { mutableIntStateOf(0) }
                    val canContacts = remember(contactsGrants, resumes) { Calls.canReadContacts(context) }
                    val contacts by produceState(emptyList<app.waynephone.data.Contact>(), canContacts, resumes) {
                        value = withContext(Dispatchers.IO) { Calls.contacts(context) }
                    }
                    val askContacts = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    ) { contactsGrants++ }
                    PhoneScreen(
                        state = phoneUi,
                        now = now,
                        favorites = favorites,
                        recent = recentCalls,
                        missed = missedCalls,
                        onMissedSeen = sawMissed,
                        contacts = contacts,
                        canReadContacts = canContacts,
                        onAllowContacts = { askContacts.launch(android.Manifest.permission.READ_CONTACTS) },
                        onCall = { name, number -> screen = Screen.ConfirmCall(name, number) },
                    )
                }
                is Screen.ConfirmCall -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    // Phone permission missing (e.g. installed before the Phone page): ask now, then ring.
                    // If it's refused, Calls.call falls back to the keypad with the number filled in.
                    val askCall = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                    ) { ring(s) }
                    // Someone on WhatsApp: Wayne picks a phone call or a WhatsApp call (that one needs no phone permission).
                    val hasWhatsApp = remember(s) { Calls.whatsAppCall(context, s.number) != null }
                    ConfirmCallScreen(
                        name = s.name,
                        onCall = {
                            // A missed call with no number (e.g. WhatsApp) rings through that app; no phone permission needed.
                            if (Calls.canCall(context) || s.number.isEmpty()) ring(s)
                            else askCall.launch(android.Manifest.permission.CALL_PHONE)
                        },
                        onCancel = { screen = s.back },
                        onWhatsApp = if (hasWhatsApp) ({ ring(s, whatsApp = true) }) else null,
                    )
                }
                Screen.AllApps -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    AllAppsScreen(onApp = openApp, onSearch = { screen = Screen.FindApp })
                }
                Screen.FindApp -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    BackHandler { screen = Screen.AllApps }
                    app.waynephone.ui.FindAppScreen(onApp = openApp)
                }
                Screen.AllNew -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    AllNewScreen(now, unread, onOpen = open)
                }
                Screen.Clock -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    ClockScreen(now, onHome = { screen = Screen.Home })
                }
                is Screen.AlarmSwitch -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    app.waynephone.ui.AlarmSwitchScreen(s.turnOn, onChange = { screen = Screen.Clock }, onDone = { screen = Screen.Home })
                }
                Screen.Help -> CompositionLocalProvider(LocalDensity provides wayneDensity) {
                    HelpScreen()
                }
                Screen.Setup -> CompositionLocalProvider(LocalDensity provides setupDensity) {
                    SetupScreen(
                        tiles = tiles,
                        onTiles = { tiles = it; Prefs.saveTiles(context, it) },
                        favorites = favorites,
                        onFavorites = { favorites = it; Prefs.saveFavorites(context, it) },
                        unreadApps = unreadApps,
                        onUnreadApps = { unreadApps = it; Prefs.saveUnreadApps(context, it) },
                        place = place,
                        onPlace = { p ->
                            Prefs.setPlace(context, p)
                            WeatherRepo.clearCache(context)
                            weather = null
                            weatherAt = 0L
                            place = p
                        },
                        weatherApp = weatherApp,
                        onWeatherApp = { weatherApp = it; Prefs.setWeatherApp(context, it) },
                        weatherHere = weatherHere,
                        onWeatherHere = { on ->
                            Prefs.setWeatherHere(context, on)
                            WeatherRepo.clearCache(context)
                            weather = null
                            weatherAt = 0L
                            weatherHere = on
                        },
                        showCalendar = showCalendar,
                        onShowCalendar = { showCalendar = it; Prefs.setShowCalendar(context, it) },
                        watch = watch,
                        onWatch = { watch = it; Prefs.setWatch(context, it) },
                        onPreviewHelp = { screen = Screen.Help },
                        onCalendarGranted = { calendarGrants++ },
                        onDone = { screen = Screen.Home },
                    )
                }
            }
        }
        }
    }
}
