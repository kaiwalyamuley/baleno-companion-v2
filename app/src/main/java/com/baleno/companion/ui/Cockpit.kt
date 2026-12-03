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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.NightsStay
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
 * Virtual cockpit: the live map fills the screen, a large speed dial sits in the middle, music on
 * the left and the next turn (or heading) on the right. Everything else stays out of the way.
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
        // ── Map behind everything, softly faded at the edges ──
        val googleOk = BuildConfig.HAS_MAPS_KEY && settings.mapEngine != "osm"
        when {
            googleOk -> LiveMiniMap(Modifier.fillMaxSize().alpha(0.6f))
            online -> OsmMiniMap(Modifier.fillMaxSize().alpha(0.6f))
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to p.bg.copy(alpha = 0.92f), 0.3f to p.bg.copy(alpha = 0.3f),
                    0.7f to p.bg.copy(alpha = 0.3f), 1f to p.bg.copy(alpha = 0.92f),
                )
            )
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to p.bg.copy(alpha = 0.6f), 0.2f to p.bg.copy(alpha = 0f), 0.8f to p.bg.copy(alpha = 0f), 1f to p.bg.copy(alpha = 0.7f))
            )
        )

        Column(Modifier.fillMaxSize().padding(18.dp)) {
            // ── Top line: clock left, weather and night ride right ──
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.clock(now), fontFamily = Orbitron, fontSize = 22.sp, color = p.text)
                Spacer(Modifier.weight(1f))
                WeatherChip(compact = true)
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(p.chip).pressable { NightRide.start() },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.NightsStay, contentDescription = "Night ride", tint = p.text, modifier = Modifier.size(20.dp)) }
            }

            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                // ── Left: music ──
                Column(Modifier.width(240.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArtBox(music.track?.art, music.playing, Modifier.size(72.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                music.track?.title ?: if (music.playing) "Playing" else "Nothing playing",
                                fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 21.sp, maxLines = 1,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            )
                            Text(
                                music.track?.artist?.takeIf { it.isNotBlank() } ?: (music.track?.appName ?: "Music"),
                                color = Muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        ControlButton(Icons.Filled.SkipPrevious) { previous(context) }
                        ControlButton(if (music.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, big = true) { playPause(context) }
                        ControlButton(Icons.Filled.SkipNext) { next(context) }
                    }
                    VolumeRow(music.am, music.now)
                }

                // ── Centre: the dial ──
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Speedometer(
                        speedKmh = live.speedKmh, hasFix = live.gpsFix, limitKmh = live.limitOr(settings.speedLimitKmh),
                        overspeed = live.overspeed, minimal = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // ── Right: next turn or heading ──
                Column(Modifier.width(240.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RoadAlertBanner(live.roadAlert)
                    EcoTipBanner(live.ecoTip)
                    val n = nav
                    if (n != null) {
                        TurnCard(n.distance, n.instruction, n.eta, n.appName, n.arrow) { openNavigation(context, n) }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.End)) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(compassPoint(live.bearing), fontFamily = Orbitron, fontSize = 26.sp)
                                Text("Heading", style = MaterialTheme.typography.labelMedium, color = Muted)
                            }
                            Spacer(Modifier.width(10.dp))
                            Icon(Icons.Filled.Explore, contentDescription = null, tint = Accent2, modifier = Modifier.size(34.dp))
                        }
                    }
                    ArrivalChip(Modifier.fillMaxWidth())
                }
            }

            // ── Bottom line: road limit and trip, centred ──
            Row(Modifier.fillMaxWidth().height(46.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (live.roadLimit) { LimitSign(live.limitKmh, size = 40.dp); Spacer(Modifier.width(14.dp)) }
                if (live.tripId != null) {
                    Text(
                        "${Fmt.km(live.tripDistanceM)}   ·   score ${live.driveScore}",
                        style = MaterialTheme.typography.labelLarge, color = Muted,
                    )
                }
            }
        }
    }
}

private fun compassPoint(bearing: Float?): String {
    if (bearing == null) return "—"
    val points = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    return points[(((bearing % 360) + 360) % 360 / 45f + 0.5f).toInt() % 8] + " ${bearing.toInt()}°"
}
