package app.waynephone

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.OneShotPreDrawListener
import app.waynephone.data.AlarmScheduler
import app.waynephone.data.RingService
import app.waynephone.data.Ringing
import app.waynephone.ui.Palette
import app.waynephone.ui.TapGuard
import app.waynephone.ui.bigTap
import app.waynephone.ui.tourSpot
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

/**
 * The page an alarm or the timer opens, over the lock screen too: one huge Stop button, no swiping
 * and no PIN. It closes itself once the ringing stops, however it was stopped.
 */
class RingActivity : ComponentActivity() {
    /** Counts the times taps were held, so the page can dim its buttons meanwhile. */
    private val holds = mutableIntStateOf(0)
    /** Coming on screen, not yet in front. */
    private var arriving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Before the first unlock after a restart, the family's settings can't be read yet.
        runCatching { Palette.theme = Prefs.theme(this) }
        // Close as soon as the ringing stops, however it was stopped (Stop here, the notification, ringing out).
        lifecycleScope.launch { RingService.ringing.collect { if (it == null) finish() } }
        setContent {
            val ringing by RingService.ringing.collectAsState()
            // Back doesn't close it: only Stop or Snooze does.
            BackHandler { }
            val base = LocalDensity.current
            val widthDp = LocalConfiguration.current.screenWidthDp.toFloat()
            ringing?.let { r ->
                CompositionLocalProvider(LocalDensity provides Density(base.density * widthDp / DESIGN_WIDTH_DP, fontScale = 1f)) {
                    RingScreen(
                        r,
                        holds = holds.intValue,
                        // The page closes itself (above) unless another alarm was waiting behind this one.
                        onStop = { RingService.stop(this@RingActivity) },
                        onSnooze = { RingService.snooze(this@RingActivity) },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        RingService.screenShown(true)
        arriving = true
        OneShotPreDrawListener.add(window.decorView) { holdTaps(TapGuard.ALARM_MS) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        // Already on screen and only the notification shade closed: the usual short hold will do.
        holdTaps(if (arriving) TapGuard.ALARM_MS else TapGuard.HOLD_MS)
        arriving = false
    }

    /**
     * This page can come up over another app just as Wayne taps there. That tap must not stop his
     * alarm, so Stop and Snooze wait a moment from when the page is really showing.
     */
    private fun holdTaps(ms: Long) {
        TapGuard.hold(ms)
        holds.intValue++
    }

    override fun onStop() {
        RingService.screenShown(false)
        super.onStop()
    }
}

/** Drops a touch that began while taps were held, however late the finger lifts. */
private fun Modifier.ignoreEarlyTouch(): Modifier = pointerInput(Unit) {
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

/** [holds] changes whenever taps are held again. */
@Composable
fun RingScreen(r: Ringing, holds: Int, onStop: () -> Unit, onSnooze: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1_000) }
    }
    // Only the look: whether a tap counts is always decided by TapGuard itself.
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(holds, r) {
        ready = false
        while (TapGuard.leftMs() > 0L) withFrameNanos { }
        ready = true
    }
    val dim = if (ready) 1f else 0.6f
    val ink = Palette.tile(if (r.slot == AlarmScheduler.TIMER) TileColor.TEAL else TileColor.ORANGE)
    Column(
        Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            if (r.slot == AlarmScheduler.TIMER) Icons.Outlined.Timer else Icons.Outlined.Alarm,
            contentDescription = null, tint = ink.mark, modifier = Modifier.size(60.dp),
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(TimeText.clock(now, zone), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold, lineHeight = 74.sp)
            Text(TimeText.amPm(now, zone), color = Palette.Soft, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 10.dp))
        }
        Text(TimeText.date(now, zone), color = Palette.Soft, fontSize = 22.sp)
        Text(r.title, color = ink.mark, fontSize = 42.sp, fontWeight = FontWeight.Bold, lineHeight = 46.sp, textAlign = TextAlign.Center)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .tourSpot("stop")
                .alpha(dim)
                .ignoreEarlyTouch()
                .bigTap(RoundedCornerShape(36.dp), ink.mark, pressed = ink.border) { onStop() },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.Stop, contentDescription = null, tint = Color.Black, modifier = Modifier.size(80.dp))
            Text("Stop", color = Color.Black, fontSize = 64.sp, fontWeight = FontWeight.Bold)
        }
        if (r.canSnooze) {
            Text(
                "Snooze 10 min", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 84.dp)
                    .alpha(dim)
                    .ignoreEarlyTouch()
                    .bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder) { onSnooze() }
                    .padding(vertical = 26.dp),
            )
        }
    }
}
