package com.baleno.companion.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.baleno.companion.BalenoApp
import com.baleno.companion.data.Repository
import com.baleno.companion.ui.theme.Accent
import com.baleno.companion.ui.theme.LocalPalette
import com.baleno.companion.ui.theme.Muted
import com.baleno.companion.ui.theme.OnAccent
import com.baleno.companion.util.Fmt

/** v2 Car hub: Trips, Fuel and Service behind one segmented control. */
@Composable
fun CarHub() {
    var section by rememberSaveable { mutableIntStateOf(0) }
    val settings by BalenoApp.repo.settings.collectAsState()
    val sections = listOf("Trips", "Fuel", "Service", "Insights")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(16.dp)).background(LocalPalette.current.chip).padding(4.dp)) {
                sections.forEachIndexed { i, label ->
                    val on = i == section
                    val bg by animateColorAsState(if (on) Accent else Color.Transparent, tween(220), label = "seg")
                    Box(
                        Modifier.clip(RoundedCornerShape(12.dp)).background(bg).pressable { section = i }
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) OnAccent else Muted)
                    }
                }
            }
            Box(Modifier.weight(1f))
            if (section == 3) {
                PillButton("Monthly report", primary = true) { Report.open.value = true }
                Box(Modifier.width(14.dp))
            }
            Text("Odometer ${Fmt.kmValue(Repository.odometerKm(settings))}", style = MaterialTheme.typography.labelLarge, color = Muted)
        }
        AnimatedContent(
            targetState = section,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(300)) { it / 10 * dir } + fadeIn(tween(250))) togetherWith fadeOut(tween(120))
            },
            label = "carSection",
            modifier = Modifier.weight(1f),
        ) { s ->
            when (s) {
                0 -> TripsScreen()
                1 -> FuelScreen()
                2 -> MaintenanceScreen()
                else -> Row(Modifier.fillMaxSize(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                    CarHealthCard(Modifier.weight(1f).fillMaxSize())
                    CommuteCard(Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}
