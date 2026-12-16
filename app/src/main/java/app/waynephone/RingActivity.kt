package app.waynephone

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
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
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.waynephone.data.AlarmScheduler
import app.waynephone.data.RingService
import app.waynephone.data.Ringing
import app.waynephone.ui.Palette
import app.waynephone.ui.bigTap
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope

/**
 * The page an alarm or the timer opens, over the lock screen too: one huge Stop button, no swiping
 * and no PIN. It closes itself once the ringing stops, however it was stopped.
 */
class RingActivity : ComponentActivity() {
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
    }

    override fun onStop() {
        RingService.screenShown(false)
        super.onStop()
    }
}

@Composable
fun RingScreen(r: Ringing, onStop: () -> Unit, onSnooze: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(1_000) }
    }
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
                    .bigTap(RoundedCornerShape(22.dp), Palette.Card, border = Palette.CardBorder) { onSnooze() }
                    .padding(vertical = 26.dp),
            )
        }
    }
}
