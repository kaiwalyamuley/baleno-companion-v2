package com.baleno.companion.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.tracking.Gps
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.LiveStatus
import com.baleno.companion.tracking.driveScore
import com.baleno.companion.tracking.limitOr
import androidx.compose.foundation.border
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.AccentBrush
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.OnAccent
import com.baleno.companion.ui.theme.Rajdhani
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.Weather
import com.baleno.companion.util.WeatherNow
import kotlinx.coroutines.delay

/**
 * Driving mode: true above 20 km/h, false again only after ~10 s below 8 km/h,
 * so stopping at a signal doesn't flip the screen back and forth.
 */
@Composable
fun rememberDrivingMode(live: LiveStatus, enabled: Boolean): Boolean {
    var active by remember { mutableStateOf(false) }
    val fast = live.gpsFix && live.speedKmh > 20
    val slow = !live.gpsFix || live.speedKmh < 8
    LaunchedEffect(enabled, fast, slow) {
        when {
            !enabled -> active = false
            fast -> active = true
            slow && active -> { delay(10_000); active = false }
        }
    }
    return active
}

/** Big, simple screen while moving: speed, the song with huge buttons, two shortcuts. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DrivingHome() {
    val context = LocalContext.current
    val live by Live.status.collectAsState()
    val settings by BalenoApp.repo.settings.collectAsState()
    val music = rememberMusicUi()
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Speedometer(
                speedKmh = live.speedKmh, hasFix = live.gpsFix, limitKmh = live.limitOr(settings.speedLimitKmh),
                overspeed = live.overspeed, minimal = true, modifier = Modifier.fillMaxWidth().weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (live.roadLimit) { LimitSign(live.limitKmh); Spacer(Modifier.width(10.dp)) }
                if (live.tripId != null) ScoreChip(live.driveScore)
            }
        }
        Column(Modifier.weight(1.1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            RoadAlertBanner(live.roadAlert)
            EcoTipBanner(live.ecoTip)
            Panel(Modifier.fillMaxWidth().weight(1f), padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArtBox(music.track?.art, music.playing, Modifier.size(96.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            music.track?.title ?: if (music.playing) "Playing" else "Nothing playing",
                            fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 30.sp, maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        )
                        Text(music.track?.artist.orEmpty(), color = Muted, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    BigRound(Icons.Filled.SkipPrevious, 84.dp) { previous(context) }
                    BigRound(if (music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, 112.dp, filled = true) { playPause(context) }
                    BigRound(Icons.Filled.SkipNext, 84.dp) { next(context) }
                }
                Spacer(Modifier.weight(0.4f))
                VolumeRow(music.am, music.now)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                BigButton("Home", Icons.Filled.Home, Modifier.weight(1f)) { navigateTo(context, settings.homeAddress, "Home") }
                BigButton("Petrol", Icons.Filled.LocalGasStation, Modifier.weight(1f)) { searchNearby(context, "petrol pump") }
            }
        }
    }
}

@Composable
private fun BigRound(icon: ImageVector, size: androidx.compose.ui.unit.Dp, filled: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.pressable(onClick).size(size).clip(CircleShape)
            .then(if (filled) Modifier.background(AccentBrush) else Modifier.background(p.chip)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) OnAccent else p.text, modifier = Modifier.size(size * 0.5f))
    }
}

/** Speed camera / speed breaker warning, slides in for a few seconds. */
@Composable
fun RoadAlertBanner(text: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = text != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        val camera = text?.startsWith("Speed camera") == true
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background((if (camera) Bad else Warn).copy(alpha = 0.9f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = com.baleno.companion.ui.theme.OnAlert, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(12.dp))
            Text(text.orEmpty(), color = com.baleno.companion.ui.theme.OnAlert, fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1)
        }
    }
}

/** Eco trainer tip, green and calm. */
@Composable
fun EcoTipBanner(text: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = text != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier,
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(Good.copy(alpha = 0.18f))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Eco, contentDescription = null, tint = Good, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(text.orEmpty(), fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 2)
        }
    }
}

