package com.baleno.companion.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalGasStation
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.FuelEntry
import com.baleno.companion.data.Repository
import com.baleno.companion.data.fuelStats
import com.baleno.companion.phone.PhoneAnnouncer
import com.baleno.companion.ui.theme.Bad
import com.baleno.companion.ui.theme.Good
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.Orbitron
import com.baleno.companion.ui.theme.Warn
import com.baleno.companion.util.Fmt
import kotlinx.coroutines.flow.MutableStateFlow

data class FuelRangeInfo(val km: Double, val litres: Double, val tank: Double)

/**
 * Estimated range from the last full-tank fill: start with a full tank, add later top-ups, subtract
 * the distance driven at your average mileage. Null until a full-tank fill is logged.
 */
fun fuelRange(entries: List<FuelEntry>, odoNow: Double, kmpl: Double, tank: Double): FuelRangeInfo? {
    val sorted = entries.sortedBy { it.odometerKm }
    val lastFull = sorted.indexOfLast { it.fullTank }
    if (lastFull < 0 || kmpl <= 0) return null
    var litres = tank
    var odo = sorted[lastFull].odometerKm
    for (e in sorted.drop(lastFull + 1)) {
        litres = (litres - (e.odometerKm - odo) / kmpl + e.litres).coerceIn(0.0, tank)
        odo = e.odometerKm
    }
    litres = (litres - (odoNow - odo).coerceAtLeast(0.0) / kmpl).coerceIn(0.0, tank)
    return FuelRangeInfo(litres * kmpl, litres, tank)
}

@Composable
fun rememberFuelRange(): FuelRangeInfo? {
    val repo = BalenoApp.repo
    val fuel by repo.fuel.collectAsState(initial = emptyList())
    val settings by repo.settings.collectAsState()
    val kmpl = fuelStats(fuel).avgKmpl ?: settings.defaultKmpl
    return fuelRange(fuel, Repository.odometerKm(settings), kmpl, settings.tankLitres)
}

/** Home widget: km left with a tank gauge. */
@Composable
fun FuelRangeWidget(modifier: Modifier, onOpen: () -> Unit) {
    val r = rememberFuelRange()
    Panel(modifier.pressable(onOpen), padding = 14.dp, spacing = 6.dp) {
        BoardLabel("RANGE")
        Spacer(Modifier.weight(1f))
        if (r == null) {
            Text("Log a full-tank fill to see km left", color = Muted, style = MaterialTheme.typography.labelLarge, maxLines = 2)
        } else {
            val c = when { r.km < 50 -> Bad; r.km < 120 -> Warn; else -> Good }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocalGasStation, contentDescription = null, tint = c, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(6.dp))
                Text("~${r.km.toInt()}", fontFamily = Orbitron, fontSize = 28.sp, color = c)
                Text(" km", color = Muted)
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(LocalPalette.current.track)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((r.litres / r.tank).toFloat().coerceIn(0f, 1f)).clip(CircleShape).background(c))
            }
            Text("${Fmt.num(r.litres, 1)} of ${Fmt.num(r.tank, 0)} L (estimate)", color = Muted, style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.weight(1f))
    }
}

private object FuelAlertState { val shownFor = MutableStateFlow(0L) }

/** "Low fuel: about 45 km left" once per day while driving, with Find petrol. */
@Composable
fun FuelRangeAlert(modifier: Modifier = Modifier, onOpenCar: () -> Unit) {
    val context = LocalContext.current
    val r = rememberFuelRange()
    val live by com.baleno.companion.tracking.Live.status.collectAsState()
    var visible by remember { mutableStateOf(false) }
    val low = r != null && r.km < 50 && live.tripId != null
    LaunchedEffect(low) {
        val today = System.currentTimeMillis() / 86_400_000L
        if (low && FuelAlertState.shownFor.value != today) {
            FuelAlertState.shownFor.value = today
            visible = true
            PhoneAnnouncer.start(context)
            PhoneAnnouncer.say("Low fuel. About ${r?.km?.toInt() ?: 50} kilometres left. Shall I find a petrol pump?")
            kotlinx.coroutines.delay(25_000)
            visible = false
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        val p = LocalPalette.current
        Row(
            Modifier.clip(RoundedCornerShape(22.dp))
                .background(if (p.dark) Color(0xF0161A22) else Color(0xF0FFFFFF))
                .border(1.dp, Bad.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.LocalGasStation, contentDescription = null, tint = Bad, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Low fuel", style = MaterialTheme.typography.labelMedium, color = Bad)
                Text("About ${r?.km?.toInt() ?: 0} km left", fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(18.dp))
            PillButton("Find petrol", primary = true) { visible = false; searchNearby(context, "petrol pump") }
            Spacer(Modifier.width(8.dp))
            PillButton("Fuel log") { visible = false; onOpenCar() }
        }
    }
}
