package com.baleno.companion.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.DueInfo
import com.baleno.companion.data.DueLevel
import com.baleno.companion.data.FuelEntry
import com.baleno.companion.data.MaintenanceItem
import com.baleno.companion.data.Repository
import com.baleno.companion.data.distanceKm
import com.baleno.companion.data.due
import com.baleno.companion.data.fuelStats
import com.baleno.companion.phone.PhoneLink
import com.baleno.companion.tracking.Live
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.CommuteInsight
import com.baleno.companion.util.Fmt
import com.baleno.companion.util.Insights
import com.baleno.companion.util.Weather
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val WidgetWidth = 250.dp

/** All Home widgets: id → display name (order here is the default order). */
val HomeWidgets = listOf(
    "navigate" to "Navigate",
    "phone" to "Phone",
    "range" to "Fuel range",
    "weather" to "Weather",
    "event" to "Next event",
    "battery" to "Phone battery",
    "fuel" to "Fuel this month",
    "timer" to "Parked / driving timer",
    "health" to "Car health",
    "commute" to "Commute",
    "report" to "Monthly report",
)

/** Widget ids in your chosen order (new widgets are appended), without hidden ones. */
fun widgetLayout(order: String, hidden: String): List<String> {
    val saved = order.split(',').filter { id -> HomeWidgets.any { it.first == id } }
    val all = saved + HomeWidgets.map { it.first }.filter { it !in saved }
    val off = hidden.split(',').toSet()
    return all.filter { it !in off }
}

/** BMW iDrive-style row of live widgets on Home. Swipe it sideways for more. */
@Composable
fun WidgetsRow(modifier: Modifier = Modifier, onOpen: (Tab) -> Unit) {
    val settings by BalenoApp.repo.settings.collectAsState()
    val ids = widgetLayout(settings.widgetOrder, settings.widgetsHidden)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val perView = settings.widgetsInView.coerceIn(2, 3)
        val w = (maxWidth - 12.dp * (perView - 1)) / perView
        LazyRow(Modifier.fillMaxWidth().fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(ids.size, key = { ids[it] }) { i ->
                val m = Modifier.width(w).fillMaxHeight()
                when (ids[i]) {
                    "navigate" -> NavigateCard(m) { onOpen(Tab.Map) }
                    "phone" -> PhoneCard(m) { onOpen(Tab.Phone) }
                    "range" -> FuelRangeWidget(m) { onOpen(Tab.Car) }
                    "weather" -> WeatherWidget(m)
                    "event" -> EventWidget(m)
                    "battery" -> PhoneBatteryWidget(m)
                    "fuel" -> FuelMonthWidget(m) { onOpen(Tab.Car) }
                    "timer" -> TimerWidget(m)
                    "health" -> CarHealthCard(m, compact = true)
                    "commute" -> CommuteCard(m, compact = true)
                    "report" -> ReportWidget(m)
                }
            }
        }
    }
}