/**
 * Head-up strip: speed (and limit, next turn) pinned to the top-left of every screen while
 * driving, so it's never hidden behind Media, Phone or Settings.
 */
@Composable
fun HudStrip(modifier: Modifier = Modifier) {
    val live by Live.status.collectAsState()
    val nav by com.baleno.companion.media.NavWatcher.instruction.collectAsState()
    val p = LocalPalette.current
    Row(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(if (p.dark) Color(0xE6101419) else Color(0xE6FFFFFF))
            .border(1.dp, if (live.overspeed) Bad else p.borderTop, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (live.gpsFix) live.speedKmh.toInt().toString() else "--",
            fontFamily = com.baleno.companion.ui.theme.Orbitron, fontSize = 26.sp,
            color = if (live.overspeed) Bad else p.text,
        )
        Text(" km/h", style = MaterialTheme.typography.labelMedium, color = Muted)
        if (live.roadLimit) { Spacer(Modifier.width(8.dp)); LimitSign(live.limitKmh, 30.dp) }
        nav?.let { n ->
            Spacer(Modifier.width(12.dp))
            Box(Modifier.size(width = 1.dp, height = 24.dp).background(p.borderTop))
            Spacer(Modifier.width(12.dp))
            Text(n.distance, fontWeight = FontWeight.SemiBold, color = Accent2)
            Spacer(Modifier.width(6.dp))
            Text(n.instruction, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 260.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Round road sign with the current limit (red ring), like a real speed-limit sign. */
@Composable
fun LimitSign(limit: Int, size: androidx.compose.ui.unit.Dp = 46.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(if (com.baleno.companion.ui.theme.Look.red) Color(0xFFCFC2BF) else Color.White)
            .border((size.value * 0.11f).dp, Color(0xFFE11D2E), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(limit.toString(), color = Color(0xFF111111), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.38f).sp)
    }
}

@Composable
fun ScoreChip(score: Int) {
    val c = when { score >= 80 -> Good; score >= 60 -> Warn; else -> Bad }
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.15f)).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(8.dp))
        Text("Drive score $score", style = MaterialTheme.typography.labelLarge, color = c)
    }
}

// ───────────── Weather ─────────────

private fun weatherIcon(w: WeatherNow): ImageVector = when {
    w.code in 95..99 -> Icons.Filled.FlashOn
    w.code in 51..67 || w.code in 80..82 -> Icons.Filled.Grain
    w.code in 71..77 || w.code == 85 || w.code == 86 -> Icons.Filled.AcUnit
    w.code >= 2 -> Icons.Filled.WbCloudy
    !w.isDay -> Icons.Filled.NightsStay
    else -> Icons.Filled.WbSunny
}

/** "☀ 28° · Clear · 31°/22°", refreshed every 30 min while online. */
@Composable
fun WeatherChip(modifier: Modifier = Modifier, compact: Boolean = false) {
    val enabled = BalenoApp.repo.settings.collectAsState().value.weather
    val gps by Gps.health.collectAsState()
    val online by rememberOnline()
    val w by Weather.now.collectAsState()
    val lat = gps.lat
    val lon = gps.lon
    val tick by rememberNow(60_000)
    LaunchedEffect(enabled, online, lat != null, tick / (10 * 60_000)) {
        if (enabled && online && lat != null && lon != null) Weather.refreshIfStale(lat, lon)
    }
    val now = w
    if (!enabled || now == null) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(weatherIcon(now), contentDescription = now.description, tint = Accent2, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text("${now.tempC}°", fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        if (!compact) {
        Spacer(Modifier.width(8.dp))
        Text(
            "${now.description} · ${now.maxC}°/${now.minC}°" + if (now.rainChance >= 30) " · rain ${now.rainChance}%" else "",
            style = MaterialTheme.typography.labelLarge, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        }
    }
}
