package com.baleno.companion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.fuelStats
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.driveScore
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Rajdhani
import com.baleno.companion.util.ArrivalAssist
import com.baleno.companion.util.Fmt

/**
 * Audi/BMW-style goodbye: after a minute parked at the end of a drive, a light sweeps across and
 * a summary card shows the trip, scores, cost and the parking QR. Tap anywhere to close.
 */
@Composable
fun GoodbyeOverlay(onDismiss: () -> Unit) {
    val live by Live.status.collectAsState()
    val gps by Gps.health.collectAsState()
    val settings by BalenoApp.repo.settings.collectAsState()
    val fuel by BalenoApp.repo.fuel.collectAsState(initial = emptyList())
    val kmpl = remember(fuel) { fuelStats(fuel).avgKmpl ?: settings.defaultKmpl }
    val km = live.tripDistanceM / 1000.0
    val minutes = live.tripStart?.let { (System.currentTimeMillis() - it) } ?: 0L
    val eco = (100 - live.ecoEvents * 5 / (maxOf(km, 1.0) / 10.0)).toInt().coerceIn(0, 100)

    val reveal = remember { Animatable(0f) }
    val sweep = remember { Animatable(-0.3f) }
    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
        sweep.animateTo(1.3f, tween(1400, easing = FastOutSlowInEasing))
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f * reveal.value)).pressable(onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(760.dp).graphicsLayer { alpha = reveal.value; scaleX = 0.94f + 0.06f * reveal.value; scaleY = scaleX }) {
            Panel(Modifier.fillMaxWidth(), padding = 22.dp) {
                Text(
                    if (settings.driverName.isBlank()) "Have a good day" else "Have a good day, ${settings.driverName.trim()}",
                    fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 34.sp,
                )
                Text("Trip summary", style = MaterialTheme.typography.labelLarge, color = Muted)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row {
                            SummaryCell(Fmt.num(km), "km", Modifier.weight(1f))
                            SummaryCell(Fmt.duration(minutes), "time", Modifier.weight(1f))
                            SummaryCell(Fmt.money(km / kmpl * settings.fuelPricePerL), "fuel cost", Modifier.weight(1f))
                        }
                        Row {
                            SummaryCell(live.driveScore.toString(), "drive score", Modifier.weight(1f))
                            SummaryCell(eco.toString(), "eco score", Modifier.weight(1f))
                            SummaryCell("${live.tripMaxKmh.toInt()}", "top km/h", Modifier.weight(1f))
                        }
                    }
                    val lat = gps.lat
                    val lon = gps.lon
                    if (lat != null && lon != null) {
                        Spacer(Modifier.width(18.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            QrCode(parkingLink(lat, lon), 132.dp)
                            Text("Scan: where I parked", style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Tap anywhere to close", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
            // Light sweep across the card, like a welcome/goodbye light show.
            Canvas(Modifier.matchParentSize().clip(RoundedCornerShape(24.dp))) {
                val x = size.width * sweep.value
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.18f), Accent.copy(alpha = 0.12f), Color.Transparent),
                        start = Offset(x - size.width * 0.25f, 0f), end = Offset(x + size.width * 0.25f, size.height),
                    )
                )
            }
        }
    }
}

@Composable
private fun SummaryCell(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, fontFamily = Orbitron, fontWeight = FontWeight.Medium, fontSize = 26.sp, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
    }
}

/** "Going to Baner? Usual at this time · Navigate" — BMW-style arrival assist chip. */
@Composable
fun ArrivalChip(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val settings by repo.settings.collectAsState()
    val live by Live.status.collectAsState()
    val gps by Gps.health.collectAsState()
    val tick by rememberNow(10 * 60_000L)
    val lat = gps.lat
    val lon = gps.lon
    val suggestion by produceState<com.baleno.companion.util.ArrivalSuggestion?>(null, tick, lat != null, settings.arrivalAssist) {
        value = if (settings.arrivalAssist && lat != null && lon != null) {
            runCatching { ArrivalAssist.suggest(context, repo, lat, lon, System.currentTimeMillis()) }.getOrNull()
        } else null
    }
    val s = suggestion
    if (s == null || live.tripDistanceM > 3000) return
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(LocalPalette.current.chip)
            .pressable { navigateTo(context, "${s.lat},${s.lon}", s.label) }
            .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Going to ${s.label}?", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(AccentBrush).padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(Icons.Filled.Navigation, contentDescription = null, tint = com.baleno.companion.ui.theme.OnAccent, modifier = Modifier.padding(end = 4.dp).width(16.dp))
            Text("Go", style = MaterialTheme.typography.labelLarge, color = com.baleno.companion.ui.theme.OnAccent)
        }
    }
}
