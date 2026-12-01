package com.baleno.companion.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.data.FuelEntry
import com.baleno.companion.data.Trip
import com.baleno.companion.data.distanceKm
import com.baleno.companion.tracking.LiveStatus
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.util.Fmt

/** Distance (km) and moving time (ms) for a group of trips. */
private data class Totals(val km: Double, val movingMs: Long) {
    val avgKmh: Double get() = if (movingMs > 60_000) km / (movingMs / 3_600_000.0) else 0.0
}

private fun totals(trips: List<Trip>) = Totals(trips.sumOf { it.distanceKm }, trips.sumOf { it.movingTimeMs })

/**
 * Skoda MAXI DOT-style trip computer. Swipe: page 1 = [glance] (the Home tiles), then
 * "Since start", "Since refuel" and "Long-term".
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TripComputerPager(
    trips: List<Trip>,
    fuel: List<FuelEntry>,
    kmpl: Double,
    live: LiveStatus,
    modifier: Modifier = Modifier,
    glance: @Composable () -> Unit,
) {
    val pager = rememberPagerState { 4 }
    Column(modifier) {
        HorizontalPager(pager, Modifier.fillMaxWidth(), pageSpacing = 12.dp) { page ->
            when (page) {
                0 -> glance()
                1 -> {
                    // Current trip if driving, else the last finished trip.
                    val t = if (live.tripId != null) Totals(live.tripDistanceM / 1000.0, live.tripMovingMs)
                    else trips.firstOrNull()?.let { totals(listOf(it)) } ?: Totals(0.0, 0)
                    ComputerPage(if (live.tripId != null) "SINCE START" else "LAST TRIP", t, kmpl)
                }
                2 -> {
                    val lastFill = fuel.maxOfOrNull { it.time }
                    val since = if (lastFill == null) trips else trips.filter { it.startTime >= lastFill }
                    ComputerPage(if (lastFill == null) "SINCE REFUEL · log a fill-up" else "SINCE REFUEL · ${Fmt.dateOnly(lastFill)}", totals(since), kmpl)
                }
                else -> ComputerPage("LONG-TERM · ${trips.size} trips", totals(trips), kmpl)
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(4) { i ->
                Box(
                    Modifier.padding(horizontal = 3.dp).size(width = if (i == pager.currentPage) 16.dp else 6.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(if (i == pager.currentPage) Accent else LocalPalette.current.track)
                )
            }
        }
    }
}

@Composable
private fun ComputerPage(title: String, t: Totals, kmpl: Double) {
    val litres = t.km / kmpl
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(GlassFill)
            .border(1.dp, GlassBorder, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = Muted, letterSpacing = 1.sp, maxLines = 1)
        Row(Modifier.fillMaxWidth()) {
            Cell("${Fmt.num(t.km)}", "km", Modifier.weight(1f))
            Cell("${t.avgKmh.toInt()}", "avg km/h", Modifier.weight(1f))
            Cell(Fmt.duration(t.movingMs), "driving", Modifier.weight(1.2f))
            Cell(Fmt.num(litres), "L ≈ ${Fmt.num(kmpl, 1)} km/l", Modifier.weight(1.3f))
        }
    }
}

@Composable
private fun Cell(value: String, unit: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, fontFamily = Orbitron, fontWeight = FontWeight.Medium, fontSize = 20.sp, maxLines = 1)
        Text(unit, style = MaterialTheme.typography.labelMedium, color = Muted, maxLines = 1)
    }
}
