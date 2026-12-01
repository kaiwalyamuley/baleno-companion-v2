package com.baleno.companion.ui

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.DueLevel
import com.baleno.companion.data.Repository
import com.baleno.companion.data.Trip
import com.baleno.companion.data.distanceKm
import com.baleno.companion.data.due
import com.baleno.companion.data.ecoScore
import com.baleno.companion.data.fuelStats
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.util.CommuteInsight
import com.baleno.companion.util.Fmt
import com.baleno.companion.util.Insights
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Report {
    val open = MutableStateFlow(false)
}

private fun monthBounds(back: Int): Pair<Long, Long> {
    val c = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.MONTH, -back)
    }
    val start = c.timeInMillis
    c.add(Calendar.MONTH, 1)
    return start to c.timeInMillis
}

/** Home widget that opens the report. */
@Composable
fun ReportWidget(modifier: Modifier) {
    val trips by BalenoApp.repo.trips.collectAsState(initial = emptyList())
    val (start, end) = remember { monthBounds(0) }
    val km = trips.filter { it.startTime in start until end }.sumOf { it.distanceKm }
    Panel(modifier.pressable { Report.open.value = true }, padding = 14.dp, spacing = 6.dp) {
        BoardLabel("MONTHLY REPORT")
        Spacer(Modifier.weight(1f))
        Text(SimpleDateFormat("MMMM", Locale.getDefault()).format(Date(start)), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
        Text("${Fmt.num(km, 0)} km so far · tap to open", color = Muted, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.weight(1f))
    }
}

/** One-page monthly summary with a QR code (scan to keep the summary on your phone). */
@Composable
fun MonthlyReportOverlay() {
    val open by Report.open.collectAsState()
    if (!open) return
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val trips by repo.trips.collectAsState(initial = emptyList())
    val fuel by repo.fuel.collectAsState(initial = emptyList())
    val items by repo.maintenance.collectAsState(initial = emptyList())
    val settings by repo.settings.collectAsState()
    var back by remember { mutableIntStateOf(0) }
    val (start, end) = monthBounds(back)
    val month = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(start))
    val inMonth = trips.filter { it.startTime in start until end && it.endTime != null }
    val km = inMonth.sumOf { it.distanceKm }
    val drivingMs = inMonth.sumOf { it.movingTimeMs }
    val kmpl = fuelStats(fuel).avgKmpl ?: settings.defaultKmpl
    val spent = fuel.filter { it.time in start until end }.sumOf { it.total }
    val fuelCost = if (spent > 0) spent else km / kmpl * settings.fuelPricePerL
    val co2 = km / kmpl * 2.31
    val eco = inMonth.filter { it.distanceKm >= 2 }.map { it.ecoScore }.takeIf { it.isNotEmpty() }?.average()?.toInt()
    val best: Trip? = inMonth.filter { it.distanceKm >= 3 }.maxByOrNull { it.ecoScore }
    val odo = Repository.odometerKm(settings)
    val now = System.currentTimeMillis()
    val nextService = items.map { it to it.due(odo, now) }.filter { it.second.level != DueLevel.UNKNOWN }
        .minByOrNull { (_, d) -> minOf(d.daysLeft?.toDouble() ?: 1e9, (d.kmLeft ?: 1e9) / 40.0) }
    val commute by produceState<CommuteInsight?>(null, trips.size) {
        value = runCatching { Insights.commute(context, repo) }.getOrNull()
    }
    val summary = buildString {
        append("Baleno Companion · $month\n")
        append("Distance: ${Fmt.num(km, 0)} km in ${inMonth.size} trips\n")
        append("Driving time: ${Fmt.duration(drivingMs)}\n")
        append("Fuel: ${Fmt.money(fuelCost)} (${Fmt.num(km / kmpl, 1)} L)\n")
        append("CO2: ${Fmt.num(co2, 0)} kg\n")
        eco?.let { append("Average eco score: $it\n") }
        best?.let { append("Best eco drive: ${it.title ?: Fmt.dateTime(it.startTime)} (${it.ecoScore})\n") }
        commute?.let { append(it.headline + "\n") }
        nextService?.let { (i, d) -> append("Next: ${i.name} ${d.text}\n") }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).pressable { Report.open.value = false },
        contentAlignment = Alignment.Center,
    ) {
        Panel(Modifier.width(900.dp).pressable { }, padding = 22.dp, spacing = 12.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Monthly report", style = MaterialTheme.typography.labelLarge, color = Accent)
                    Text(month, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
                }
                PillButton("◀ Previous") { back++ }
                Spacer(Modifier.width(8.dp))
                PillButton("Next ▶", primary = back > 0) { if (back > 0) back-- }
                Spacer(Modifier.width(8.dp))
                PillButton("Close") { Report.open.value = false }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row {
                        BigStat(Fmt.num(km, 0), "km", Modifier.weight(1f))
                        BigStat(inMonth.size.toString(), "trips", Modifier.weight(1f))
                        BigStat(Fmt.duration(drivingMs), "driving", Modifier.weight(1f))
                    }
                    Row {
                        BigStat(Fmt.money(fuelCost), if (spent > 0) "fuel (log)" else "fuel (est.)", Modifier.weight(1f))
                        BigStat("${Fmt.num(co2, 0)} kg", "CO₂", Modifier.weight(1f))
                        BigStat(eco?.toString() ?: "—", "avg eco score", Modifier.weight(1f))
                    }
                    ReportLine("Best eco drive", best?.let { "${it.title ?: Fmt.dateTime(it.startTime)} · ${it.ecoScore}" } ?: "Drive 3 km+ to qualify")
                    ReportLine("Commute", commute?.headline ?: "Not enough weekday-morning drives yet")
                    ReportLine("Upcoming service", nextService?.let { (i, d) -> "${i.name} · ${d.text}" } ?: "Nothing scheduled")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    QrCode(summary, 190.dp)
                    Spacer(Modifier.height(6.dp))
                    Text("Scan to keep this on your phone", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun BigStat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, fontFamily = Orbitron, fontSize = 28.sp, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelMedium, color = Muted)
    }
}

@Composable
private fun ReportLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Text(label, color = Muted, modifier = Modifier.width(150.dp))
        Text(value, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
