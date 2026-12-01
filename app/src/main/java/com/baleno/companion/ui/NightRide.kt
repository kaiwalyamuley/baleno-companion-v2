package com.baleno.companion.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.tracking.Live
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.util.Fmt
import kotlinx.coroutines.flow.MutableStateFlow

/** Night ride: screen almost off for dark highways, with a faint speed and clock. */
object NightRide {
    val on = MutableStateFlow(false)
    fun start() { on.value = true }
}

@Composable
fun NightRideOverlay() {
    val active by NightRide.on.collectAsState()
    if (!active) return
    val context = LocalContext.current
    val live by Live.status.collectAsState()
    val now by rememberNow(15_000)
    // Lowest brightness while it's on; your previous brightness returns on wake.
    val activity = context as? android.app.Activity
    DisposableEffect(Unit) {
        val w = activity?.window
        val before = w?.attributes?.screenBrightness
        w?.let { it.attributes = it.attributes.apply { screenBrightness = 0.01f } }
        onDispose { if (w != null && before != null) w.attributes = w.attributes.apply { screenBrightness = before } }
    }
    // A very slow drift so the faint digits never burn in.
    val t = rememberInfiniteTransition(label = "night")
    val dx by t.animateFloat(-30f, 30f, infiniteRepeatable(tween(60_000), RepeatMode.Reverse), label = "ndx")
    val dim = Color(0xFF7A2A22)   // deep red keeps your night vision
    val over = live.overspeed
    Box(Modifier.fillMaxSize().background(Color.Black).pressable { NightRide.on.value = false }, contentAlignment = Alignment.Center) {
        Column(Modifier.offset(dx.dp, 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    if (live.gpsFix) live.speedKmh.toInt().toString() else "--",
                    fontFamily = Orbitron, fontSize = 96.sp, color = if (over) Color(0xFFB83A2E) else dim,
                )
                Text(" km/h", fontSize = 20.sp, color = dim.copy(alpha = 0.7f), modifier = Modifier.padding(bottom = 18.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(Fmt.clock(now), fontFamily = Orbitron, fontSize = 26.sp, color = dim.copy(alpha = 0.8f))
            Spacer(Modifier.height(18.dp))
            Text("Night ride · tap to wake", fontSize = 14.sp, color = dim.copy(alpha = 0.55f))
        }
    }
}
