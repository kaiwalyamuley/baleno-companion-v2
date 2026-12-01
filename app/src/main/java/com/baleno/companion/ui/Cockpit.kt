package com.baleno.companion.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.BuildConfig
import com.baleno.companion.media.NavWatcher
import com.baleno.companion.tracking.Live
import com.baleno.companion.tracking.driveScore
import com.baleno.companion.tracking.limitOr
import com.baleno.companion.ui.theme.Accent2
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Rajdhani
import com.baleno.companion.util.Fmt

/**
 * Audi-style virtual cockpit: live map across the whole screen, a large speed dial in the middle,
 * music on the left and the next turn (or heading and trip data) on the right.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CockpitHome() {
    val context = LocalContext.current
    val live by Live.status.collectAsState()
    val settings by BalenoApp.repo.settings.collectAsState()
    val nav by NavWatcher.instruction.collectAsState()
    val online by rememberOnline()
    val music = rememberMusicUi()
    val now by rememberNow()
    val p = LocalPalette.current

    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp))) {
        // ── Map behind everything ──
        val googleOk = BuildConfig.HAS_MAPS_KEY && settings.mapEngine != "osm"
        when {
            googleOk -> LiveMiniMap(Modifier.fillMaxSize().alpha(0.7f))
            online -> OsmMiniMap(Modifier.fillMaxSize().alpha(0.7f))
        }
        // Darken the sides so the side panels stay readable.
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to p.bg.copy(alpha = 0.9f), 0.28f to p.bg.copy(alpha = 0.35f),
                    0.72f to p.bg.copy(alpha = 0.35f), 1f to p.bg.copy(alpha = 0.9f),
                )
            )
        )

        Row(Modifier.fillMaxSize().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // ── Left: music ──
            Column(Modifier.width(230.dp).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                BoardLabel((music.track?.appName ?: "MUSIC").uppercase())
                Spacer(Modifier.height(8.dp))
                ArtBox(music.track?.art, music.playing, Modifier.size(150.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    music.track?.title ?: if (music.playing) "Playing" else "Nothing playing",
                    fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 22.sp, maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                Text(music.track?.artist.orEmpty(), color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ControlButton(Icons.Filled.SkipPrevious) { previous(context) }
                    Spacer(Modifier.width(8.dp))
                    ControlButton(if (music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, big = true) { playPause(context) }
                    Spacer(Modifier.width(8.dp))
                    ControlButton(Icons.Filled.SkipNext) { next(context) }
                }
                VolumeRow(music.am, music.now)
            }

            // ── Centre: big dial ──
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Fmt.clock(now), fontFamily = Orbitron, fontSize = 20.sp, color = p.text)
                    Spacer(Modifier.width(12.dp))
                    // Night ride: screen almost off.
                    Text(
                        "☾ Night ride", style = MaterialTheme.typography.labelLarge, color = p.text,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(p.chip).pressable { NightRide.start() }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Speedometer(
                    speedKmh = live.speedKmh, hasFix = live.gpsFix, limitKmh = live.limitOr(settings.speedLimitKmh),
                    overspeed = live.overspeed, minimal = true,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                if (live.roadLimit) LimitSign(live.limitKmh)
                if (live.tripId != null) {
                    Text(
                        "${Fmt.km(live.tripDistanceM)}  ·  score ${live.driveScore}",
                        style = MaterialTheme.typography.labelLarge, color = Muted,
                    )
                }
            }

            // ── Right: next turn / heading, alerts ──
            Column(Modifier.width(240.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                RoadAlertBanner(live.roadAlert)
                EcoTipBanner(live.ecoTip)
                val n = nav
                if (n != null) {
                    TurnCard(n.distance, n.instruction, n.eta, n.appName, n.arrow) { openNavigation(context, n) }
                } else {
                    Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
                        BoardLabel("HEADING")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Explore, contentDescription = null, tint = Accent2, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(compassPoint(live.bearing), fontFamily = Orbitron, fontSize = 28.sp)
                        }
                        Text(
                            "Start Google Maps navigation and the next turn appears here" + if (BuildConfig.MEDIA_ACCESS) "." else " (Full edition).",
                            style = MaterialTheme.typography.labelMedium, color = Muted,
                        )
                    }
                }
                ArrivalChip(Modifier.fillMaxWidth())
                WeatherChip()
            }
        }
    }
}

private fun compassPoint(bearing: Float?): String {
    if (bearing == null) return "—"
    val points = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    return points[(((bearing % 360) + 360) % 360 / 45f + 0.5f).toInt() % 8] + " ${bearing.toInt()}°"
}