@Composable
private fun Widget(modifier: Modifier, label: String, content: @Composable () -> Unit) {
    Panel(modifier, padding = 14.dp, spacing = 6.dp) {
        BoardLabel(label)
        Spacer(Modifier.weight(1f))
        content()
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun BigValue(text: String, color: androidx.compose.ui.graphics.Color = LocalPalette.current.text, size: Int = 30) {
    Text(text, fontFamily = Orbitron, fontSize = size.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun WeatherWidget(modifier: Modifier) {
    val w by Weather.now.collectAsState()
    Widget(modifier, "WEATHER") {
        val now = w
        if (now == null) {
            Text("Appears when online with a GPS fix", color = Muted, style = MaterialTheme.typography.labelLarge)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BigValue("${now.tempC}°", size = 38)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(now.description, fontWeight = FontWeight.SemiBold)
                    Text("${now.maxC}° / ${now.minC}°" + if (now.rainChance >= 20) " · rain ${now.rainChance}%" else "", color = Muted, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun EventWidget(modifier: Modifier) {
    val ev by PhoneLink.nextEvent.collectAsState()
    val now by rememberNow(60_000)
    Widget(modifier, "NEXT EVENT") {
        val e = ev
        if (e == null) {
            Text("Your phone's next event shows here (Phone Link)", color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 2)
        } else {
            val mins = ((e.start - now) / 60_000).toInt()
            Text(e.title, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Event, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        mins <= 0 -> "Now"
                        mins < 60 -> "In $mins min"
                        else -> "At " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(e.start))
                    } + if (e.location.isNotBlank()) " · ${e.location}" else "",
                    color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PhoneBatteryWidget(modifier: Modifier) {
    val phone by PhoneLink.status.collectAsState()
    Widget(modifier, "PHONE") {
        val p = phone
        val b = p?.battery
        if (p == null || b == null) {
            Text(if (p == null) "Not connected" else p.name, color = Muted, style = MaterialTheme.typography.labelLarge)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (p.charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryFull, contentDescription = null,
                    tint = if (b <= 15) Bad else if (b <= 30) Warn else Good, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(6.dp))
                BigValue("$b%")
            }
            Text(p.name + (p.network?.let { " · $it" } ?: ""), color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FuelMonthWidget(modifier: Modifier, onOpen: () -> Unit) {
    val repo = BalenoApp.repo
    val fuel by repo.fuel.collectAsState(initial = emptyList())
    val trips by repo.trips.collectAsState(initial = emptyList())
    val settings by repo.settings.collectAsState()
    val monthStart = remember {
        Calendar.getInstance().apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }.timeInMillis
    }
    val spent = fuel.filter { it.time >= monthStart }.sumOf { it.total }
    val kmpl = fuelStats(fuel).avgKmpl ?: settings.defaultKmpl
    val estimate = trips.filter { it.startTime >= monthStart }.sumOf { it.distanceKm } / kmpl * settings.fuelPricePerL
    Widget(modifier.pressable(onOpen), "FUEL THIS MONTH") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.LocalGasStation, contentDescription = null, tint = Accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(6.dp))
            BigValue(Fmt.money(if (spent > 0) spent else estimate), size = 26)
        }
        Text(if (spent > 0) "From your fuel log" else "Estimated from trips", color = Muted, style = MaterialTheme.typography.labelLarge)
    }
}

/** Parked for… / driving for… */
@Composable
private fun TimerWidget(modifier: Modifier) {
    val live by Live.status.collectAsState()
    val settings by BalenoApp.repo.settings.collectAsState()
    val now by rememberNow(30_000)
    val driving = live.tripStart != null
    val since = if (driving) live.tripStart else settings.parkTime.takeIf { it > 0 }
    Widget(modifier, if (driving) "DRIVING FOR" else "PARKED FOR") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Timer, contentDescription = null, tint = Accent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(6.dp))
            BigValue(since?.let { Fmt.duration(now - it) } ?: "—", size = 26)
        }
        Text(
            if (driving) "Since ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(live.tripStart ?: now))}"
            else if (since != null) "Since ${SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(since))}" else "Starts at your next stop",
            color = Muted, style = MaterialTheme.typography.labelLarge,
        )
    }
}

// ───────────── Car health (Skoda Care Connect style) ─────────────

private const val DAY = 86_400_000L

private fun MaintenanceItem.dueDate(): Long? =
    if (intervalDays != null && lastDoneDate != null) lastDoneDate + intervalDays * DAY else null

/** km/l for each full-tank-to-full-tank fill, oldest first. */
fun fillMileages(entries: List<FuelEntry>): List<Double> {
    val out = mutableListOf<Double>()
    var lastFull: Double? = null
    var litres = 0.0
    for (e in entries.sortedBy { it.odometerKm }) {
        val base = lastFull
        if (base == null) { if (e.fullTank) lastFull = e.odometerKm; continue }
        litres += e.litres
        if (e.fullTank) {
            if (litres > 0 && e.odometerKm > base) out += (e.odometerKm - base) / litres
            litres = 0.0
            lastFull = e.odometerKm
        }
    }
    return out
}

@Composable
fun CarHealthCard(modifier: Modifier, compact: Boolean = false) {
    val context = LocalContext.current
    val repo = BalenoApp.repo
    val items by repo.maintenance.collectAsState(initial = emptyList())
    val fuel by repo.fuel.collectAsState(initial = emptyList())
    val settings by repo.settings.collectAsState()
    val now by rememberNow(60_000)
    val odo = Repository.odometerKm(settings)
    val dues = items.map { it to it.due(odo, now) }
    val isPaper = { i: MaintenanceItem -> i.name.contains("puc", true) || i.name.contains("insurance", true) }
    val next = dues.filter { !isPaper(it.first) && it.second.level != DueLevel.UNKNOWN }
        .minByOrNull { (_, d) -> minOf(d.daysLeft?.toDouble() ?: 1e9, (d.kmLeft ?: 1e9) / 40.0) }
    val puc = items.firstOrNull { it.name.contains("puc", true) }
    val insurance = items.firstOrNull { it.name.contains("insurance", true) }
    val trend = remember(fuel) { fillMileages(fuel).takeLast(8) }
    val fmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault())

    Panel(modifier, padding = 14.dp, spacing = if (compact) 6.dp else 10.dp) {
        BoardLabel("CAR HEALTH")
        next?.let { (item, d) -> HealthLine(item.name, dueShort(d), d.level) } ?: Text("Mark a service done to start tracking", color = Muted, style = MaterialTheme.typography.labelLarge)
        listOf("PUC" to puc, "Insurance" to insurance).forEach { (label, item) ->
            val date = item?.dueDate()
            val level = item?.due(odo, now)?.level ?: DueLevel.UNKNOWN
            HealthLine(label, date?.let { "till " + fmt.format(Date(it)) } ?: "date not set", level)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (trend.isEmpty()) "Mileage —" else "Mileage ${Fmt.num(trend.last(), 1)} km/l", fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(if (trend.size >= 2) "Last ${trend.size} fills" else "Log full-tank fills to see the trend", color = Muted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            if (trend.size >= 2) Sparkline(trend, Modifier.width(if (compact) 70.dp else 120.dp).height(32.dp))
        }
        PillButton("Book a service", primary = !compact, modifier = Modifier.fillMaxWidth()) {
            val number = settings.serviceCentrePhone.trim()
            if (number.isEmpty()) Toast.makeText(context, "Add the service centre's number in Car → Service", Toast.LENGTH_LONG).show()
            else runCatching {
                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + number.replace(" ", ""))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

private fun dueShort(d: DueInfo): String {
    val days = d.daysLeft
    val km = d.kmLeft
    return when {
        days != null && (km == null || days * 40 < km) -> if (days < 0) "${-days} days late" else "in $days days"
        km != null -> if (km < 0) "${Fmt.kmValue(-km)} late" else "in ${Fmt.kmValue(km)}"
        else -> "—"
    }
}

@Composable
private fun HealthLine(label: String, value: String, level: DueLevel) {
    val c = when (level) { DueLevel.OVERDUE -> Bad; DueLevel.SOON -> Warn; DueLevel.OK -> Good; DueLevel.UNKNOWN -> Muted }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(8.dp))
        Text(label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = if (level == DueLevel.UNKNOWN) Muted else c, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun Sparkline(values: List<Double>, modifier: Modifier) {
    val line = Accent
    Canvas(modifier) {
        val min = values.min()
        val max = values.max().coerceAtLeast(min + 0.1)
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(i * step, size.height - ((v - min) / (max - min) * size.height).toFloat())
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(line, 3.dp.toPx(), Offset(size.width, size.height - ((values.last() - min) / (max - min) * size.height).toFloat()))
    }
}

// ───────────── Commute insights ─────────────

@Composable
fun CommuteCard(modifier: Modifier, compact: Boolean = false) {
    val context = LocalContext.current
    val trips by BalenoApp.repo.trips.collectAsState(initial = emptyList())
    val insight by produceState<CommuteInsight?>(null, trips.size) {
        value = runCatching { Insights.commute(context, BalenoApp.repo) }.getOrNull()
    }
    Panel(modifier, padding = 14.dp, spacing = 8.dp) {
        BoardLabel("COMMUTE")
        val i = insight
        if (i == null) {
            Spacer(Modifier.weight(1f))
            Text("Commute insights appear after a few weekday-morning drives to the same place.", color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 3)
            Spacer(Modifier.weight(1f))
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                BigValue(i.thisWeekMin?.let { "$it" } ?: i.lastWeekMin?.let { "$it" } ?: "—", size = if (compact) 30 else 44)
                Text(" min", color = Muted, modifier = Modifier.padding(bottom = 4.dp))
                Spacer(Modifier.width(10.dp))
                val tw = i.thisWeekMin
                val lw = i.lastWeekMin
                if (tw != null && lw != null && tw != lw) {
                    val faster = tw < lw
                    Text(
                        (if (faster) "▼ " else "▲ ") + "${kotlin.math.abs(lw - tw)} min",
                        color = if (faster) Good else Warn, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            Text(i.headline, style = MaterialTheme.typography.labelLarge, maxLines = if (compact) 2 else 3, overflow = TextOverflow.Ellipsis)
            i.tip?.let { Text(it, color = Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold) }
        }
    }
}
