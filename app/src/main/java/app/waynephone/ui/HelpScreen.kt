package app.waynephone.ui

import android.media.AudioManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AirplanemodeActive
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.SignalCellularAlt
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.waynephone.AppLauncher
import app.waynephone.TileColor
import app.waynephone.data.PhoneHelp
import app.waynephone.data.Switchable
import app.waynephone.data.Vpn
import app.waynephone.data.tooQuiet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "Quick Settings": the usual reasons a phone seems broken, each in plain words. Yellow rows are
 * problems; tapping one fixes it, or opens Android's own switch where an app isn't allowed to.
 */
@Composable
fun HelpScreen() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    // Re-read every couple of seconds so a fix shows up straight away.
    LaunchedEffect(Unit) { while (true) { delay(2_000); tick++ } }
    val s = remember(tick) { PhoneHelp.read(context) }
    val needs = remember(tick) {
        if (app.waynephone.data.Watch.PERMISSIONS in app.waynephone.Prefs.watch(context))
            app.waynephone.data.Needs.missing(context, app.waynephone.Prefs.showCalendar(context))
        else emptyList()
    }
    val fixNeed = rememberNeedFixer { tick++ }
    var restartSteps by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun open(intent: android.content.Intent) {
        if (!AppLauncher.start(context, intent)) Toast.makeText(context, "Couldn't open that", Toast.LENGTH_SHORT).show()
    }

    fun openDndSettings() {
        if (!AppLauncher.start(context, PhoneHelp.dndSettings())) open(PhoneHelp.soundSettings())
    }

    fun turnDndOff() {
        if (!PhoneHelp.dndOff(context)) {
            openDndSettings()
            return
        }
        // Android applies it a moment later, or not at all (see dndOff): look again, and if it's
        // still on and he hasn't left this page, show Android's own switch.
        scope.launch {
            delay(500)
            if (PhoneHelp.read(context).dndOn && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) openDndSettings()
            tick++
        }
    }

    // Just back from Silent: Do Not Disturb is on its way off, so no row that would shift the tiles.
    var settling by remember { mutableStateOf(false) }
    fun ringAgain(wasSilent: Boolean) {
        if (!PhoneHelp.ringerOn(context)) {
            open(PhoneHelp.volumePanel())
            return
        }
        if (!wasSilent) return
        settling = true
        // Do Not Disturb that came with Silent goes a moment later. If something else keeps it on,
        // or the volume is low, calls could still be missed, so deal with that too.
        scope.launch {
            delay(500)
            val now = PhoneHelp.read(context)
            if (now.dndOn && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) turnDndOff()
            else if (now.tooQuiet) PhoneHelp.ringerOn(context)
            settling = false
            tick++
        }
    }

    val vpnApp = remember { Vpn.app(context) }
    // What Wayne just asked the VPN for, until it gets there.
    var vpnWanted by remember { mutableStateOf<Boolean?>(null) }
    if (vpnWanted == s.vpnOn) vpnWanted = null
    LaunchedEffect(vpnWanted) {
        if (vpnWanted == null) return@LaunchedEffect
        delay(10_000)
        // It didn't take (signed out, or never allowed): show the app itself, if he's still on this page.
        vpnWanted = null
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) vpnApp?.let { AppLauncher.launch(context, it) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Palette.Ground)
            .systemBarsPadding()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text("Quick Settings", color = Palette.Text, fontSize = 40.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp))
        val scroll = rememberScrollState()
        // The restart steps open below the tiles, off screen: bring them into view (Wayne doesn't swipe).
        LaunchedEffect(restartSteps) {
            if (restartSteps) {
                androidx.compose.runtime.withFrameNanos { } // the card laid out first
                scroll.animateScrollTo(scroll.maxValue)
            }
        }
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Problems the six tiles don't cover, each a wide row on top, only while they're wrong.
            needs.forEach { n ->
                HelpTile(
                    tile(Icons.Outlined.Lock, n.title, "Tap to allow", ok = false, action = null) { fixNeed(n) },
                    Modifier.fillMaxWidth(), square = false,
                )
            }
            if (s.dndOn && !settling) {
                HelpTile(
                    tile(Icons.Outlined.DoNotDisturbOn, "Do Not Disturb", "On: calls are silent. Tap to turn off", ok = false, action = null) {
                        turnDndOff()
                        tick++
                    },
                    Modifier.fillMaxWidth(), square = false,
                )
            }
            // The VPN row and a problem row together would push the last tiles off the screen (Wayne
            // doesn't swipe), so the tiles get shorter then.
            val shape = if (vpnApp != null && (needs.isNotEmpty() || (s.dndOn && !settling))) 1.22f else 1f
            // Six square tiles, two across. The helper, when it's on, taps the switch for Wi-Fi and
            // for data or airplane mode that needs fixing; otherwise Android's own switch opens.
            TileRow(
                tile(Icons.Outlined.Wifi, "Wi-Fi",
                    when {
                        !s.wifiOn -> "Off"
                        s.wifiConnected -> "Connected"
                        else -> "On"
                    },
                    ok = s.wifiOn, action = null,
                ) { PhoneHelp.flip(context, Switchable.WIFI, ::open); tick++ },
                tile(Icons.Outlined.SignalCellularAlt, "Mobile data",
                    if (s.mobileDataOn) "On" else "Off",
                    // Off only matters when there's no Wi-Fi either.
                    ok = s.mobileDataOn || s.internetVia != null, action = null,
                ) { PhoneHelp.flip(context, Switchable.DATA, ::open); tick++ },
                shape,
            )
            TileRow(
                tile(
                    when (s.ringerMode) {
                        AudioManager.RINGER_MODE_NORMAL -> Icons.Outlined.NotificationsActive
                        AudioManager.RINGER_MODE_VIBRATE -> Icons.Outlined.Vibration
                        else -> Icons.Outlined.NotificationsOff
                    },
                    "Ringer",
                    when {
                        s.tooQuiet -> "Too quiet"
                        s.ringerMode == AudioManager.RINGER_MODE_NORMAL -> "Ring"
                        s.ringerMode == AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                        else -> "Silent"
                    },
                    ok = s.ringerMode == AudioManager.RINGER_MODE_NORMAL && !s.tooQuiet, action = null,
                ) {
                    // Ring, Vibrate, Silent, Ring. Silent is skipped where family hasn't allowed it, and
                    // too quiet always goes to a louder Ring.
                    val now = PhoneHelp.read(context)
                    when {
                        now.ringerMode == AudioManager.RINGER_MODE_NORMAL && !now.tooQuiet -> PhoneHelp.vibrate(context)
                        now.ringerMode == AudioManager.RINGER_MODE_VIBRATE && PhoneHelp.silence(context) -> {}
                        else -> ringAgain(wasSilent = now.ringerMode == AudioManager.RINGER_MODE_SILENT)
                    }
                    tick++
                },
                tile(Icons.Outlined.AirplanemodeActive, "Airplane mode",
                    if (s.airplaneOn) "On" else "Off",
                    ok = !s.airplaneOn, action = null,
                ) { PhoneHelp.flip(context, Switchable.AIRPLANE, ::open); tick++ },
                shape,
            )
            TileRow(
                // Opens Android's power menu through the Quick Settings helper; without it, the button steps.
                tile(Icons.Outlined.RestartAlt, "Restart", "Fixes most issues", ok = true, action = null) {
                    if (!PhoneHelp.showPowerMenu()) restartSteps = !restartSteps
                },
                tile(Icons.Outlined.Settings, "Settings", "All settings", ok = true, action = null) {
                    open(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
                },
                shape,
            )
            // Only on a phone with a VPN app. Never yellow: calls and texts work either way.
            if (vpnApp != null) {
                HelpTile(
                    tile(Icons.Outlined.VpnKey, "VPN",
                        when {
                            vpnWanted == true -> "Turning on…"
                            vpnWanted == false -> "Turning off…"
                            Vpn.canSwitch(vpnApp) -> if (s.vpnOn) "On" else "Off"
                            else -> "${if (s.vpnOn) "On" else "Off"}. Tap to open ${AppLauncher.label(context, vpnApp)}"
                        },
                        ok = true, action = null,
                    ) {
                        // A second tap while it's still changing does nothing, rather than undoing the first.
                        val on = !Vpn.isOn(context)
                        when {
                            vpnWanted != null -> {}
                            Vpn.canSwitch(vpnApp) && Vpn.switch(context, on) -> vpnWanted = on
                            else -> AppLauncher.launch(context, vpnApp)
                        }
                        tick++
                    },
                    Modifier.fillMaxWidth(), square = false,
                )
            }
            if (restartSteps) {
                // No restart helper turned on: say how to do it by hand (A54: side key + volume down).
                Column(
                    Modifier.fillMaxWidth().background(Palette.Card, RoundedCornerShape(20.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("To restart:", color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("1. Press and hold the side button and the volume-down button together for 2 seconds.", color = Palette.Soft, fontSize = 21.sp, lineHeight = 27.sp)
                    Text("2. Tap Restart, then tap Restart again.", color = Palette.Soft, fontSize = 21.sp, lineHeight = 27.sp)
                    Text("The phone comes back to this home screen in about a minute.", color = Palette.Muted, fontSize = 19.sp, lineHeight = 25.sp)
                }
            }
        }
    }
}

/** What one Quick Settings tile shows and does. */
private class HelpItem(
    val icon: ImageVector, val title: String, val state: String, val ok: Boolean,
    val action: String?, val calmAction: Boolean, val onTap: () -> Unit,
)

/** [calmAction]: a gray button rather than a yellow "fix this" one (flashlight, restart). */
private fun tile(
    icon: ImageVector, title: String, state: String, ok: Boolean, action: String?,
    calmAction: Boolean = false, onTap: () -> Unit,
) = HelpItem(icon, title, state, ok, action, calmAction, onTap)

@Composable
private fun TileRow(left: HelpItem, right: HelpItem, shape: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HelpTile(left, Modifier.weight(1f), shape = shape)
        HelpTile(right, Modifier.weight(1f), shape = shape)
    }
}

