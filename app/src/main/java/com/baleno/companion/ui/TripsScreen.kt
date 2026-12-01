package com.baleno.companion.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.TrackPoint
import com.baleno.companion.data.Trip
import com.baleno.companion.data.avgSpeedKmh
import com.baleno.companion.data.distanceKm
import com.baleno.companion.data.durationMs
import com.baleno.companion.data.fuelStats
import com.baleno.companion.data.score
import com.baleno.companion.data.ecoScore
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.Fmt
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

private fun scoreColor(score: Int): Color = when {
    score >= 80 -> Good
    score >= 60 -> Warn
    else -> Bad
}

@Composable
fun TripsScreen() {
    val repo = BalenoApp.repo
    val trips by repo.trips.collectAsState(initial = emptyList())
    val fuel by repo.fuel.collectAsState(initial = emptyList())
    val settings by repo.settings.collectAsState()
    val kmpl = remember(fuel, settings.defaultKmpl) { fuelStats(fuel).avgKmpl ?: settings.defaultKmpl }
    val now by rememberNow(10_000)
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf<Trip?>(null) }
    val selected = trips.firstOrNull { it.id == selectedId }

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            TripReport(trips, kmpl, settings.fuelPricePerL, now)
            Spacer(Modifier.height(12.dp))
            if (trips.isEmpty()) {
                Text("No trips yet. Just drive and they'll appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            var starredOnly by rememberSaveable { mutableStateOf(false) }
            if (trips.isNotEmpty()) {
                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("All trips", primary = !starredOnly) { starredOnly = false }
                    PillButton("★ Starred", primary = starredOnly) { starredOnly = true }
                }
            }
            val shown = if (starredOnly) trips.filter { it.starred } else trips
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { trip ->
                    TripRow(trip, selected = trip.id == selectedId, now = now, cost = trip.distanceKm / kmpl * settings.fuelPricePerL) { selectedId = trip.id }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (selected != null) {
                TripDetail(selected, kmpl, settings.fuelPricePerL, now, onDelete = { confirmDelete = selected })
            } else {
                Text(
                    "Tap a trip to see its route and details.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }

    confirmDelete?.let { trip ->
        ConfirmDialog(
            title = "Delete the trip from ${Fmt.dateTime(trip.startTime)}?",
            onConfirm = {
                repo.deleteTrip(trip.id)
                selectedId = null
                confirmDelete = null
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
private fun TripRow(trip: Trip, selected: Boolean, now: Long, cost: Double, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = com.baleno.companion.ui.theme.LocalPalette.current.glassTop,
            contentColor = com.baleno.companion.ui.theme.LocalPalette.current.text,
        ),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else BorderStroke(1.dp, com.baleno.companion.ui.theme.LocalPalette.current.borderTop),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            // Small map-style preview of the route.
            val pts by androidx.compose.runtime.produceState<List<TrackPoint>>(emptyList(), trip.id, trip.endTime) {
                value = runCatching { BalenoApp.repo.trackPoints(trip.id) }.getOrDefault(emptyList())
            }
            Box(
                Modifier.size(width = 64.dp, height = 48.dp).clip(RoundedCornerShape(10.dp))
                    .background(com.baleno.companion.ui.theme.LocalPalette.current.chip)
            ) { TrackCanvas(pts, MaterialTheme.colorScheme.primary, Modifier.fillMaxSize().padding(2.dp), thin = true) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    trip.title ?: (Fmt.dateTime(trip.startTime) + (trip.endTime?.let { " – " + Fmt.clock(it) } ?: "  (in progress)")),
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text(
                    (if (trip.title != null) Fmt.dateTime(trip.startTime) + " · " else "") +
                        "${Fmt.km(trip.distanceM)} · ${Fmt.duration(trip.durationMs(now))} · ${Fmt.money(cost)}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            Text(
                if (trip.starred) "★" else "☆", fontSize = 26.sp,
                color = if (trip.starred) com.baleno.companion.ui.theme.Warn else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { BalenoApp.repo.updateTrip(trip.copy(starred = !trip.starred)) }.padding(horizontal = 8.dp),
            )
            Text(trip.score.toString(), style = MaterialTheme.typography.headlineSmall, color = scoreColor(trip.score))
        }
    }
}

@Composable
private fun TripDetail(trip: Trip, kmpl: Double, price: Double, now: Long, onDelete: () -> Unit) {
    var points by remember(trip.id) { mutableStateOf<List<TrackPoint>>(emptyList()) }
    var events by remember(trip.id) { mutableStateOf<List<com.baleno.companion.data.TripEvent>>(emptyList()) }
    LaunchedEffect(trip.id, trip.endTime, trip.distanceM.roundToInt() / 200) {
        points = BalenoApp.repo.trackPoints(trip.id)
        events = runCatching { BalenoApp.repo.db.events().forTrip(trip.id) }.getOrDefault(emptyList())
    }
    val litres = trip.distanceKm / kmpl
    Panel(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(trip.title ?: Fmt.dateTime(trip.startTime), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    listOfNotNull(if (trip.title != null) Fmt.dateTime(trip.startTime) else null, trip.weather).joinToString("  ·  "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                if (trip.starred) "★" else "☆", fontSize = 28.sp,
                color = if (trip.starred) com.baleno.companion.ui.theme.Warn else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable { BalenoApp.repo.updateTrip(trip.copy(starred = !trip.starred)) }.padding(horizontal = 6.dp),
            )
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete trip") }
        }
        // Journal: songs played and your note.
        trip.songs?.lines()?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { songs ->
            Text(
                "♪ " + songs.take(3).joinToString("  ·  ") + if (songs.size > 3) "  +${songs.size - 3} more" else "",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        var note by remember(trip.id) { mutableStateOf(trip.note.orEmpty()) }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
            androidx.compose.material3.OutlinedTextField(
                note, { note = it.take(200) }, placeholder = { Text("Add a note to this drive") },
                singleLine = true, modifier = Modifier.weight(1f).height(52.dp),
            )
            if (note != trip.note.orEmpty()) {
                Spacer(Modifier.width(8.dp))
                PillButton("Save", primary = true) { BalenoApp.repo.updateTrip(trip.copy(note = note.trim().ifBlank { null })) }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Distance", Fmt.km(trip.distanceM), Modifier.weight(1f))
            Stat("Time", Fmt.duration(trip.durationMs(now)), Modifier.weight(1f))
            Stat("Avg", "${trip.avgSpeedKmh.roundToInt()} km/h", Modifier.weight(1f))
            Stat("Max", "${trip.maxSpeedKmh.roundToInt()} km/h", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Stat("Score", trip.score.toString(), Modifier.weight(1f), scoreColor(trip.score))
            Stat("Hard brakes", trip.harshBrakes.toString(), Modifier.weight(1f))
            Stat("Hard accel", trip.harshAccels.toString(), Modifier.weight(1f))
            Stat("Overspeed", trip.overspeedEvents.toString(), Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            Stat("Eco score", trip.ecoScore.toString(), Modifier.weight(1f), scoreColor(trip.ecoScore))
            Stat("Idle", Fmt.duration(trip.idleTimeMs), Modifier.weight(1f))
            Stat("Est. fuel", "${Fmt.num(litres)} L", Modifier.weight(1f))
            Stat("Est. cost", Fmt.money(litres * price), Modifier.weight(1f))
        }
        // Live trip replay on the map (speed colours, harsh events, smoothest km, play button).
        TripReplayMap(points, events, Modifier.fillMaxWidth().weight(1f).padding(top = 10.dp))
    }
}

/** Petrol: ~2.31 kg CO₂ per litre burned. */
private const val CO2_KG_PER_L = 2.31

/** Weekly / monthly totals with an 8-period bar chart of distance. */
@Composable
private fun TripReport(trips: List<Trip>, kmpl: Double, price: Double, now: Long) {
    var monthly by rememberSaveable { mutableStateOf(false) }
    val periods = remember(trips, monthly, now / 3_600_000) {
        // Start of each of the last 8 weeks (Mon) or months, oldest first.
        (7 downTo 0).map { back ->
            val c = java.util.Calendar.getInstance().apply {
                timeInMillis = now
                set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                if (monthly) {
                    set(java.util.Calendar.DAY_OF_MONTH, 1); add(java.util.Calendar.MONTH, -back)
                } else {
                    firstDayOfWeek = java.util.Calendar.MONDAY
                    set(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.MONDAY)
                    if (timeInMillis > now) add(java.util.Calendar.WEEK_OF_YEAR, -1)
                    add(java.util.Calendar.WEEK_OF_YEAR, -back)
                }
            }
            val start = c.timeInMillis
            c.add(if (monthly) java.util.Calendar.MONTH else java.util.Calendar.WEEK_OF_YEAR, 1)
            val label = java.text.SimpleDateFormat(if (monthly) "MMM" else "d MMM", java.util.Locale.getDefault()).format(start)
            Triple(label, start, c.timeInMillis)
        }
    }
    val kmPer = periods.map { (_, s, e) -> trips.filter { it.startTime in s until e }.sumOf { it.distanceKm } }
    val current = periods.last()
    val cur = trips.filter { it.startTime in current.second until current.third }
    val km = cur.sumOf { it.distanceKm }
    val litres = km / kmpl
    Panel(Modifier.fillMaxWidth(), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (monthly) "This month" else "This week", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            listOf(false to "Week", true to "Month").forEach { (m, label) ->
                val on = monthly == m
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) com.baleno.companion.ui.theme.OnAccent else com.baleno.companion.ui.theme.LocalPalette.current.text,
                    modifier = Modifier.padding(start = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .then(if (on) Modifier.background(com.baleno.companion.ui.theme.AccentBrush) else Modifier.background(com.baleno.companion.ui.theme.LocalPalette.current.chip))
                        .clickable { monthly = m }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Stat("Trips", cur.size.toString(), Modifier.weight(1f))
            Stat("Distance", Fmt.km(km * 1000), Modifier.weight(1f))
            Stat("Fuel cost", Fmt.money(litres * price), Modifier.weight(1f))
            Stat("CO₂", "${Fmt.num(litres * CO2_KG_PER_L)} kg", Modifier.weight(1f))
        }
        val accent = MaterialTheme.colorScheme.primary
        val track = com.baleno.companion.ui.theme.LocalPalette.current.track
        val maxKm = (kmPer.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
        Row(Modifier.fillMaxWidth().height(84.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            periods.forEachIndexed { i, (label, _, _) ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.fillMaxWidth().weight(1f)) {
                        val f = (kmPer[i] / maxKm).toFloat()
                        drawRoundRect(track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f))
                        val h = size.height * f
                        drawRoundRect(
                            if (i == periods.lastIndex) accent else accent.copy(alpha = 0.55f),
                            topLeft = Offset(0f, size.height - h),
                            size = androidx.compose.ui.geometry.Size(size.width, h),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f),
                        )
                    }
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

/** Draws the route shape without a map, so it works fully offline. */
@Composable
private fun TrackCanvas(points: List<TrackPoint>, color: Color, modifier: Modifier, thin: Boolean = false) {
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val cosLat = cos(Math.toRadians(points.first().lat))
        val xs = points.map { it.lon * cosLat }
        val ys = points.map { it.lat }
        val minX = xs.min(); val maxX = xs.max()
        val minY = ys.min(); val maxY = ys.max()
        val spanX = (maxX - minX).coerceAtLeast(1e-6)
        val spanY = (maxY - minY).coerceAtLeast(1e-6)
        val pad = if (thin) 4f else 16f
        val scale = min((size.width - 2 * pad) / spanX, (size.height - 2 * pad) / spanY)
        val offX = (size.width - spanX * scale) / 2
        val offY = (size.height - spanY * scale) / 2
        fun toOffset(i: Int) = Offset(
            (offX + (xs[i] - minX) * scale).toFloat(),
            (size.height - (offY + (ys[i] - minY) * scale)).toFloat(),
        )
        val path = Path()
        points.indices.forEach { i ->
            val p = toOffset(i)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = if (thin) 2.5f else 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Good, radius = if (thin) 3f else 10f, center = toOffset(0))
        drawCircle(Bad, radius = if (thin) 3f else 10f, center = toOffset(points.lastIndex))
    }
}