/**
 * Same dark card for every tile; a problem shows as a yellow icon with a "!" badge and a bold
 * yellow state. Square in the grid, or a little shorter ([shape], width to height); [square] false for a wide row.
 */
@Composable
private fun HelpTile(item: HelpItem, modifier: Modifier, square: Boolean = true, shape: Float = 1f) {
    val ok = item.ok
    val base = modifier
        .then(if (square) Modifier.aspectRatio(shape) else Modifier.heightIn(min = 84.dp))
        .bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder) { item.onTap() }
    val icon: @Composable (Dp) -> Unit = { size ->
        Box {
            Icon(item.icon, contentDescription = null, tint = if (ok) Palette.Blue else Palette.Accent, modifier = Modifier.size(size))
            if (!ok) {
                Text(
                    "!", color = Palette.OnAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-6).dp).size(22.dp).background(Palette.Accent, CircleShape),
                )
            }
        }
    }
    val state: @Composable () -> Unit = {
        Text(
            item.state, color = if (ok) Palette.Muted else Palette.Accent, fontSize = 19.sp,
            fontWeight = if (ok) FontWeight.Normal else FontWeight.Bold, maxLines = if (square) 1 else 2, overflow = TextOverflow.Ellipsis,
        )
    }
    if (square) {
        Column(
            base.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            icon(46.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, color = Palette.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                state()
            }
        }
    } else {
        Row(
            base.padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            icon(34.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, color = Palette.Text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                state()
            }
        }
    }
}
